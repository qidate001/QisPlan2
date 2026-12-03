package com.qidate.qisplan2.worldgen.city;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Random;
import java.util.HashMap;
import java.util.Map;

/** 纯坐标城市规划器：先规划道路和街区，再确定临街建筑，不访问世界或邻区块。 */
public final class MortalCityLayout {
    public static final int REGION_SIZE = 768;
    public static final int ARTERIAL_HALF = MortalCityRoadStyle.HALF_WIDTH;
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
    public record Footprint(int width, int depth, int front, double weight, double chance, int minDistance, String group, int variant) {
        /** 旧调用默认普通建筑；同一组合建筑的完整与降级方案共享 group。 */
        public Footprint(int width, int depth, int front) { this(width, depth, front, 10, 1, 0, width + ":" + depth + ":" + front, 0); }
        public Footprint {
            if (width <= 0 || depth <= 0 || front < 0 || front > 3 || !Double.isFinite(weight) || weight < 0
                    || !Double.isFinite(chance) || chance < 0 || chance > 1 || minDistance < 0 || minDistance > 2048)
                throw new IllegalArgumentException("Invalid city footprint or generation policy");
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
     * 先产生确定性候选，再按同类建筑的稳定优先级检查邻区候选，最后用普通建筑填补被拒绝的地块。
     * 不读取已生成区块，不递归查询最终规划，因此无论先生成哪侧边界都得到相同结果。
     */
    public static Plan plan(long seed, int rx, int rz, List<Footprint> templates) {
        Plan own = candidates(seed, rx, rz, templates);
        Map<Long, Plan> neighbors = new HashMap<>();
        neighbors.put(regionKey(rx, rz), own);
        List<Placement> accepted = new ArrayList<>();
        for (Placement candidate : own.buildings()) {
            Footprint definition = templates.get(candidate.template());
            boolean rejected = false;
            int requiredDistance = templates.stream().filter(f -> f.group().equals(definition.group())).mapToInt(Footprint::minDistance).max().orElse(0);
            if (requiredDistance > 0) {
                int radius = (requiredDistance + REGION_SIZE - 1) / REGION_SIZE + 1;
                for (int x = rx - radius; x <= rx + radius && !rejected; x++) for (int z = rz - radius; z <= rz + radius && !rejected; z++) {
                    final int nx = x, nz = z;
                    Plan neighbor = neighbors.computeIfAbsent(regionKey(x, z), k -> candidates(seed, nx, nz, templates));
                    for (Placement other : neighbor.buildings()) {
                        if (candidate.equals(other) || !definition.group().equals(templates.get(other.template()).group())) continue;
                        double dx = ((double) candidate.bounds().x() + candidate.bounds().maxX() - other.bounds().x() - other.bounds().maxX()) / 2;
                        double dz = ((double) candidate.bounds().z() + candidate.bounds().maxZ() - other.bounds().z() - other.bounds().maxZ()) / 2;
                        int distance = requiredDistance;
                        if (dx * dx + dz * dz < (double) distance * distance && precedes(other, candidate)) { rejected = true; break; }
                    }
                }
            }
            if (!rejected) accepted.add(candidate);
            else {
                Rect lot = own.blocks().stream().filter(b -> b.contains(candidate.bounds().x(), candidate.bounds().z())
                        && b.contains(candidate.bounds().maxX() - 1, candidate.bounds().maxZ() - 1)).findFirst().orElseThrow();
                List<int[]> alternatives = new ArrayList<>();
                for (int i = 0; i < templates.size(); i++) {
                    Footprint f = templates.get(i);
                    if (templates.stream().anyMatch(g -> g.group().equals(f.group()) && g.minDistance() > 0) || f.weight() <= 0
                            || new Random(candidate.seed() ^ f.group().hashCode()).nextDouble() >= f.chance()) continue;
                    for (int turn = 0; turn < 4; turn++) {
                        int w = turn % 2 == 0 ? f.width() : f.depth(), d = turn % 2 == 0 ? f.depth() : f.width();
                        if (w <= lot.width() && d <= lot.depth()) alternatives.add(new int[]{i, turn, w, d});
                    }
                }
                if (!alternatives.isEmpty()) {
                    Random random = new Random(candidate.seed() ^ 0x615ab493L);
                    int[] replacement = choose(alternatives, templates, lot, random);
                    accepted.add(position(replacement, templates, lot, random.nextLong()));
                }
            }
        }
        return new Plan(own.roads(), own.blocks(), List.copyOf(accepted));
    }

    /** 无符号优先级相同时按坐标打破平局，避免互相淘汰或双方都通过。 */
    private static boolean precedes(Placement a, Placement b) {
        int cmp = Long.compareUnsigned(a.seed(), b.seed());
        return cmp < 0 || cmp == 0 && (a.bounds().x() < b.bounds().x() || a.bounds().x() == b.bounds().x() && a.bounds().z() < b.bounds().z());
    }

    private static long regionKey(int x, int z) { return ((long) x << 32) ^ (z & 0xffffffffL); }

    /**
     * 建筑群决定街区尺度：先排紧凑的街区列，再在每列独立切横街。
     * 每个最终地块四周都是道路，而不是在大空地的两侧零散放楼。
     * 各列横街位置可错开；大区域边界仍共用主干道，保证无限生成时路网连续。
     */
    private static Plan candidates(long worldSeed, int regionX, int regionZ, List<Footprint> templates) {
        if (templates.isEmpty()) throw new IllegalArgumentException("City requires footprints");
        Random random = new Random(worldSeed ^ ((long) regionX * 341873128712L) ^ ((long) regionZ * 132897987541L));
        boolean transpose = random.nextBoolean();
        int x = regionX * REGION_SIZE, z = regionZ * REGION_SIZE;
        int min = ARTERIAL_HALF, max = REGION_SIZE - ARTERIAL_HALF;
        // 每种模板的两个水平尺寸都可参与组合，尺寸不同的建筑不再共享最大模板的固定网格。
        List<Integer> widths = templates.stream().filter(f -> f.weight() > 0 && f.chance() > 0).flatMap(f -> List.of(f.width(), f.depth()).stream()).distinct().sorted().toList();
        Footprint largest = templates.stream().filter(f -> f.weight() > 0 && f.chance() > 0).max(Comparator.comparingLong(f -> (long) f.width() * f.depth())).orElseThrow();
        boolean weighted = templates.stream().anyMatch(f -> f.weight() != 10 || f.minDistance() != 0 || f.chance() != 1);
        if (weighted) {
            double total = templates.stream().mapToDouble(f -> f.weight() * f.chance()).sum(), roll = random.nextDouble() * total;
            for (Footprint f : templates) { roll -= f.weight() * f.chance(); if (roll < 0) { largest = f; break; } }
        }
        // 保留一个大建筑尺度和一个小建筑尺度，其余由长度组合求解，防止大模板撑大所有住宅地块。
        List<Integer> anchors = new ArrayList<>();
        int largeWidth = largest.front() % 2 == 0 ? largest.width() : largest.depth();
        if (largeWidth <= max - min) anchors.add(largeWidth);
        List<Integer> smallWidths = widths.stream().filter(w -> w < largeWidth && largeWidth + SECONDARY_HALF * 2 + w <= max - min).toList();
        if (!anchors.isEmpty() && !smallWidths.isEmpty()) anchors.add(smallWidths.get(random.nextInt(smallWidths.size())));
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
                if (f.weight() <= 0 || f.chance() <= 0) continue;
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
                    if (f.weight() <= 0 || new Random(worldSeed ^ ((long) block.x() << 32) ^ block.z() ^ f.group().hashCode()).nextDouble() >= f.chance()) continue;
                    int w = turn % 2 == 0 ? f.width() : f.depth();
                    int d = turn % 2 == 0 ? f.depth() : f.width();
                    if (w > block.width() || d > block.depth()) continue;
                    double occupancy = (double) w * d / ((double) block.width() * block.depth());
                    best = Math.max(best, occupancy);
                    candidates.add(new int[]{i, turn, w, d});
                }
                double minimumOccupancy = best * 0.94;
                if (!weighted) candidates.removeIf(v -> (double) v[2] * v[3] / ((double) block.width() * block.depth()) < minimumOccupancy);
                // 完整拼接能放入时只保留完整方案，不让可选附属馆变成一次额外抽签。
                Map<String, Integer> variants = new HashMap<>();
                for (int[] v : candidates) variants.merge(templates.get(v[0]).group(), templates.get(v[0]).variant(), Math::max);
                candidates.removeIf(v -> templates.get(v[0]).variant() < variants.get(templates.get(v[0]).group()));
                if (candidates.isEmpty()) continue;
                int preferred = transpose ? (r % 2 == 0 ? 3 : 1) : (r % 2 == 0 ? 0 : 2);
                List<int[]> facingCandidates = candidates.stream().filter(v -> (templates.get(v[0]).front() + v[1]) % 4 == preferred).toList();
                int[] chosen = choose(facingCandidates.isEmpty() ? candidates : facingCandidates, templates, block, random);
                buildings.add(position(chosen, templates, block, random.nextLong()));
            }
        }
        return new Plan(List.copyOf(roads), List.copyOf(blocks), List.copyOf(buildings));
    }

    /** 权重是合适候选中的相对权重，占地率仍参与评分，避免小建筑长期占据大地块。 */
    private static int[] choose(List<int[]> choices, List<Footprint> templates, Rect lot, Random random) {
        double total = 0;
        for (int[] v : choices) total += score(v, templates, lot);
        double roll = random.nextDouble() * total;
        for (int[] v : choices) { roll -= score(v, templates, lot); if (roll <= 0) return v; }
        return choices.getLast();
    }
    private static double score(int[] v, List<Footprint> templates, Rect lot) {
        return templates.get(v[0]).weight() * Math.pow((double) v[2] * v[3] / ((double) lot.width() * lot.depth()), 8);
    }
    /** 选中的整个组合占地贴齐主入口侧，子模板再在组合内部变换。 */
    private static Placement position(int[] chosen, List<Footprint> templates, Rect block, long seed) {
        int index = chosen[0], rotation = chosen[1], w = chosen[2], d = chosen[3];
        int facing = (templates.get(index).front() + rotation) % 4;
        int x = facing == 1 ? block.x() : facing == 3 ? block.maxX() - w : block.x() + (block.width() - w) / 2;
        int z = facing == 2 ? block.z() : facing == 0 ? block.maxZ() - d : block.z() + (block.depth() - d) / 2;
        return new Placement(index, rotation, new Rect(x, z, x + w, z + d), seed);
    }

    /** 街区带容许插入略窄的建筑吸收纵向尾差；最终候选仍优先选择占地率高的模板。 */
    private static boolean fitsWidth(int width, int available) {
        return width <= available && width >= available * 0.65;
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

    /** 保留几何查询入口：铺装、车道、人行道、标线、花坛边缘、花坛。 */
    public static int surface(Plan plan, int x, int z) {
        return switch (MortalCityRoadStyle.sample(plan.roads(), x, z)) {
            case PAVING -> 0; case ROAD -> 1; case SIDEWALK -> 2; case MARKING -> 3; case MEDIAN_EDGE -> 4; case MEDIAN -> 5;
        };
    }
}
