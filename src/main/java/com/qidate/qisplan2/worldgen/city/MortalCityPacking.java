package com.qidate.qisplan2.worldgen.city;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;

/** 有界二维地块规划：比较单栋与横纵拆分方案，不把整列宽度强加给每栋建筑。 */
final class MortalCityPacking {
    static final int ROAD_WIDTH = MortalCityLayout.SECONDARY_HALF * 2;
    private record Size(int width, int depth, int budget) {}
    record Node(double occupied, boolean vertical, int cut, Node first, Node second) {
        boolean split() { return first != null; }
    }
    private record Cut(boolean vertical, int position, double estimate) {}
    private final List<MortalCityLayout.Footprint> templates;
    private final Map<Size, Node> memo = new HashMap<>();
    private final int minimum;

    /** 同一次规划复用尺寸子问题；仅参与生成的模板才影响地块划分。 */
    MortalCityPacking(List<MortalCityLayout.Footprint> templates) {
        this.templates = templates.stream().filter(f -> f.weight() > 0 && f.chance() > 0).toList();
        minimum = this.templates.stream().mapToInt(f -> Math.min(f.width(), f.depth())).min().orElse(64);
    }

    /** 最多四层前瞻，每层只展开排名靠前的切分，避免全局组合搜索。 */
    Node solve(int width, int depth) { return solve(width, depth, 4); }

    /** 面积评分自然计入道路消耗；小幅收益不足以抵消增加道路和零碎地块的代价。 */
    private Node solve(int width, int depth, int budget) {
        Size key = new Size(width, depth, budget);
        Node saved = memo.get(key);
        if (saved != null) return saved;
        double direct = bestArea(width, depth);
        Node best = new Node(direct, false, 0, null, null);
        if (budget > 0 && (width >= minimum * 2 + ROAD_WIDTH || depth >= minimum * 2 + ROAD_WIDTH)) {
            List<Cut> choices = new ArrayList<>();
            for (boolean vertical : new boolean[]{true, false}) {
                int length = vertical ? width : depth;
                LinkedHashSet<Integer> positions = new LinkedHashSet<>();
                positions.add((length - ROAD_WIDTH) / 2);
                for (var f : templates) for (int side : new int[]{f.plotWidth(0), f.plotDepth(0),f.plotWidth(1),f.plotDepth(1)}) for (int margin : new int[]{0, 4, 8}) {
                    positions.add(side + margin); positions.add(length - ROAD_WIDTH - side - margin);
                }
                for (int cut : positions) {
                    int remaining = length - ROAD_WIDTH - cut;
                    if (cut < minimum || remaining < minimum) continue;
                    double a = bestArea(vertical ? cut : width, vertical ? depth : cut);
                    double b = bestArea(vertical ? remaining : width, vertical ? depth : remaining);
                    // 初筛也考虑更大子块可继续容纳多栋，避免把大块只按一栋的面积估计。
                    double potential = a + b + 0.08 * (width * (double) depth - ROAD_WIDTH * (vertical ? depth : width));
                    if (a > 0 && b > 0) choices.add(new Cut(vertical, cut, potential));
                }
            }
            choices.sort(Comparator.comparingDouble(Cut::estimate).reversed().thenComparingInt(Cut::position));
            for (int i = 0; i < Math.min(6, choices.size()); i++) {
                Cut cut = choices.get(i);
                int remaining = (cut.vertical() ? width : depth) - ROAD_WIDTH - cut.position();
                Node a = solve(cut.vertical() ? cut.position() : width, cut.vertical() ? depth : cut.position(), budget - 1);
                Node b = solve(cut.vertical() ? remaining : width, cut.vertical() ? depth : remaining, budget - 1);
                double occupied = a.occupied() + b.occupied();
                if (occupied > best.occupied() + 64) best = new Node(occupied, cut.vertical(), cut.position(), a, b);
            }
        }
        memo.put(key, best);
        return best;
    }

    /** 只估计能完整放入的最大模板，不拉伸或裁切 NBT。 */
    private double bestArea(int width, int depth) {
        double best = 0;
        for (var f : templates) for(int turn=0;turn<2;turn++) if (f.plotWidth(turn)<=width && f.plotDepth(turn)<=depth)
            best = Math.max(best, (double) f.plotWidth(turn) * f.plotDepth(turn));
        return best;
    }
}
