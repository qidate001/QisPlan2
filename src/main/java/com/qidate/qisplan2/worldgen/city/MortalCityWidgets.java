package com.qidate.qisplan2.worldgen.city;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** 在建筑占地之外的地块余量布置一排小组件，避开入口步道，不修改道路或建筑。 */
public final class MortalCityWidgets {
    public record Spec(int width, int depth, double chance, int minCount, int maxCount, int gap, int clearance) {
        public Spec {
            if (width < 1 || depth < 1 || !Double.isFinite(chance) || chance < 0 || chance > 1 || minCount < 1
                    || maxCount < minCount || maxCount > 32 || gap < 0 || clearance < 0) throw new IllegalArgumentException("Invalid city widget settings");
        }
    }
    private MortalCityWidgets() {}

    /** 每块地至多选择一种组件并生成一排；空间不足时整排不放，不挤进道路或入口。 */
    public static List<MortalCityLayout.Placement> plan(long seed, MortalCityLayout.Plan plan, List<MortalCityLayout.Rect> paths, List<Spec> specs) {
        List<MortalCityLayout.Placement> output = new ArrayList<>();
        if (specs.isEmpty()) return output;
        for (var lot : plan.blocks()) {
            Random random = new Random(seed ^ ((long) lot.x() * 341873128712L) ^ ((long) lot.z() * 132897987541L));
            int index = random.nextInt(specs.size());
            Spec spec = specs.get(index);
            if (random.nextDouble() >= spec.chance()) continue;
            int c = spec.clearance();
            var inside = new MortalCityLayout.Rect(lot.x() + c, lot.z() + c, lot.maxX() - c, lot.maxZ() - c);
            List<MortalCityLayout.Rect> forbidden = new ArrayList<>();
            for (var b : plan.buildings()) forbidden.add(expand(b.bounds(), c));
            for (var path : paths) if (path.width() > 0 && path.depth() > 0) forbidden.add(expand(path, c));
            int desired = spec.minCount() + random.nextInt(spec.maxCount() - spec.minCount() + 1);
            boolean placed = false;
            // 仅沿地块四边尝试整齐的一排，不扫描任意世界方块，也不会在大楼内部的空气中放桌子。
            for (int count = desired; count >= spec.minCount() && !placed; count--) for (int side = 0; side < 4 && !placed; side++) {
                boolean horizontal = side % 2 == 0;
                int w = horizontal ? spec.width() : spec.depth(), d = horizontal ? spec.depth() : spec.width();
                int length = count * (horizontal ? w : d) + (count - 1) * spec.gap();
                if (length > (horizontal ? inside.width() : inside.depth()) || w > inside.width() || d > inside.depth()) continue;
                // 平移整排以绕开主入口，仍保持各组件等距。
                int available = (horizontal ? inside.width() : inside.depth()) - length;
                for (int shift = 0; shift <= available && !placed; shift++) {
                    int sx = horizontal ? inside.x() + shift : side == 1 ? inside.x() : inside.maxX() - w;
                    int sz = horizontal ? side == 0 ? inside.z() : inside.maxZ() - d : inside.z() + shift;
                    List<MortalCityLayout.Placement> row = new ArrayList<>();
                    boolean blocked = false;
                    for (int i = 0; i < count; i++) {
                        int x = sx + (horizontal ? i * (w + spec.gap()) : 0), z = sz + (horizontal ? 0 : i * (d + spec.gap()));
                        var bounds = new MortalCityLayout.Rect(x, z, x + w, z + d);
                        if (forbidden.stream().anyMatch(bounds::intersects)) { blocked = true; break; }
                        row.add(new MortalCityLayout.Placement(index, horizontal ? 0 : 1, bounds, random.nextLong()));
                    }
                    if (!blocked) { output.addAll(row); placed = true; }
                }
            }
        }
        return List.copyOf(output);
    }

    /** 入口及建筑周围保留行走间距。 */
    private static MortalCityLayout.Rect expand(MortalCityLayout.Rect r, int distance) {
        return new MortalCityLayout.Rect(r.x() - distance, r.z() - distance, r.maxX() + distance, r.maxZ() + distance);
    }
}
