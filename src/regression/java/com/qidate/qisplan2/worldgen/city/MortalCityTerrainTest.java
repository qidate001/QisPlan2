package com.qidate.qisplan2.worldgen.city;

import java.util.HashSet;
import java.util.List;

/** 检查水陆分布、出生安全、半格岸坡和组件在不同区块查询顺序下的一致性。 */
public final class MortalCityTerrainTest {
    private MortalCityTerrainTest() {}
    public static void run() {
        int ocean=0,river=0,beach=0,half=0,land=0;
        for(long seed:new long[]{42,691,-913}) {
            check(MortalCityTerrain.sample(seed,4,4).urban(),"Spawn submerged");
            for(int x=-4096;x<=4096;x+=16) for(int z=-4096;z<=4096;z+=16) {
                var c=MortalCityTerrain.sample(seed,x,z);
                check(c.halfHeight()>=52 && c.halfHeight()<=128,"Terrain outside height range");
                if(c.coastDistance()<0)ocean++;
                else if(c.riverDistance()<0)river++;
                if(c.urban())land++;
                if(c.dryBeach()) {
                    beach++; if((c.halfHeight()&1)!=0)half++;
                    check(Math.abs(c.halfHeight()-MortalCityTerrain.sample(seed,x+1,z).halfHeight())<=1,"Beach cliff");
                    check(Math.abs(c.halfHeight()-MortalCityTerrain.sample(seed,x,z+1).halfHeight())<=1,"Beach cliff");
                }
            }
        }
        check(ocean>1000 && river>100 && beach>100 && half>100 && land>1000,"Missing terrain type");
        var specs=List.of(new MortalCityBeachWidgets.Spec(5,5,0.65),new MortalCityBeachWidgets.Spec(5,5,0.65),new MortalCityBeachWidgets.Spec(5,5,0.65));
        var bounds=new MortalCityLayout.Rect(-1024,-1024,3072,3072);
        var all=MortalCityBeachWidgets.plan(42,bounds,specs);
        check(all.size()>10,"No beach decorations");
        var found=new HashSet<MortalCityBeachWidgets.Placement>();
        for(var p:all) {
            var r=p.placement().bounds();
            for(int cx=Math.floorDiv(r.x(),16);cx<=Math.floorDiv(r.maxX()-1,16);cx++)
                for(int cz=Math.floorDiv(r.z(),16);cz<=Math.floorDiv(r.maxZ()-1,16);cz++) {
                    var chunk=new MortalCityLayout.Rect(cx*16,cz*16,cx*16+16,cz*16+16);
                    var selected=MortalCityBeachWidgets.plan(42,chunk,specs);
                    check(selected.contains(p),"Cross-chunk decoration changed");found.add(p);
                }
            for(int x=r.x();x<r.maxX();x++)for(int z=r.z();z<r.maxZ();z++) {
                var c=MortalCityTerrain.sample(42,x,z);
                check(c.dryBeach() && c.halfHeight()==p.groundHeight()*2,"Floating or submerged parasol");
            }
        }
        check(found.size()==all.size(),"Decoration lost across chunks");
        for(int i=0;i<all.size();i++)for(int j=i+1;j<all.size();j++)
            check(!all.get(i).placement().bounds().intersects(all.get(j).placement().bounds()),"Parasol overlap");
        System.out.println("City terrain: ocean="+ocean+", river="+river+", beach="+beach+", half steps="+half+", parasols="+all.size());
    }
    private static void check(boolean condition,String message){if(!condition)throw new AssertionError(message);}
}
