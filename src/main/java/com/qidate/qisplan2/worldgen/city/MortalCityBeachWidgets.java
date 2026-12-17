package com.qidate.qisplan2.worldgen.city;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** 沙滩散布采用固定候选网格与格内随机偏移；跨区块查询同一候选，不依赖生成顺序。 */
final class MortalCityBeachWidgets {
    private static final int CELL = 24;
    record Spec(int width, int depth, double chance) {}
    record Placement(MortalCityLayout.Placement placement, int groundHeight) {}
    private MortalCityBeachWidgets() {}

    /** 每格最多一个组件，周围保留空隙；只接受完整占地同高的干燥沙滩，避免悬空与入水。 */
    static List<Placement> plan(long seed, MortalCityLayout.Rect chunk, List<Spec> specs) {
        List<Placement> result = new ArrayList<>();
        if (specs.isEmpty()) return result;
        for (int gx = Math.floorDiv(chunk.x(), CELL); gx <= Math.floorDiv(chunk.maxX()-1, CELL); gx++)
            for (int gz = Math.floorDiv(chunk.z(), CELL); gz <= Math.floorDiv(chunk.maxZ()-1, CELL); gz++) {
                long salt = MortalCityTerrain.hash(seed ^ 0xbeeacL, gx, gz);
                Random random = new Random(salt);
                int index = random.nextInt(specs.size()), turn = random.nextInt(4);
                Spec spec = specs.get(index);
                if (random.nextDouble() >= spec.chance()) continue;
                int w = turn % 2 == 0 ? spec.width() : spec.depth();
                int d = turn % 2 == 0 ? spec.depth() : spec.width();
                if (w > CELL - 8 || d > CELL - 8) continue;
                int x = gx * CELL + 4 + random.nextInt(CELL - 8 - w + 1);
                int z = gz * CELL + 4 + random.nextInt(CELL - 8 - d + 1);
                var bounds = new MortalCityLayout.Rect(x, z, x + w, z + d);
                if (!bounds.intersects(chunk)) continue;
                var c = MortalCityTerrain.sample(seed,x,z);
                if (!c.dryBeach() || c.coastDistance() >= 95 || c.riverDistance() < 32 || (c.halfHeight() & 1) != 0) continue;
                boolean valid = true;
                for (int px = x - 1; px <= x + w && valid; px++)
                    for (int pz = z - 1; pz <= z + d; pz++) {
                        var other = MortalCityTerrain.sample(seed,px,pz);
                        if (MortalCityTerrain.boardwalk(seed,px,pz) || !other.dryBeach() || other.riverDistance()<32 || other.halfHeight()!=c.halfHeight()) { valid=false; break; }
                    }
                if (valid) result.add(new Placement(new MortalCityLayout.Placement(index,turn,bounds,salt), c.halfHeight()/2));
            }
        return List.copyOf(result);
    }
}
