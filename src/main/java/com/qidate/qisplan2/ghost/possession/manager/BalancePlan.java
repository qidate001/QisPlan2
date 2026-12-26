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
                       Point center, int radius) {
        static final Codec<Link> CODEC = RecordCodecBuilder.create(i -> i.group(
                ResourceLocation.CODEC.fieldOf("from").forGetter(Link::source),
                ResourceLocation.CODEC.fieldOf("to").forGetter(Link::target),
                Codec.BOOL.fieldOf("percent").forGetter(Link::percent),
                Codec.DOUBLE.fieldOf("amount").forGetter(Link::amount),
                Point.CODEC.fieldOf("center").forGetter(Link::center),
                Codec.intRange(0, LIMIT).fieldOf("radius").forGetter(Link::radius)).apply(i, Link::new));

        public boolean area() { return source.equals(target); }

        public boolean includes(ResourceLocation id, Point pos) {
            if (!area()) return target.equals(id);
            if (source.equals(id)) return false;
            double dx = pos.x - center.x, dy = pos.y - center.y;
            return radius == 0 || dx * dx + dy * dy <= (double) radius * radius;
        }

        public Link geometry(Point point, int size) {
            return new Link(source, target, percent, amount, point, size);
        }

        public Link budget(boolean relative, double value) {
            return new Link(source, target, relative, value, center, radius);
        }

        public boolean valid() {
            return center.valid() && Double.isFinite(amount) && amount >= 0 && (!percent || amount <= 100)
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
        public double suppression(ResourceLocation target) {
            double pressure = incoming.getOrDefault(target, 0d);
            return pressure <= 0 ? 0 : 4 / (4 + strengths.getOrDefault(target, 0d) / pressure);
        }
    }

    public Result evaluate(Map<ResourceLocation, Double> strengths) {
        var shares = new ArrayList<Share>(links.size());
        Map<ResourceLocation, Double> spent = new HashMap<>(), incoming = new HashMap<>();
        for (Link l : links) {
            double total = strengths.getOrDefault(l.source, 0d);
            double used = spent.getOrDefault(l.source, 0d);
            double requested = l.percent ? total * (l.amount / 100) : l.amount;
            int count = 0;
            if (l.area()) {
                for (var e : cards.entrySet()) if (l.includes(e.getKey(), e.getValue())) count++;
            } else if (cards.containsKey(l.target)) count = 1;
            double left = Math.max(0, total - used);
            boolean shortfall = count > 0 && requested > left && (left == 0 || requested - left > 4 * Math.ulp(total));
            double funded = count == 0 || shortfall ? 0 : Math.min(left, requested);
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
            buf.writeBoolean(l.percent).writeDouble(l.amount);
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
            double amount = buf.readDouble();
            boolean area = from.equals(to);
            var l = new Link(from, to, percent, amount, area ? readPoint(buf) : new Point(0, 0), area ? buf.readShort() : 0);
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
