package com.qidate.qisplan2.worldgen.city;

import com.google.gson.JsonParser;
import java.util.EnumMap;
import java.util.List;

/** 校验主干道真实横断面、圆弧路口以及建筑入口配置，不依赖客户端或注册表启动。 */
public final class MortalCityRoadTest {
    private MortalCityRoadTest() {}

    /** 固定几何尺寸属于设计约束；防止后续改路口时挤占车道、覆盖花坛或忘记旋转入口。 */
    public static void run() {
        var counts = new EnumMap<MortalCityRoadStyle.Surface, Integer>(MortalCityRoadStyle.Surface.class);
        for (int x = -38; x < 38; x++) {
            var surface = MortalCityRoadStyle.sample(List.of(), x, 200);
            counts.merge(surface, 1, Integer::sum);
            check(surface == MortalCityRoadStyle.sample(List.of(), -x - 1, 200), "Road cross-section is not symmetric");
            check(surface == MortalCityRoadStyle.sample(List.of(), x - 768, 200), "Negative region seam changes road");
        }
        check(counts.get(MortalCityRoadStyle.Surface.MEDIAN) == 24, "Median interior must be 24 blocks");
        check(counts.get(MortalCityRoadStyle.Surface.MEDIAN_EDGE) == 2, "Median borders must total two blocks");
        check(counts.get(MortalCityRoadStyle.Surface.SIDEWALK) == 14, "Sidewalks must be seven blocks each");
        check(counts.get(MortalCityRoadStyle.Surface.MARKING) == 2, "Cycle lane separators must be one block each");
        check(counts.get(MortalCityRoadStyle.Surface.ROAD) == 34, "Motor/cycle lane widths changed");
        check(MortalCityRoadStyle.sample(List.of(), 19, 204) == MortalCityRoadStyle.Surface.MARKING, "Missing motor lane dash");
        check(MortalCityRoadStyle.sample(List.of(), 18, 204) == MortalCityRoadStyle.Surface.ROAD, "Inner lane is not six blocks");
        check(MortalCityRoadStyle.sample(List.of(), 25, 204) == MortalCityRoadStyle.Surface.ROAD, "Outer lane is not six blocks");
        check(MortalCityRoadStyle.sample(List.of(), 30, 204) == MortalCityRoadStyle.Surface.ROAD, "Cycle lane is not four blocks");
        check(MortalCityRoadStyle.sample(List.of(), 0, 0) == MortalCityRoadStyle.Surface.ROAD, "Median blocks intersection");
        check(MortalCityRoadStyle.sample(List.of(), 31, 31) == MortalCityRoadStyle.Surface.ROAD, "Missing rounded corner cut");
        check(MortalCityRoadStyle.sample(List.of(), 37, 37) == MortalCityRoadStyle.Surface.SIDEWALK, "Corner cuts through lot");
        check(MortalCityRoadStyle.sample(List.of(), 0, 46) == MortalCityRoadStyle.Surface.MEDIAN_EDGE, "Missing rounded median cap");
        var branch = new MortalCityLayout.Road(new MortalCityLayout.Rect(38, 191, 200, 209), false, 200);
        check(MortalCityRoadStyle.sample(List.of(branch), 0, 200) == MortalCityRoadStyle.Surface.ROAD, "T-junction median stays closed");
        check(MortalCityRoadStyle.sample(List.of(branch), 35, 200) == MortalCityRoadStyle.Surface.ROAD, "T-junction sidewalk blocks access");
        var legacy = MortalCityEntrances.read(JsonParser.parseString("{\"front\":\"west\"}").getAsJsonObject());
        check(legacy.size() == 1 && legacy.getFirst().side() == 1, "Legacy front config broken");
        var entries = MortalCityEntrances.read(JsonParser.parseString("{\"entrances\":[{\"side\":\"east\",\"role\":\"main\"},{\"side\":\"north\",\"role\":\"through\",\"offset\":0.25,\"width\":3},{\"side\":\"south\",\"role\":\"path\"}]}").getAsJsonObject());
        check(entries.size() == 3 && entries.get(1).worldSide(1) == 3, "Multi-entry rotation failed");
        check(entries.get(1).offset() == 0.25 && entries.get(1).role() == MortalCityEntrances.Role.THROUGH, "Entrance metadata lost");
        boolean rejected = false;
        try { MortalCityEntrances.read(JsonParser.parseString("{\"entrances\":[]}").getAsJsonObject()); }
        catch (IllegalArgumentException expected) { rejected = true; }
        check(rejected, "Missing main entrance should be rejected");
        System.out.println("Mortal City arterial cross-section, junctions and entrance configuration checks passed");
    }

    /** 失败信息直接指出违反的道路设计约束。 */
    private static void check(boolean condition, String message) { if (!condition) throw new AssertionError(message); }
}
