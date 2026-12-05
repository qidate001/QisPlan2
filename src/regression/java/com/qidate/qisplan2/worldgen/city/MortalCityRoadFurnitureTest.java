package com.qidate.qisplan2.worldgen.city;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import java.util.HashMap;

/** 验证道路断面、路口隔离设施断开，以及模板杆位与区块切片确定性。 */
public final class MortalCityRoadFurnitureTest {
    private MortalCityRoadFurnitureTest() {}
    public static void run() {
        var road=new MortalCityLayout.Road(new MortalCityLayout.Rect(173,80,227,700),true,200,true);
        var counts=new HashMap<MortalCityRoadStyle.Surface,Integer>();
        for(int x=173;x<227;x++)counts.merge(MortalCityRoadStyle.sampleLocal(List.of(road),x,300),1,Integer::sum);
        check(counts.getOrDefault(MortalCityRoadStyle.Surface.SIDEWALK,0)==14,"Sidewalk width");
        check(counts.getOrDefault(MortalCityRoadStyle.Surface.HEDGE,0)==4,"Two two-block hedges");
        check(counts.getOrDefault(MortalCityRoadStyle.Surface.HEDGE_EDGE,0)==4,"Iron edging width");
        check(counts.getOrDefault(MortalCityRoadStyle.Surface.CENTER,0)==2,"Yellow center width");
        check(MortalCityRoadStyle.sampleLocal(List.of(road),213,300)==MortalCityRoadStyle.Surface.HEDGE_EDGE,"Motor-side edging");
        check(MortalCityRoadStyle.sampleLocal(List.of(road),214,300)==MortalCityRoadStyle.Surface.HEDGE,"Edging must immediately touch leaves");
        check(MortalCityRoadStyle.sampleLocal(List.of(road),215,300)==MortalCityRoadStyle.Surface.HEDGE,"Two leaf rows");
        check(MortalCityRoadStyle.sampleLocal(List.of(road),216,300)==MortalCityRoadStyle.Surface.HEDGE_EDGE,"Cycle-side edging");
        check(MortalCityRoadStyle.sampleLocal(List.of(road),219,300)==MortalCityRoadStyle.Surface.ROAD,"Cycle lane must retain four blocks including edging overlay");
        check(MortalCityRoadStyle.sampleLocal(List.of(road),220,300)==MortalCityRoadStyle.Surface.SIDEWALK,"Sidewalk starts immediately after four-block cycle lane");
        var cross=new MortalCityLayout.Road(new MortalCityLayout.Rect(80,291,700,309),false,300,false);
        for(int x=178;x<222;x++) {
            var surface=MortalCityRoadStyle.sampleLocal(List.of(road,cross),x,300);
            check(surface!=MortalCityRoadStyle.Surface.HEDGE&&surface!=MortalCityRoadStyle.Surface.HEDGE_EDGE&&surface!=MortalCityRoadStyle.Surface.CENTER,"Barrier across junction");
        }
        var plan=new MortalCityLayout.Plan(List.of(),List.of(),List.of(),List.of(road));
        var specs=List.of(new MortalCityStreetlights.Spec(1,18,0,0,0,"road",64),
                new MortalCityStreetlights.Spec(7,1,4,0,1,"road",64),new MortalCityStreetlights.Spec(5,5,2,2,0,"corner",64));
        var whole=new MortalCityLayout.Rect(150,100,250,650);
        var lamps=MortalCityStreetlights.plan(42,plan,whole,specs);
        check(!lamps.isEmpty(),"No streetlights");
        check(lamps.equals(MortalCityStreetlights.plan(42,plan,whole,specs)),"Non-deterministic streetlights");
        for(var lamp:lamps) {
            var spec=specs.get(lamp.template());var origin=MortalCityTemplateTransform.templateOrigin(lamp,spec.width(),spec.depth(),1);
            var anchor=StructureTemplate.transform(
                    new BlockPos(spec.anchorX(),0,spec.anchorZ()),Mirror.NONE,
                    Rotation.values()[lamp.rotation()],BlockPos.ZERO).offset(origin);
            check(MortalCityRoadNetwork.surface(42,plan.networkRoads(),plan.roads(),anchor.getX(),anchor.getZ())==MortalCityRoadStyle.Surface.SIDEWALK,"Pole off sidewalk");
            var r=lamp.bounds();
            var chunk=new MortalCityLayout.Rect(Math.floorDiv(r.x(),16)*16,Math.floorDiv(r.z(),16)*16,Math.floorDiv(r.x(),16)*16+16,Math.floorDiv(r.z(),16)*16+16);
            check(MortalCityStreetlights.plan(42,plan,chunk,specs).contains(lamp),"Chunk-dependent lamp placement: "+lamp+" chunk="+chunk+" actual="+MortalCityStreetlights.plan(42,plan,chunk,specs));
        }
        System.out.println("Road furniture cross-section, junction and anchored lamp checks passed");
    }
    private static void check(boolean value,String message){if(!value)throw new AssertionError(message);}
}
