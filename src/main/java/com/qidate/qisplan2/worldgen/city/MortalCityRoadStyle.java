package com.qidate.qisplan2.worldgen.city;

import java.util.List;

/** 道路横断面与路口的纯坐标采样；与世界写入解耦，便于新增其他道路样式。 */
public final class MortalCityRoadStyle {
    public static final int MEDIAN_WIDTH = 26;
    public static final int SIDEWALK_WIDTH = 7;
    public static final int HALF_WIDTH = 38;
    private static final int DRIVE_HALF = 31;
    public static final int COLLECTOR_HALF_WIDTH = 27;
    private static final int COLLECTOR_DRIVE_HALF = 20;
    public enum Surface { PAVING, ROAD, MARKING, SIDEWALK, MEDIAN, MEDIAN_EDGE, HEDGE, HEDGE_EDGE, CENTER, MEDIAN_WALK }
    private MortalCityRoadStyle() {}

    /** 区域边界对应主干道中心，半格对称用于偶数宽道路。 */
    private static double distance(int coordinate) {
        int signed = Math.floorMod(coordinate + 384, 768) - 384;
        return Math.abs(signed + 0.5);
    }

    /** 根据真实端点延长车行道：集散道路接入主干道中心，内部支路仅穿过近侧人行道。
     * 内部支路不贯通中央花坛，但不能被七格人行道封住；普通街道仍延长到相交道路中心。 */
    private static int extension(MortalCityLayout.Road road, int endpoint) {
        int start=road.vertical()?road.bounds().z():road.bounds().x();
        if(endpoint==start?!road.extendStart():!road.extendEnd())return 0;
        int local = Math.floorMod(endpoint, MortalCityLayout.REGION_SIZE);
        return local == HALF_WIDTH || local == MortalCityLayout.REGION_SIZE - HALF_WIDTH
                ? road.arterialAccess() ? HALF_WIDTH : SIDEWALK_WIDTH : MortalCityLayout.SECONDARY_HALF;
    }

    /** 宽集散道路预留 54 格：铁活板门覆盖相邻车道边缘，不另占道路宽度。 */
    public static int driveHalf(MortalCityLayout.Road road) {
        return road.arterialAccess() && (road.vertical()?road.bounds().width():road.bounds().depth())>=COLLECTOR_HALF_WIDTH*2?COLLECTOR_DRIVE_HALF:5;
    }

    /** 当前点是否位于次干道的车行道；端点延长打通丁字路口的人行道。 */
    private static boolean secondaryDrive(List<MortalCityLayout.Road> roads, int x, int z) {
        for (var road : roads) {
            int axis = road.vertical() ? x : z, along = road.vertical() ? z : x;
            int start = road.vertical() ? road.bounds().z() : road.bounds().x();
            int end = road.vertical() ? road.bounds().maxZ() : road.bounds().maxX();
            if (axis >= road.center() - driveHalf(road) && axis < road.center() + driveHalf(road)
                    && along >= start - extension(road, start) && along < end + extension(road, end)) return true;
        }
        return false;
    }

    /** 到最近主干道支路口的纵向距离；来自两侧区域的道路都必须参与查询，避免区块接缝。 */
    private static double branchDistance(List<MortalCityLayout.Road> roads, boolean vertical, int axis, int along) {
        int center = Math.floorDiv(axis + 384, 768) * 768;
        double result = Double.POSITIVE_INFINITY;
        for (var road : roads) {
            if (!road.arterialAccess() || road.vertical() == vertical) continue;
            int start = vertical ? road.bounds().x() : road.bounds().z();
            int end = vertical ? road.bounds().maxX() : road.bounds().maxZ();
            if (start == center + HALF_WIDTH || end == center - HALF_WIDTH)
                result = Math.min(result, Math.abs(along - road.center() + 0.5));
        }
        return result;
    }

    /** 不同宽度的支干道需要不同退让，花池端头不能侵入四车道的转弯范围。 */
    private static double branchEndDistance(List<MortalCityLayout.Road> roads,boolean vertical,int axis,int along) {
        int center=Math.floorDiv(axis+384,768)*768;double result=Double.POSITIVE_INFINITY;
        for(var road:roads) {
            if(!road.arterialAccess()||road.vertical()==vertical)continue;
            int start=vertical?road.bounds().x():road.bounds().z(),end=vertical?road.bounds().maxX():road.bounds().maxZ();
            if(start==center+HALF_WIDTH||end==center-HALF_WIDTH)
                result=Math.min(result,Math.abs(along-road.center()+0.5)-driveHalf(road)-17);
        }
        return result;
    }

    /**
     * 横断面从中央向外：13 格半花坛、6 格车道、1 格虚线、6 格车道、1 格实线、4 格非机动车道、7 格人行道。
     * 路口移除花坛、停止线内不画车道线，增加斑马线；花坛端头与人行道内角使用圆弧。
     */
    public static Surface sample(List<MortalCityLayout.Road> roads, int x, int z) {
        double dx = distance(x), dz = distance(z);
        boolean vertical = dx < HALF_WIDTH, horizontal = dz < HALF_WIDTH;
        if (vertical || horizontal) {
            // 主干道十字路口，内侧人行道圆角只占道路预留范围，不切入建筑地块。
            if (vertical && horizontal) {
                if (dx >= DRIVE_HALF && dz >= DRIVE_HALF
                        && Math.hypot(HALF_WIDTH - dx, HALF_WIDTH - dz) <= SIDEWALK_WIDTH) return Surface.SIDEWALK;
                return Surface.ROAD;
            }
            boolean v = vertical;
            double cross = v ? dx : dz, alongCross = v ? dz : dx;
            int along = v ? z : x, axis = v ? x : z;
            double branch = branchDistance(roads, v, axis, along);
            double branchEnd=branchEndDistance(roads,v,axis,along);
            if (cross >= DRIVE_HALF) {
                if (secondaryDrive(roads, x, z)) return Surface.ROAD;
                // 丁字路口两侧内角采用四格圆弧，仍保留至少三格连续步道。
                if (branch >= 5 && branch < 9 && cross < DRIVE_HALF + 4
                        && Math.hypot(9 - branch, DRIVE_HALF + 4 - cross) > 4) return Surface.ROAD;
                return Surface.SIDEWALK;
            }
            if (cross < 13) {
                double endDistance = Math.min(alongCross - 59, branchEnd);
                // 圆弧端头后留六格横穿铺装，端头成为独立低矮花池。
                if(endDistance>=0 && endDistance<6)return Surface.MEDIAN_WALK;
                if (endDistance < 0) {
                    double radius = Math.hypot(cross, endDistance);
                    if (radius > 13) return Surface.ROAD;
                    if (radius >= 12) return Surface.MEDIAN_EDGE;
                }
                return cross >= 12 ? Surface.MEDIAN_EDGE : Surface.MEDIAN;
            }
            if ((alongCross>=59 && alongCross<65 || branchEnd>=0 && branchEnd<6) && Math.floorMod(axis,4)<2)return Surface.MARKING;
            if ((alongCross >= 68 && alongCross < 69 || branchEnd >= 9 && branchEnd < 10) && cross < 26) return Surface.MARKING;
            // 路口附近停止普通纵向标线，避免斑马线和车道虚线交织。
            if (branchEnd < 10 || alongCross < 69) return Surface.ROAD;
            int lane = (int) cross;
            if (lane == 26 || lane == 19 && Math.floorMod(along, 12) < 7) return Surface.MARKING;
            return Surface.ROAD;
        }
        return sampleLocal(roads,x,z);
    }

    /** 花坛端头相对位置；负值为圆弧头，0～6 为横穿步道，其后才允许高树。 */
    public static double medianEndDistance(List<MortalCityLayout.Road> roads,int x,int z) {
        boolean vertical=distance(x)<13;
        return Math.min(distance(vertical?z:x)-59,branchEndDistance(roads,vertical,vertical?x:z,vertical?z:x));
    }

    /** 世界坐标中的内部正交道路，不重复叠加规则网格主干道。 */
    public static Surface sampleLocal(List<MortalCityLayout.Road> roads,int x,int z) {
        if (secondaryDrive(roads, x, z)) {
            // 普通街道维持窄横断面，换用同一铺装材料；交叉口不贯穿中心线。
            int count = 0; MortalCityLayout.Road chosen = null;
            for (var road : roads) {
                int axis = road.vertical() ? x : z, along = road.vertical() ? z : x;
                int start = road.vertical() ? road.bounds().z() : road.bounds().x();
                int end = road.vertical() ? road.bounds().maxZ() : road.bounds().maxX();
                if (axis >= road.center() - driveHalf(road) && axis < road.center() + driveHalf(road) && along >= start - extension(road, start) && along < end + extension(road, end)) { count++; chosen = road; }
            }
            if (count == 1 && chosen != null) {
                int axis = chosen.vertical() ? x : z, along = chosen.vertical() ? z : x;
                if(driveHalf(chosen)==COLLECTOR_DRIVE_HALF) {
                    double cross=Math.abs(axis-chosen.center()+0.5);
                    // 十字路口及接近大路时切断隔离设施，留出停止线与转弯空间。
                    boolean junction=distance(along)<HALF_WIDTH+12;
                    for(var other:roads)if(other.vertical()!=chosen.vertical()) {
                        int start=other.vertical()?other.bounds().z():other.bounds().x();
                        int end=other.vertical()?other.bounds().maxZ():other.bounds().maxX();
                        if(chosen.center()>=start-30 && chosen.center()<=end+30
                                && Math.abs(along-other.center())<driveHalf(other)+8)junction=true;
                    }
                    if(junction)return Surface.ROAD;
                    if(cross<1)return Surface.CENTER;
                    if(cross>=14 && cross<16)return Surface.HEDGE;
                    // 两侧包边位于机动车道最外一格与非机动车道最内一格的路面上。
                    if(cross>=13 && cross<14 || cross>=16 && cross<17)return Surface.HEDGE_EDGE;
                    if((int)cross==7 && Math.floorMod(along,12)<7)return Surface.MARKING;
                    return Surface.ROAD;
                }
                if(!chosen.arterialAccess()) {
                    int start=chosen.vertical()?chosen.bounds().z():chosen.bounds().x();
                    int end=chosen.vertical()?chosen.bounds().maxZ():chosen.bounds().maxX();
                    int toEnd=Math.min(along-start,end-1-along);
                    // 横过支路口的人行横道连接左右四格步道，不再只有车辆中心虚线。
                    if(toEnd>=3&&toEnd<7)return Math.floorMod(axis,4)<2?Surface.MARKING:Surface.ROAD;
                }
                double approach = chosen.arterialAccess() ? distance(along) : Double.POSITIVE_INFINITY;
                if (approach >= 42 && approach < 46 && Math.floorMod(axis, 4) < 2) return Surface.MARKING;
                if (approach >= 49 && approach < 50) return Surface.MARKING;
                if (approach >= 50 && axis == chosen.center() && Math.floorMod(along, 10) < 5) return Surface.MARKING;
            }
            return Surface.ROAD;
        }
        for (var road : roads) if (road.bounds().contains(x, z)) return Surface.SIDEWALK;
        return Surface.PAVING;
    }
}
