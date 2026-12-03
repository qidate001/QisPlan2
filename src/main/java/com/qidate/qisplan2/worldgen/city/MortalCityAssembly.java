package com.qidate.qisplan2.worldgen.city;

/** 多段建筑的平面拼接；先在模板空间拼接，再整体旋转，不把世界北方误当成模板北边。 */
public final class MortalCityAssembly {
    public record Assembly(int width, int depth, MortalCityLayout.Rect main, MortalCityLayout.Rect addition) {}
    private MortalCityAssembly() {}

    /** 附属段贴边居中，不留缝、不重叠；四个方向都使用同一算法。 */
    public static Assembly attach(int width, int depth, int addedWidth, int addedDepth, String side) {
        int w = side.equals("north") || side.equals("south") ? Math.max(width, addedWidth) : width + addedWidth;
        int d = side.equals("west") || side.equals("east") ? Math.max(depth, addedDepth) : depth + addedDepth;
        int mx = (w - width) / 2, mz = (d - depth) / 2, ax = (w - addedWidth) / 2, az = (d - addedDepth) / 2;
        switch (side) {
            case "north" -> { mz = addedDepth; az = 0; }
            case "south" -> { mz = 0; az = depth; }
            case "west" -> { mx = addedWidth; ax = 0; }
            case "east" -> { mx = 0; ax = width; }
            default -> throw new IllegalArgumentException("Invalid attachment side: " + side);
        }
        return new Assembly(w, d, new MortalCityLayout.Rect(mx, mz, mx + width, mz + depth),
                new MortalCityLayout.Rect(ax, az, ax + addedWidth, az + addedDepth));
    }
}
