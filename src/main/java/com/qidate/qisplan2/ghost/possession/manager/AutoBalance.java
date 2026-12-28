package com.qidate.qisplan2.ghost.possession.manager;

import com.qidate.qisplan2.ghost.possession.manager.BalancePlan.Link;
import com.qidate.qisplan2.ghost.possession.manager.BalancePlan.Point;
import net.minecraft.resources.ResourceLocation;

import java.util.*;

/** 编辑器的一次性求解。输出普通百分比箭头，服务端按已有配平规则结算。 */
public final class AutoBalance {
    public static final int DEFAULT_BUDGET = 60;
    public static final int PRIORITY = 70;
    // 512 个模块的总量也在 double 可精确表示的整数范围内。
    private static final long UNITS = 10_000_000_000_000L;
    private static final Point ORIGIN = new Point(0, 0);

    private AutoBalance() {}

    /** 只适用于自动生成的百分比方案，日常端点保留完整的分配比例。 */
    public static BalancePlan withBudget(BalancePlan generated, double budget) {
        if (!Double.isFinite(budget) || budget < 0 || budget > 100)
            throw new IllegalArgumentException("Invalid budget");
        return new BalancePlan(generated.cards(), generated.links().stream()
                .map(l -> l.budget(true, l.daily() * (budget / 100), l.daily())).toList());
    }

    public static BalancePlan generate(Map<ResourceLocation, Double> strengths, double budget, ResourceLocation focus) {
        if (!Double.isFinite(budget) || budget < 0 || budget > 100 || strengths.size() > 512)
            throw new IllegalArgumentException("Invalid balance input");
        var ids = new ArrayList<>(strengths.keySet());
        ids.sort(Comparator.<ResourceLocation>comparingDouble(strengths::get).reversed()
                .thenComparing(ResourceLocation::toString));
        int n = 0;
        for (var id : ids) {
            double strength = strengths.get(id);
            if (!Double.isFinite(strength) || strength < 0) throw new IllegalArgumentException("Invalid strength");
            if (strength > 0) n++;
        }
        if (n < 2) return BalancePlan.EMPTY.layout(ids);
        boolean focused = focus != null && strengths.getOrDefault(focus, 0d) > 0;
        if (focused) {
            ids.remove(focus);
            ids.addFirst(focus);
        }
        // 归一化后用整数运输，避免微小的浮点尾差变成额外箭头。零强度卡保留在画布上。
        long[] supply = new long[n];
        double peak = strengths.get(ids.getFirst());
        if (focused) peak = Math.max(peak, strengths.get(ids.get(1)));
        for (int i = 0; i < n; i++)
            supply[i] = Math.max(1, Math.round(strengths.get(ids.get(i)) / peak * UNITS));
        long total = Arrays.stream(supply).sum();
        long[] demand = targets(supply, total, focused);
        var links = connect(ids, supply, demand, total, budget);
        boolean hub = focused || supply[0] >= total - supply[0];
        return new BalancePlan(layout(ids, n, hub), links);
    }

    /** 压制度随收到的强度与本体强度之比单调增加，先拉齐该比例。自身不能压制自己。 */
    private static long[] targets(long[] supply, long total, boolean focused) {
        var demand = supply.clone();
        long outside = total - supply[0];
        if (!focused && supply[0] <= outside) return demand;
        // 主体至少获得其余预算的七成。只有两个模块时，互相压制是唯一的满额解。
        demand[0] = focused && supply.length > 2
                ? Math.min(outside, Math.max(supply[0], Math.round(outside * (PRIORITY / 100d)))) : outside;
        long rest = total - demand[0], weight = outside;
        // 其余按强度降序。最强者若碰到外部供给上限，余量继续按比例分给后面各项。
        for (int i = 1; i < supply.length; i++) {
            long proportional = i == supply.length - 1 ? rest : Math.round((double)rest * supply[i] / weight);
            demand[i] = Math.min(total - supply[i], proportional);
            rest -= demand[i];
            weight -= supply[i];
        }
        return demand;
    }

    /**
     * 禁止自环的运输问题。剩余量 R 必须满足每个 i 的供给和需求之和不超过 R。
     * 一笔 i→j 只受第三方的余量约束。某一方达到等号时，余下所有流量只能经过它。
     * 因此每步消去一个供给或需求，或直接收尾，最多 2n-1 条边。
     */
    private static List<Link> connect(List<ResourceLocation> ids, long[] supply, long[] demand,
                                      long remaining, double budget) {
        long[] left = supply.clone();
        var links = new ArrayList<Link>();
        int target = 0;
        while (remaining > 0) {
            while (demand[target] == 0) target++;
            int source = Math.floorMod(target - 1, left.length);
            while (source != target && left[source] == 0) source = Math.floorMod(source - 1, left.length);
            int pivot = 0;
            for (int i = 1; i < left.length; i++)
                if (left[i] + demand[i] > left[pivot] + demand[pivot]) pivot = i;
            if (left[pivot] + demand[pivot] == remaining) {
                for (int i = 0; i < left.length; i++) {
                    if (i == pivot) continue;
                    add(links, ids, supply, i, pivot, left[i], budget);
                    add(links, ids, supply, pivot, i, demand[i], budget);
                }
                break;
            }
            long amount = Math.min(left[source], demand[target]);
            for (int i = 0; i < left.length; i++) {
                if (i != source && i != target) amount = Math.min(amount, remaining - left[i] - demand[i]);
            }
            add(links, ids, supply, source, target, amount, budget);
            left[source] -= amount;
            demand[target] -= amount;
            remaining -= amount;
        }
        return links;
    }

    private static void add(List<Link> links, List<ResourceLocation> ids, long[] supply,
                            int from, int to, long amount, double budget) {
        if (amount == 0) return;
        double daily = 100 * ((double)amount / supply[from]);
        links.add(new Link(ids.get(from), ids.get(to), true, daily * (budget / 100), daily, ORIGIN, 0));
    }

    /** 环形顺序与连线顺序一致。主体或独强者居中，多卡改用蛇形行列，未苏醒的卡片单独排在下方。 */
    private static Map<ResourceLocation, Point> layout(List<ResourceLocation> ids, int n, boolean hub) {
        Map<ResourceLocation, Point> cards = new LinkedHashMap<>();
        if (n == 2) {
            cards.put(ids.get(0), new Point(-104, 0));
            cards.put(ids.get(1), new Point(104, 0));
        } else if (n <= 12) {
            int first = hub && n >= 4 ? 1 : 0;
            if (first == 1) cards.put(ids.getFirst(), ORIGIN);
            int count = n - first;
            double chord = 2 * Math.sin(Math.PI / count);
            double rx = Math.max(first == 1 ? 184 : 148, 164 / chord);
            double ry = Math.max(first == 1 ? 102 : 83, 90 / chord);
            for (int i = 0; i < count; i++) {
                double angle = (2 * i + (count % 2 == 0 ? 1 : 0)) * Math.PI / count;
                cards.put(ids.get(first + i), new Point((int)Math.round(rx * Math.sin(angle)),
                        (int)Math.round(-ry * Math.cos(angle))));
            }
        } else {
            grid(cards, ids.subList(0, n), 0);
            if (hub) {
                int centerY = cards.values().stream().mapToInt(Point::y).max().orElseThrow() / 2;
                var mid = cards.entrySet().stream().min(Comparator.comparingDouble(e ->
                        Math.hypot(e.getValue().x(), e.getValue().y() - centerY))).orElseThrow().getKey();
                cards.put(mid, cards.put(ids.getFirst(), cards.get(mid)));
            }
        }
        int bottom = cards.values().stream().mapToInt(Point::y).max().orElse(0);
        grid(cards, ids.subList(n, ids.size()), bottom + 86);
        return cards;
    }

    private static void grid(Map<ResourceLocation, Point> cards, List<ResourceLocation> ids, int top) {
        int columns = (int)Math.ceil(Math.sqrt(ids.size()));
        for (int i = 0; i < ids.size(); i++) {
            int row = i / columns, col = i % columns;
            int width = Math.min(columns, ids.size() - row * columns);
            if (row % 2 != 0) col = width - 1 - col;
            cards.put(ids.get(i), new Point(82 * (2 * col - width + 1), top + row * 94));
        }
    }
}
