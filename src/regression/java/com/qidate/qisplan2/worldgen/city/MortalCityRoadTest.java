package com.qidate.qisplan2.worldgen.city;

import com.google.gson.JsonParser;
import java.util.EnumMap;
import java.util.List;

/** 校验主干道真实横断面、圆弧路口以及建筑入口配置，不依赖客户端或注册表启动。 */
public final class MortalCityRoadTest {
    private MortalCityRoadTest() {}

    /** 固定几何尺寸属于设计约束；防止后续改路口时挤占车道、覆盖花坛或忘记旋转入口。 */
    public static void run() {
        medianGardens();
        collectorJunctions();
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

    /** 干道与支路分属两个坐标层，必须在最终合并层验证绿篱开口和行人通行。 */
    private static void collectorJunctions() {
        for(boolean vertical:new boolean[]{false,true}) {
            var collector=new MortalCityLayout.Road(vertical
                    ?new MortalCityLayout.Rect(173,80,227,700):new MortalCityLayout.Rect(80,173,700,227),vertical,200,true);
            var branches=List.of(
                    new MortalCityLayout.Road(vertical?new MortalCityLayout.Rect(80,291,173,309):new MortalCityLayout.Rect(291,80,309,173),!vertical,300,false),
                    new MortalCityLayout.Road(vertical?new MortalCityLayout.Rect(227,291,350,309):new MortalCityLayout.Rect(291,227,309,350),!vertical,300,false));
            for(int along=173;along<227;along++) {
                int x=vertical?along:312,z=vertical?312:along;
                var crossing=MortalCityRoadNetwork.surface(42,List.of(collector),branches,x,z);
                check(crossing==MortalCityRoadStyle.Surface.ROAD||crossing==MortalCityRoadStyle.Surface.MARKING
                        ||crossing==MortalCityRoadStyle.Surface.SIDEWALK,"Pedestrian crossing blocked by separator");
                if(along<194||along>=206) {
                    var mouth=MortalCityRoadNetwork.surface(42,List.of(collector),branches,vertical?along:300,vertical?300:along);
                    check(mouth==MortalCityRoadStyle.Surface.ROAD||mouth==MortalCityRoadStyle.Surface.MARKING,"Side street cannot reach motor lane");
                }
            }
            check(MortalCityRoadNetwork.surface(42,List.of(collector),branches,vertical?200:300,vertical?300:200)
                    ==MortalCityRoadStyle.Surface.CENTER,"Vehicle mouth unexpectedly removes central divider");
            check(MortalCityRoadNetwork.surface(42,List.of(collector),branches,vertical?175:330,vertical?330:175)
                    ==MortalCityRoadStyle.Surface.SIDEWALK,"Sidewalk outside junction lost");
        }
    }

    /** 横穿步道贯通两侧斑马线，宽路口退让到车道以外；花坛图案不能按区块重复。 */
    private static void medianGardens() {
        for(int x=-13;x<13;x++)check(MortalCityRoadStyle.sample(List.of(),x,60)==MortalCityRoadStyle.Surface.MEDIAN_WALK,"Broken median walkway");
        check(MortalCityRoadStyle.sample(List.of(),20,60)==MortalCityRoadStyle.Surface.MARKING,"Crosswalk disconnected from median walkway");
        var wide=new MortalCityLayout.Road(new MortalCityLayout.Rect(38,171,200,229),false,200,true);
        for(int z=178;z<222;z++)check(MortalCityRoadStyle.sample(List.of(wide),0,z)==MortalCityRoadStyle.Surface.ROAD,"Garden intrudes into wide junction");
        var helix=new MortalCityMedianGarden.Pattern(false,0,200,42);
        int oak=0,azalea=0,roses=0;
        for(int along=80;along<400;along++)for(int cross=-11;cross<11;cross++) {
            var p=new MortalCityMedianGarden.Pattern(false,cross+0.5,along+0.5,42);
            var plant=MortalCityMedianGarden.plant(p,80);
            if(plant==MortalCityMedianGarden.Plant.OAK_HEDGE)oak++;
            if(plant==MortalCityMedianGarden.Plant.AZALEA_HEDGE)azalea++;
            var rose=MortalCityMedianGarden.plant(new MortalCityMedianGarden.Pattern(true,cross+0.5,along+0.5,42),80);
            if(rose==MortalCityMedianGarden.Plant.ROSE)roses++;
            var shifted=MortalCityMedianGarden.plant(new MortalCityMedianGarden.Pattern(false,cross+0.5,along+80.5,42),80);
            if(plant==MortalCityMedianGarden.Plant.OAK_HEDGE||plant==MortalCityMedianGarden.Plant.AZALEA_HEDGE)
                check(plant==shifted,"Helix resets instead of following continuous period");
        }
        check(oak>0&&azalea>0&&roses>0,"Missing garden pattern");
        check(MortalCityMedianGarden.tree(helix,5,List.of(),0,200)==null,"Tree blocks crossing approach");
        boolean first=false,second=false;
        for(int i=-8;i<8;i++){if(MortalCityMedianGarden.pattern(42,i*768,200).rose())first=true;else second=true;}
        check(first&&second,"Only one median style selected");
    }

    /** 失败信息直接指出违反的道路设计约束。 */
    private static void check(boolean condition, String message) { if (!condition) throw new AssertionError(message); }
}
