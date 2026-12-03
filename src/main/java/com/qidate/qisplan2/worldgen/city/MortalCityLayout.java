package com.qidate.qisplan2.worldgen.city;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Random;

/** 纯坐标城市规划器：先规划道路和街区，再确定临街建筑，不访问世界或邻区块。 */
public final class MortalCityLayout {
    public static final int REGION_SIZE = 768;
    public static final int ARTERIAL_HALF = 13;
    public static final int SECONDARY_HALF = 9;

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

    /**
     * 建筑群决定街区尺度：先排紧凑的街区列，再在每列独立切横街。
     * 每个最终地块四周都是道路，而不是在大空地的两侧零散放楼。
     * 各列横街位置可错开；大区域边界仍共用主干道，保证无限生成时路网连续。
     */
    public static Plan plan(long worldSeed, int regionX, int regionZ, List<Footprint> templates) {
        if (templates.isEmpty()) throw new IllegalArgumentException("City requires footprints");
        Random random = new Random(worldSeed ^ ((long) regionX * 341873128712L) ^ ((long) regionZ * 132897987541L));
        boolean transpose = random.nextBoolean();
        int x = regionX * REGION_SIZE, z = regionZ * REGION_SIZE;
        int min = ARTERIAL_HALF, max = REGION_SIZE - ARTERIAL_HALF;
        // 每种模板的两个水平尺寸都可参与组合，尺寸不同的建筑不再共享最大模板的固定网格。
        List<Integer> widths = templates.stream().flatMap(f -> List.of(f.width(), f.depth()).stream()).distinct().sorted().toList();
        Footprint largest = templates.stream().max(Comparator.comparingLong(f -> (long) f.width() * f.depth())).orElseThrow();
        // 保留一个大建筑尺度和一个小建筑尺度，其余由长度组合求解，防止大模板撑大所有住宅地块。
        List<Integer> anchors = new ArrayList<>();
        int largeWidth = largest.front() % 2 == 0 ? largest.width() : largest.depth();
        if (largeWidth <= max - min) anchors.add(largeWidth);
        if (!anchors.isEmpty() && largeWidth + SECONDARY_HALF * 2 + widths.getFirst() <= max - min)
            anchors.add(widths.getFirst());
        List<Road> roads = new ArrayList<>();
        List<Rect> blocks = new ArrayList<>();
        List<Placement> buildings = new ArrayList<>();
        List<int[]> columns = partition(min, max, widths, anchors, random);
        for (int c = 0; c < columns.size(); c++) {
            int[] column = columns.get(c);
            if (c > 0) {
                int center = column[0] - SECONDARY_HALF;
                roads.add(road(x, z, new Rect(center - SECONDARY_HALF, min, center + SECONDARY_HALF, max), true, center, transpose));
            }
            int columnWidth = column[1] - column[0];
            List<Integer> depths = new ArrayList<>();
            for (Footprint f : templates) {
                if (fitsWidth(f.width(), columnWidth)) depths.add(f.depth());
                if (fitsWidth(f.depth(), columnWidth)) depths.add(f.width());
            }
            if (depths.isEmpty()) throw new IllegalArgumentException("No building fits city strip: " + columnWidth);
            List<int[]> rows = partition(min, max, depths.stream().distinct().sorted().toList(), List.of(), random);
            for (int r = 0; r < rows.size(); r++) {
                int[] row = rows.get(r);
                if (r > 0) {
                    int center = row[0] - SECONDARY_HALF;
                    roads.add(road(x, z, new Rect(column[0], center - SECONDARY_HALF, column[1], center + SECONDARY_HALF), false, center, transpose));
                }
                Rect block = translate(new Rect(column[0], row[0], column[1], row[1]), x, z, transpose);
                blocks.add(block);
                // 同一横街两侧优先使用相向的正门；模板允许四向旋转，不改变其完整尺寸。
                List<int[]> candidates = new ArrayList<>();
                double best = 0;
                for (int i = 0; i < templates.size(); i++) for (int turn = 0; turn < 4; turn++) {
                    Footprint f = templates.get(i);
                    int w = turn % 2 == 0 ? f.width() : f.depth();
                    int d = turn % 2 == 0 ? f.depth() : f.width();
                    if (w > block.width() || d > block.depth()) continue;
                    double occupancy = (double) w * d / ((double) block.width() * block.depth());
                    best = Math.max(best, occupancy);
                    candidates.add(new int[]{i, turn, w, d});
                }
                double minimumOccupancy = best * 0.94;
                candidates.removeIf(v -> (double) v[2] * v[3] / ((double) block.width() * block.depth()) < minimumOccupancy);
                if (candidates.isEmpty()) throw new IllegalArgumentException("No building fits city plot: " + block);
                int preferred = transpose ? (r % 2 == 0 ? 3 : 1) : (r % 2 == 0 ? 0 : 2);
                List<int[]> facingCandidates = candidates.stream().filter(v -> (templates.get(v[0]).front() + v[1]) % 4 == preferred).toList();
                int[] chosen = facingCandidates.isEmpty() ? candidates.get(random.nextInt(candidates.size()))
                        : facingCandidates.get(random.nextInt(facingCandidates.size()));
                int index = chosen[0], rotation = chosen[1], w = chosen[2], d = chosen[3];
                int facing = (templates.get(index).front() + rotation) % 4;
                int bx = facing == 1 ? block.x() : facing == 3 ? block.maxX() - w : block.x() + (block.width() - w) / 2;
                int bz = facing == 2 ? block.z() : facing == 0 ? block.maxZ() - d : block.z() + (block.depth() - d) / 2;
                buildings.add(new Placement(index, rotation, new Rect(bx, bz, bx + w, bz + d), random.nextLong()));
            }
        }
        return new Plan(List.copyOf(roads), List.copyOf(blocks), List.copyOf(buildings));
    }

    /** 宽度匹配只容许小幅铺装余量；学校不能迫使旁边住宅使用同样的大地块。 */
    private static boolean fitsWidth(int width, int available) {
        return width <= available && width >= available * 0.75;
    }

    /**
     * 有界的一维组合规划：将每个建筑尺寸与一条道路视为一个候选长度，
     * 动态规划寻找最少余量的组合，再打乱顺序、均分少量尾差。
     * 只处理一个 768 格区域的整数长度，计算量不随探索距离增加。
     */
    private static List<int[]> partition(int min, int max, List<Integer> options, List<Integer> anchors, Random random) {
        int roadWidth = SECONDARY_HALF * 2;
        int capacity = max - min + roadWidth;
        List<Integer> sizes = new ArrayList<>(anchors);
        for (int size : anchors) capacity -= size + roadWidth;
        List<Integer> choices = new ArrayList<>(options);
        Collections.shuffle(choices, random);
        int[] previous = new int[capacity + 1];
        Arrays.fill(previous, -1);
        previous[0] = 0;
        for (int length = 0; length <= capacity; length++) {
            if (previous[length] < 0) continue;
            for (int size : choices) {
                int next = length + size + roadWidth;
                if (next <= capacity && previous[next] < 0) previous[next] = size;
            }
        }
        int used = capacity;
        while (used > 0 && previous[used] < 0) used--;
        int rest = capacity - used;
        while (used > 0) { int size = previous[used]; sizes.add(size); used -= size + roadWidth; }
        if (sizes.isEmpty()) throw new IllegalArgumentException("City templates do not fit region");
        Collections.shuffle(sizes, random);
        for (int i = 0; i < rest; i++) sizes.set(i % sizes.size(), sizes.get(i % sizes.size()) + 1);
        List<int[]> result = new ArrayList<>();
        int cursor = min;
        for (int size : sizes) { result.add(new int[]{cursor, cursor + size}); cursor += size + roadWidth; }
        return result;
    }

    /** 整个区域可以交换横纵方向，保持所有道路、地块和建筑使用同一坐标系。 */
    private static Rect translate(Rect rect, int x, int z, boolean transpose) {
        return transpose ? new Rect(x + rect.z(), z + rect.x(), x + rect.maxZ(), z + rect.maxX())
                : new Rect(x + rect.x(), z + rect.z(), x + rect.maxX(), z + rect.maxZ());
    }

    /** 转换路段时同时转换中心线，供路口与人行道统一栅格化。 */
    private static Road road(int x, int z, Rect bounds, boolean vertical, int center, boolean transpose) {
        boolean worldVertical = transpose ? !vertical : vertical;
        return new Road(translate(bounds, x, z, transpose), worldVertical, center + (worldVertical ? x : z));
    }

    /** 中心线两侧采用半开区间，保证主干道恰好 16+5+5 格、次干道 10+4+4 格。 */
    private static boolean inStrip(int coordinate, int halfWidth) { return coordinate >= -halfWidth && coordinate < halfWidth; }

    /** 地表类型：0 地块铺装，1 车行道，2 人行道，3 黄线，4 路缘。路口优先接通车行道。 */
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
