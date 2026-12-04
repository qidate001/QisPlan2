package com.qidate.qisplan2.worldgen.city;

/** 连续坐标地形场：规划与区块生成共享同一结果，不依赖邻区块是否加载。 */
public final class MortalCityTerrain {
    public static final int SEA_LEVEL = 60;
    public static final int CITY_HEIGHT = 64;
    private MortalCityTerrain() {}

    /** halfHeight 为地表顶面的两倍，沙滩以半格台阶量化；距离为正表示位于陆地。 */
    public record Column(int halfHeight, double coastDistance, double riverDistance, boolean beach) {
        public boolean urban() { return coastDistance >= 110 && riverDistance >= 32; }
        public boolean dryBeach() { return beach && halfHeight > SEA_LEVEL * 2; }
    }

    /** 大尺度陆块叠加低频海湾，河道采用连续弯曲的中心线；出生点周围保留陆地。 */
    public static Column sample(long seed, int x, int z) {
        double coast = noise(seed, x / 2200.0, z / 2200.0) * 1400
                + noise(seed + 1, x / 700.0, z / 700.0) * 180
                + noise(seed + 2, x / 190.0, z / 190.0) * 24 + 180;
        coast = Math.max(coast, 850 - Math.hypot(x, z));
        double shift = noise(seed + 7, 0, z / 950.0) * 280
                + noise(seed + 8, 0, z / 270.0) * 40;
        double riverAxis = x - 1300 - shift;
        double river = Math.abs(riverAxis - Math.floor(riverAxis / 2800 + 0.5) * 2800)
                - (28 + 12 * (noise(seed + 9, 0, z / 500.0) + 1));
        river = Math.max(river, 700 - Math.hypot(x, z));
        double coastTop = coast < 0 ? SEA_LEVEL - Math.min(34, -coast * 0.075)
                : SEA_LEVEL + 4 * Math.min(1, coast / 90);
        double riverTop = river < 0 ? SEA_LEVEL - Math.min(9, -river * 0.24)
                : SEA_LEVEL + 4 * Math.min(1, river / 28);
        int half = (int)Math.floor(Math.min(coastTop, riverTop) * 2);
        return new Column(half, coast, river, coast >= -35 && coast < 95 || river >= -8 && river < 30);
    }

    /** 建筑完整占地必须落在可建设带内；细网格加安全余量避免海湾从检查点之间穿入。 */
    public static boolean buildable(long seed, MortalCityLayout.Rect bounds) {
        for (int x = bounds.x(); x <= bounds.maxX(); x += 8)
            for (int z = bounds.z(); z <= bounds.maxZ(); z += 8)
                if (!safe(sample(seed, x, z))) return false;
        for (int x = bounds.x(); x <= bounds.maxX(); x += 8)
            if (!safe(sample(seed, x, bounds.maxZ()))) return false;
        for (int z = bounds.z(); z <= bounds.maxZ(); z += 8)
            if (!safe(sample(seed, bounds.maxX(), z))) return false;
        return safe(sample(seed, bounds.maxX(), bounds.maxZ()));
    }

    /** 为采样间距与建筑边缘留出额外缓冲。 */
    private static boolean safe(Column c) { return c.coastDistance >= 126 && c.riverDistance >= 48; }

    /** 可重复坐标散列，也用于组件的稳定随机选址。 */
    public static long hash(long seed, int x, int z) {
        long v = seed ^ (x * 341873128712L) ^ (z * 132897987541L);
        v = (v ^ (v >>> 30)) * 0xbf58476d1ce4e5b9L;
        v = (v ^ (v >>> 27)) * 0x94d049bb133111ebL;
        return v ^ (v >>> 31);
    }

    /** 平滑值噪声，使用世界坐标保证正负坐标和区块边缘连续。 */
    private static double noise(long seed, double x, double z) {
        int ix = (int)Math.floor(x), iz = (int)Math.floor(z);
        double tx = smooth(x - ix), tz = smooth(z - iz);
        double a = value(seed, ix, iz), b = value(seed, ix + 1, iz);
        double c = value(seed, ix, iz + 1), d = value(seed, ix + 1, iz + 1);
        return (a + (b-a)*tx)*(1-tz) + (c+(d-c)*tx)*tz;
    }
    /** 将散列映射到 [-1, 1)。 */
    private static double value(long seed, int x, int z) { return (hash(seed,x,z) >>> 11) * 0x1.0p-52 - 1; }
    /** 三次平滑插值，使海岸及河道不出现格网折角。 */
    private static double smooth(double t) { return t*t*(3-2*t); }
}
