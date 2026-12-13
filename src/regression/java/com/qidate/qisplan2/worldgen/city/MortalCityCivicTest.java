package com.qidate.qisplan2.worldgen.city;

import java.util.List;
import java.util.HashSet;

/** 每城最低公共设施数量及重复抑制，使用真实医院平面尺寸而非小型占位模板。 */
public final class MortalCityCivicTest {
    private MortalCityCivicTest() {}
    public static void run(){
        var specs=List.of(new MortalCityCivicSites.Spec(0,176,236,1,"hospital"));
        for(long seed:new long[]{0,42,691,-913,3825})for(int gx=-1;gx<=1;gx++){
            var city=MortalCityAtlas.city(seed,gx,gx);var sites=MortalCityCivicSites.plan(seed,city,specs);
            check(sites.size()==1,"Missing hospital in "+city.id());var site=sites.getFirst();
            check(MortalCityAtlas.buildable(seed,site.reserve())&&MortalCityTerrain.buildable(seed,site.reserve()),"Hospital has invalid terrain");
            check(site.building().bounds().width()*site.building().bounds().depth()==176*236,"Hospital cropped or stretched");
            check(sites.equals(MortalCityCivicSites.plan(seed,city,specs)),"Hospital location unstable");
            check(MortalCityCivicSites.near(seed,site.regionX(),site.regionZ(),specs).contains(site),"Owning region cannot find hospital");
            for(var road:site.roads())check(!road.bounds().intersects(site.building().bounds()),"Hospital road cuts building");
            var a=site.reserve();int mid=(a.x()+a.maxX())/2;
            var road=new MortalCityLayout.Road(new MortalCityLayout.Rect(mid-9,a.z()-30,mid+9,a.maxZ()+30),true,mid,false);
            var clipped=MortalCityCivicSites.clip(List.of(road),sites);
            check(clipped.size()==2,"Hospital deletes entire connecting road");
            for(var segment:clipped)check(!segment.bounds().intersects(site.reserve()),"Old road crosses reserved hospital");
        }
        var expanded=List.of(new MortalCityCivicSites.Spec(0,176,236,1,"hospital"),new MortalCityCivicSites.Spec(1,125,278,1,"museum"),new MortalCityCivicSites.Spec(2,223,233,2,"school"));
        for(long seed:new long[]{0,42,691,-913,3825})for(int gx=-1;gx<=1;gx++){
            var sites=MortalCityCivicSites.plan(seed,MortalCityAtlas.city(seed,gx,gx),expanded);
            check(sites.size()==4,"Missing city facilities");
            for(int i=0;i<sites.size();i++)for(int j=i+1;j<sites.size();j++)check(!sites.get(i).reserve().intersects(sites.get(j).reserve()),"Facilities overlap");
        }
        var types=List.of(new MortalCityLayout.Footprint(155,98,0,10,1,0,"a",0),
                new MortalCityLayout.Footprint(155,98,0,10,1,0,"b",0),new MortalCityLayout.Footprint(155,98,0,10,1,0,"c",0));
        for(int rx=-2;rx<=2;rx++){
            var plan=MortalCityLayout.plan(492,rx,0,types);int[] counts=new int[3];var groups=new HashSet<Integer>();
            for(var building:plan.buildings()){counts[building.template()]++;groups.add(building.template());}
            check(groups.size()==3,"One template monopolizes comparable lots");
            for(int count:counts)check(count<plan.buildings().size()*0.5,"Repeated building dominates region");
        }
        System.out.println("City hospital minimum, full footprint, stable ownership and building diversity passed");
    }
    private static void check(boolean condition,String message){if(!condition)throw new AssertionError(message);}
}
