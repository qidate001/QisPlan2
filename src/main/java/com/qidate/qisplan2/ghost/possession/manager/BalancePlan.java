package com.qidate.qisplan2.ghost.possession.manager;

import com.mojang.datafixers.util.Either;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;

import java.util.*;

/** 玩家只提交编辑意图。顺序即预算优先级，范围成员和强度均在结算时重算。 */
public record BalancePlan(Map<ResourceLocation, Point> cards, List<Link> links) {
    public static final BalancePlan EMPTY = new BalancePlan(Map.of(), List.of());
    public static final int LIMIT = 16000;
    public static final double DEFAULT_PERCENT = 30;
    // 单次编辑包的安全边界，与单个模块可以分配多少份强度无关。
    public static final int MAX_LINKS = 1024;

    public BalancePlan {
        cards = Collections.unmodifiableMap(new LinkedHashMap<>(cards));
        links = List.copyOf(links);
    }

    public record Point(int x, int y) {
        boolean valid() { return x >= -LIMIT && x <= LIMIT && y >= -LIMIT && y <= LIMIT; }
        static final Codec<Point> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.intRange(-LIMIT, LIMIT).fieldOf("x").forGetter(Point::x),
                Codec.intRange(-LIMIT, LIMIT).fieldOf("y").forGetter(Point::y)).apply(i, Point::new));
    }

    /** target 与 source 相同表示范围分配，半径零表示无限。来源自身从不计入。 */
    public record Link(ResourceLocation source, ResourceLocation target, boolean percent, double amount,
                       double daily, Point center, int radius) {
        public Link(ResourceLocation source, ResourceLocation target, boolean percent, double amount, Point center, int radius) {
            this(source,target,percent,amount,amount,center,radius);
        }

        public Link {
            if (amount > daily) {
                double swap = daily;
                daily = amount;
                amount = swap;
            }
        }

        public double allocation(double recovery) {
            if (recovery >= 1) return daily;
            return amount + (daily - amount) * recovery;
        }

        static final Codec<Link> CODEC = RecordCodecBuilder.create(i -> i.group(
                ResourceLocation.CODEC.fieldOf("from").forGetter(Link::source),
                ResourceLocation.CODEC.fieldOf("to").forGetter(Link::target),
                Codec.BOOL.fieldOf("percent").forGetter(Link::percent),
                Codec.DOUBLE.fieldOf("amount").forGetter(Link::amount),
                Codec.DOUBLE.optionalFieldOf("daily").forGetter(l -> l.daily == l.amount ? Optional.empty() : Optional.of(l.daily)),
                Point.CODEC.fieldOf("center").forGetter(Link::center),
                Codec.intRange(0, LIMIT).fieldOf("radius").forGetter(Link::radius)).apply(i,
                (from,to,percent,amount,daily,center,radius) -> new Link(from,to,percent,amount,daily.orElse(amount),center,radius)));

        public boolean area() { return source.equals(target); }

        public boolean includes(ResourceLocation id, Point pos) {
            if (!area()) return target.equals(id);
            if (source.equals(id)) return false;
            double dx = pos.x - center.x, dy = pos.y - center.y;
            return radius == 0 || dx * dx + dy * dy <= (double) radius * radius;
        }

        public Link geometry(Point point, int size) {
            return new Link(source, target, percent, amount, daily, point, size);
        }

        public Link budget(boolean relative, double value) {
            return budget(relative, value, value);
        }

        public Link budget(boolean relative, double first, double second) {
            return new Link(source, target, relative, first, second, center, radius);
        }

        public boolean valid() {
            return center.valid() && Double.isFinite(amount) && amount >= 0 && Double.isFinite(daily) && (!percent || daily <= 100)
                    && radius >= 0 && radius <= LIMIT && (area() || radius == 0);
        }
    }

    public boolean validFor(Set<ResourceLocation> owned) {
        return cards.keySet().equals(owned) && cards.size() <= 512 && links.size() <= MAX_LINKS
                && cards.values().stream().allMatch(Point::valid)
                && links.stream().allMatch(l -> l.valid() && owned.contains(l.source) && owned.contains(l.target));
    }

    public BalancePlan layout(Collection<ResourceLocation> ids) {
        if (cards.size() == ids.size() && cards.keySet().containsAll(ids)) return this;
        Map<ResourceLocation, Point> placed = new LinkedHashMap<>(cards);
        placed.keySet().retainAll(ids);
        int slot = 0;
        for (var id : ids) {
            if (placed.containsKey(id)) continue;
            while (true) {
                Point at = new Point(70 + 148 * (slot % 3), 39 + 81 * (slot / 3));
                slot++;
                if (placed.values().stream().noneMatch(p -> Math.abs(p.x-at.x)<110 && Math.abs(p.y-at.y)<50)) {
                    placed.put(id, at);
                    break;
                }
            }
        }
        return new BalancePlan(placed, links.stream().filter(l ->
                placed.containsKey(l.source) && placed.containsKey(l.target)).toList());
    }

    public record Share(double requested, double funded, int count, boolean insufficient) {
        public double each() { return count == 0 ? 0 : funded / count; }
    }

    public record Result(List<Share> shares, Map<ResourceLocation, Double> incoming,
                         Map<ResourceLocation, Double> spent, Map<ResourceLocation, Double> strengths) {
        public double remaining(ResourceLocation id) {
            return Math.max(0, strengths.getOrDefault(id, 0d) - spent.getOrDefault(id, 0d));
        }

        /** 配平以原始实际强度为预算。普通能力和各组成鬼域只使用剩余比例。 */
        public double abilityFraction(ResourceLocation id) {
            double total = strengths.getOrDefault(id, 0d);
            return total > 0 ? remaining(id) / total : 1;
        }

        public double suppression(ResourceLocation target) {
            double pressure = incoming.getOrDefault(target, 0d);
            return pressure <= 0 ? 0 : 4 / (4 + strengths.getOrDefault(target, 0d) / pressure);
        }
    }

    /** 预判施放时仅复用本次结算的命中数，不再遍历范围内的卡片或重算其他来源。 */
    public double castingFraction(ResourceLocation source, Result result) {
        double total = result.strengths.getOrDefault(source, 0d);
        if (total <= 0) return 1;
        double spent = 0;
        for (int i=0; i<links.size(); i++) {
            Link link = links.get(i);
            if (!link.source.equals(source) || result.shares.get(i).count == 0) continue;
            spent += link.percent ? total * (link.amount / 100) : link.amount;
            if (spent >= total) return 0;
        }
        return (total - spent) / total;
    }

    /** 编辑时保留其他分配，当前项可用余额包含它自己原先占用的部分。 */
    public double maximum(int index, boolean percent, Result result) {
        var source = links.get(index).source;
        double total = result.strengths.getOrDefault(source, 0d);
        double left = total > 0 ? total : 100;
        for (int i=0; i<links.size(); i++) {
            Link other = links.get(i);
            if (i == index || !other.source.equals(source) || result.shares.get(i).count == 0) continue;
            if (total > 0) left -= other.percent ? total * (other.daily / 100) : other.daily;
            else if (other.percent) left -= other.daily;
        }
        if (left <= 0 || left < Math.ulp(total) * 4) return 0;
        if (total == 0) return percent ? left : 0;
        return percent ? Math.min(100, left / total * 100) : left;
    }

    public BalancePlan capped(int index, Map<ResourceLocation, Double> strengths) {
        Link link = links.get(index);
        double max = maximum(index, link.percent, evaluate(strengths));
        if (link.daily <= max) return this;
        var copy = new ArrayList<>(links);
        copy.set(index, link.budget(link.percent, Math.min(link.amount, max), max));
        return new BalancePlan(cards, copy);
    }

    public Result evaluate(Map<ResourceLocation, Double> strengths) {
        return evaluate(strengths, id -> 1d);
    }

    /** 每个来源共同恢复，按每条分配自己的两个端点插值，再统一扣除余额。 */
    public Result evaluate(Map<ResourceLocation, Double> strengths, java.util.function.ToDoubleFunction<ResourceLocation> recovery) {
        var shares = new ArrayList<Share>(links.size());
        Map<ResourceLocation, Double> spent = new HashMap<>(), incoming = new HashMap<>();
        for (Link l : links) {
            double total = strengths.getOrDefault(l.source, 0d);
            double used = spent.getOrDefault(l.source, 0d);
            double amount = l.amount == l.daily ? l.amount : l.allocation(recovery.applyAsDouble(l.source));
            double requested = l.percent ? total * (amount / 100) : amount;
            int count = 0;
            if (l.area()) {
                for (var e : cards.entrySet()) if (l.includes(e.getKey(), e.getValue())) count++;
            } else if (cards.containsKey(l.target)) count = 1;
            double left = Math.max(0, total - used);
            boolean shortfall = count > 0 && requested > left && (left == 0 || requested - left > 4 * Math.ulp(total));
            // 复苏变化或移动卡片可能让原方案临时超额。只占用余额，恢复后仍遵循原配置。
            double funded = count == 0 ? 0 : Math.min(left, requested);
            Share share = new Share(requested, funded, count, shortfall);
            shares.add(share);
            if (funded == 0) continue;
            spent.put(l.source, used + funded);
            if (l.area()) {
                cards.forEach((id, pos) -> {
                    if (l.includes(id, pos)) incoming.merge(id, share.each(), Double::sum);
                });
            } else incoming.merge(l.target, funded, Double::sum);
        }
        return new Result(List.copyOf(shares), Map.copyOf(incoming), Map.copyOf(spent), Map.copyOf(strengths));
    }

    private static final Codec<BalancePlan> FORMAT = RecordCodecBuilder.create(i -> i.group(
            Codec.unboundedMap(ResourceLocation.CODEC, Point.CODEC).fieldOf("cards").forGetter(BalancePlan::cards),
            Link.CODEC.listOf().fieldOf("links").forGetter(BalancePlan::links)).apply(i, BalancePlan::new));
    private static final Codec<Map<ResourceLocation, Map<ResourceLocation, List<SuppressionAllocation>>>> LEGACY =
            Codec.unboundedMap(ResourceLocation.CODEC, Codec.unboundedMap(ResourceLocation.CODEC, SuppressionAllocation.CODEC.listOf()));
    public static final Codec<BalancePlan> CODEC = Codec.either(FORMAT, LEGACY)
            .xmap(e -> e.map(plan -> plan, BalancePlan::migrate), Either::left);

    // 旧档没有卡片位置。按各目标占已分配槽数的比例保留方向与权重。
    private static BalancePlan migrate(Map<ResourceLocation, Map<ResourceLocation, List<SuppressionAllocation>>> old) {
        Set<ResourceLocation> ids = new LinkedHashSet<>();
        List<Link> links = new ArrayList<>();
        old.forEach((source, targets) -> {
            ids.add(source);
            int sum = targets.values().stream().mapToInt(List::size).sum();
            targets.forEach((target, slots) -> {
                if (!source.equals(target) && !slots.isEmpty()) {
                    ids.add(target);
                    links.add(new Link(source, target, true, 100d * slots.size() / sum, new Point(0, 0), 0));
                }
            });
        });
        return new BalancePlan(EMPTY.layout(ids).cards, links);
    }

    // 线上每个模块 ID 只发一次。坐标用有符号短整数，直接箭头不携带几何数据。
    public static final StreamCodec<RegistryFriendlyByteBuf, BalancePlan> STREAM_CODEC = StreamCodec.of((buf, plan) -> {
        Map<ResourceLocation, Integer> ids = new HashMap<>();
        buf.writeVarInt(plan.cards.size());
        plan.cards.forEach((id, at) -> {
            ids.put(id, ids.size());
            buf.writeResourceLocation(id);
            buf.writeShort(at.x).writeShort(at.y);
        });
        buf.writeVarInt(plan.links.size());
        for (var l : plan.links) {
            buf.writeVarInt(ids.get(l.source));
            buf.writeVarInt(ids.get(l.target));
            buf.writeBoolean(l.percent).writeDouble(l.amount).writeDouble(l.daily);
            if (l.area()) buf.writeShort(l.center.x).writeShort(l.center.y).writeShort(l.radius);
        }
    }, buf -> {
        Map<ResourceLocation, Point> cards = new LinkedHashMap<>();
        int size = buf.readVarInt();
        if (size < 0 || size > 512) throw new IllegalArgumentException("Invalid card count");
        for (int i = 0; i < size; i++) {
            if (cards.put(buf.readResourceLocation(), readPoint(buf)) != null)
                throw new IllegalArgumentException("Duplicate card");
        }
        var ids = List.copyOf(cards.keySet());
        var links = new ArrayList<Link>();
        int count = buf.readVarInt();
        if (count < 0 || count > MAX_LINKS) throw new IllegalArgumentException("Invalid link count");
        for (int i = 0; i < count; i++) {
            var from = ids.get(buf.readVarInt());
            var to = ids.get(buf.readVarInt());
            boolean percent = buf.readBoolean();
            double amount = buf.readDouble(), daily = buf.readDouble();
            boolean area = from.equals(to);
            var l = new Link(from, to, percent, amount, daily, area ? readPoint(buf) : new Point(0, 0), area ? buf.readShort() : 0);
            if (!l.valid()) throw new IllegalArgumentException("Invalid budget");
            links.add(l);
        }
        return new BalancePlan(cards, links);
    });

    private static Point readPoint(RegistryFriendlyByteBuf buf) {
        int x = buf.readShort(), y = buf.readShort();
        var point = new Point(x, y);
        if (!point.valid()) throw new IllegalArgumentException("Invalid position");
        return point;
    }
}
