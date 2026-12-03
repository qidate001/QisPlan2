package com.qidate.qisplan2.worldgen.city;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** 纯坐标城市规划器：先规划道路和街区，再确定临街建筑，不访问世界或邻区块。 */
public final class MortalCityLayout {
    public static final int REGION_SIZE = 768;
    public static final int ARTERIAL_HALF = 13;
    public static final int SECONDARY_HALF = 9;
    private static final int GAP = 8;

    /** 半开矩形；最大边界不占用方块，避免相邻街区重叠一列。 */
    public record Rect(int x, int z, int maxX, int maxZ) {
        public int width() { return maxX - x; }
        public int depth() { return maxZ - z; }
        public boolean contains(int px, int pz) { return px >= x && px < maxX && pz >= z && pz < maxZ; }
        public boolean intersects(Rect other) {
            return x < other.maxX && maxX > other.x && z < other.maxZ && maxZ > other.z;
        }
    }
    /** 模板完整占地与其原始正门朝向；朝向编码为南、西、北、东。 */
    public record Footprint(int width, int depth, int front) {
        public Footprint {
            if (width <= 0 || depth <= 0 || front < 0 || front > 3) throw new IllegalArgumentException("Invalid city footprint");
        }
    }
    /** 道路中心线与完整路权范围；人行道属于道路，不属于建筑。 */
    public record Road(Rect bounds, boolean vertical, int center) {}
    /** rotation 为从原始模板起顺时针旋转的次数，bounds 为旋转后的完整占地。 */
    public record Placement(int template, int rotation, Rect bounds, long seed) {}
    /** 一份大街区规划是不可变值，生成结果只由种子、坐标和模板清单决定。 */
    public record Plan(List<Road> roads, List<Rect> blocks, List<Placement> buildings) {}

    private MortalCityLayout() {}

    /** 相邻大街区共用固定主干道边界，内部的分割位置独立变化，形成错位丁字路口。 */
    public static Plan plan(long worldSeed, int regionX, int regionZ, List<Footprint> templates) {
        long seed = worldSeed ^ ((long) regionX * 341873128712L) ^ ((long) regionZ * 132897987541L);
        Random random = new Random(seed);
        int x = regionX * REGION_SIZE, z = regionZ * REGION_SIZE;
        int splitX = x + 330 + random.nextInt(109);
        int leftZ = z + 315 + random.nextInt(139);
        int rightZ = leftZ < z + 384 ? z + 450 : z + 318;
        int minX = x + ARTERIAL_HALF, minZ = z + ARTERIAL_HALF;
        int maxX = x + REGION_SIZE - ARTERIAL_HALF, maxZ = z + REGION_SIZE - ARTERIAL_HALF;
        List<Road> roads = List.of(
                new Road(new Rect(splitX - SECONDARY_HALF, minZ, splitX + SECONDARY_HALF, maxZ), true, splitX),
                new Road(new Rect(minX, leftZ - SECONDARY_HALF, splitX - SECONDARY_HALF, leftZ + SECONDARY_HALF), false, leftZ),
                new Road(new Rect(splitX + SECONDARY_HALF, rightZ - SECONDARY_HALF, maxX, rightZ + SECONDARY_HALF), false, rightZ));
        List<Rect> blocks = List.of(
                new Rect(minX, minZ, splitX - SECONDARY_HALF, leftZ - SECONDARY_HALF),
                new Rect(minX, leftZ + SECONDARY_HALF, splitX - SECONDARY_HALF, maxZ),
                new Rect(splitX + SECONDARY_HALF, minZ, maxX, rightZ - SECONDARY_HALF),
                new Rect(splitX + SECONDARY_HALF, rightZ + SECONDARY_HALF, maxX, maxZ));
        List<Placement> buildings = new ArrayList<>();
        for (Rect block : blocks) {
            // 沿较长边排布，两排背靠背；不切割 NBT，也不把建筑压到交叉口上。
            boolean horizontal = block.width() >= block.depth();
            fillRow(block, horizontal ? 2 : 1, templates, random, buildings);
            fillRow(block, horizontal ? 0 : 3, templates, random, buildings);
        }
        return new Plan(roads, blocks, List.copyOf(buildings));
    }

    /** 从道路外沿起贴齐地块，随机挑选能放入余量的建筑，尾部余量保留为绿地。 */
    private static void fillRow(Rect block, int facing, List<Footprint> templates, Random random, List<Placement> result) {
        boolean horizontal = facing % 2 == 0;
        int cursor = (horizontal ? block.x : block.z) + GAP;
        int end = (horizontal ? block.maxX : block.maxZ) - GAP;
        int depthLimit = ((horizontal ? block.depth() : block.width()) - GAP) / 2;
        while (cursor < end) {
            List<Integer> candidates = new ArrayList<>();
            for (int i = 0; i < templates.size(); i++) {
                Footprint f = templates.get(i);
                int rotation = Math.floorMod(facing - f.front, 4);
                int width = rotation % 2 == 0 ? f.width : f.depth;
                int depth = rotation % 2 == 0 ? f.depth : f.width;
                if ((horizontal ? width : depth) <= end - cursor && (horizontal ? depth : width) <= depthLimit) candidates.add(i);
            }
            if (candidates.isEmpty()) break;
            int index = candidates.get(random.nextInt(candidates.size()));
            Footprint f = templates.get(index);
            int rotation = Math.floorMod(facing - f.front, 4);
            int width = rotation % 2 == 0 ? f.width : f.depth;
            int depth = rotation % 2 == 0 ? f.depth : f.width;
            int x = horizontal ? cursor : facing == 1 ? block.x : block.maxX - width;
            int z = horizontal ? facing == 2 ? block.z : block.maxZ - depth : cursor;
            result.add(new Placement(index, rotation, new Rect(x, z, x + width, z + depth), random.nextLong()));
            cursor += (horizontal ? width : depth) + GAP;
        }
    }

    /** 中心线两侧采用半开区间，保证主干道恰好 16+5+5 格、次干道 10+4+4 格。 */
    private static boolean inStrip(int coordinate, int halfWidth) { return coordinate >= -halfWidth && coordinate < halfWidth; }

    /** 地表类型：0 绿地，1 车行道，2 人行道，3 黄线，4 路缘。路口优先接通车行道。 */
    public static int surface(Plan plan, int x, int z) {
        int dx = Math.floorMod(x + REGION_SIZE / 2, REGION_SIZE) - REGION_SIZE / 2;
        int dz = Math.floorMod(z + REGION_SIZE / 2, REGION_SIZE) - REGION_SIZE / 2;
        boolean road = inStrip(dx, 8) || inStrip(dz, 8);
        boolean sidewalk = inStrip(dx, ARTERIAL_HALF) || inStrip(dz, ARTERIAL_HALF);
        boolean curb = dx == -9 || dx == 8 || dz == -9 || dz == 8;
        boolean line = (dx == 0 && Math.floorMod(z, 12) < 7 && !inStrip(dz, 13))
                || (dz == 0 && Math.floorMod(x, 12) < 7 && !inStrip(dx, 13));
        for (Road r : plan.roads) {
            // 次干道延长穿过主干道人行道，丁字路口也必须穿过另一条次干道的人行道。
            Rect b = r.bounds;
            int axis = r.vertical ? x : z;
            int along = r.vertical ? z : x;
            int start = (r.vertical ? b.z : b.x) - ARTERIAL_HALF;
            int end = (r.vertical ? b.maxZ : b.maxX) + ARTERIAL_HALF;
            int distance = axis - r.center;
            if (along < start || along >= end || !inStrip(distance, SECONDARY_HALF)) continue;
            sidewalk = true;
            if (inStrip(distance, 5)) {
                road = true;
                if (along < (r.vertical ? b.z : b.x) || along >= (r.vertical ? b.maxZ : b.maxX)) line = false;
                else if (distance == 0 && Math.floorMod(along, 10) < 5 && !inStrip(dx, 13) && !inStrip(dz, 13)) line = true;
            }
            curb |= distance == -6 || distance == 5;
        }
        return road ? line ? 3 : 1 : sidewalk ? curb ? 4 : 2 : 0;
    }
}
