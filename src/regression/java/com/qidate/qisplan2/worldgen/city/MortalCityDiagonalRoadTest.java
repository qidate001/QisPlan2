package com.qidate.qisplan2.worldgen.city;

import java.util.List;
import java.util.HashSet;

/** 对现有实际尺寸验证干道走廊、正交内部道路、建筑覆盖率和餐厅重复上限。 */
public final class MortalCityDiagonalRoadTest {
    private MortalCityDiagonalRoadTest() {}
    public static void run() {
        streetPatterns();
        int horizontal=0,vertical=0,straight=0,food=0,total=0;double used=0,area=0;
        for(int rx=-8;rx<=8;rx++)for(int rz=-8;rz<=8;rz++) {
            var a=MortalCityRoadNetwork.world(42,rx*768,rz*768);
            var b=MortalCityRoadNetwork.world(42,(rx+1)*768,rz*768);
            var c=MortalCityRoadNetwork.world(42,rx*768,(rz+1)*768);
            if(Math.abs(b.z()-a.z())>1)horizontal++;else straight++;
            if(Math.abs(c.x()-a.x())>1)vertical++;else straight++;
            var q=MortalCityRoadNetwork.logical(42,a.x(),a.z());
            check(Math.abs(q.x()-rx*768)<0.001&&Math.abs(q.z()-rz*768)<0.001,"Network seam");
        }
        check(horizontal>0&&vertical>0&&straight>horizontal+vertical,"Missing corridor direction or too many diagonal roads");
        for(int rx=0;rx<4;rx++)for(int rz=0;rz<4;rz++) {
            var m=MortalCityRoadNetwork.metric(42,rx,rz);
            var ts=List.of(f(155,98,0,10,0,"a0",m),f(164,98,0,10,0,"a1",m),f(222,122,2,10,0,"a2",m),
                    f(88,126,3,10,0,"o0",m),f(166,92,1,10,0,"o1",m),f(153,143,1,10,0,"campus",m),
                    f(223,233,1,2,512,"school",m),f(125,278,1,1,768,"museum",m),f(37,25,1,3,384,"food",m));
            var plan=MortalCityLayout.plan(42,rx,rz,ts);
            int restaurants=0;
            for(var building:plan.buildings()) {
                var r=building.bounds();var t=ts.get(building.template());total++;
                if(building.template()==8){food++;restaurants++;}
                check(r.width()*r.depth()==t.width()*t.depth(),"Distorted NBT");used+=r.width()*r.depth();
                for(int x=r.x();x<r.maxX();x+=4)for(int z=r.z();z<r.maxZ();z+=4)
                    check(MortalCityRoadNetwork.surface(42,plan.networkRoads(),plan.roads(),x,z)==MortalCityRoadStyle.Surface.PAVING,"Road intersects NBT");
            }
            check(restaurants<=1,"Restaurant chain used as filler");
            for(var r:plan.blocks())area+=(double)r.width()*r.depth();
            for(int i=0;i<plan.buildings().size();i++)for(int j=i+1;j<plan.buildings().size();j++)
                check(!plan.buildings().get(i).bounds().intersects(plan.buildings().get(j).bounds()),"Building overlap");
        }
        check(used/area>0.8,"City parcels remain too empty: "+used/area);
        check(food<total/10,"Restaurant dominates city");
        System.out.println("Corridor city: buildings="+total+", restaurants="+food+", footprint/lot="+used/area+", horizontal="+horizontal+", vertical="+vertical);
    }
    /** 街区拓扑必须真正不同，且所有道路与地块恰好分割同一片路权内用地。 */
    private static void streetPatterns() {
        var counts=new HashSet<Integer>();var signatures=new HashSet<String>();int transposed=0;
        for(int rx=-3;rx<=3;rx++)for(int rz=-3;rz<=3;rz++) {
            var p=MortalCityStreetPattern.plan(42,rx,rz);
            check(p.equals(MortalCityStreetPattern.plan(42,rx,rz)),"Street pattern not deterministic");
            counts.add(p.districts().size());if(!p.roads().getFirst().vertical())transposed++;
            long area=0;
            for(var r:p.roads())area+=(long)r.bounds().width()*r.bounds().depth();
            for(var r:p.districts()) {
                check(r.width()>=180&&r.depth()>=180,"Unusable sliver district");
                area+=(long)r.width()*r.depth();
                for(var road:p.roads())check(!r.intersects(road.bounds()),"District crosses collector");
            }
            for(int i=0;i<p.districts().size();i++)for(int j=i+1;j<p.districts().size();j++)check(!p.districts().get(i).intersects(p.districts().get(j)),"Overlapping districts");
            check(area==692L*692,"Unaccounted street-pattern area");
            var signature=new StringBuilder();for(var r:p.roads())signature.append(r.vertical()).append(':').append(r.center()-(r.vertical()?rx:rz)*768).append(';');
            signatures.add(signature.toString());
        }
        check(counts.size()==3&&signatures.size()>12&&transposed>0&&transposed<49,"Repeating collector topology");
    }

    private static MortalCityLayout.Footprint f(int w,int d,int front,double weight,int distance,String group,MortalCityRoadNetwork.Metric m) {
        return new MortalCityLayout.Footprint(w,d,front,weight,1,distance,group,0,m,-1);
    }
    private static void check(boolean value,String message){if(!value)throw new AssertionError(message);}
}
