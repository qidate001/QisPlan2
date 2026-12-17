package com.qidate.qisplan2.worldgen.city;
import java.util.List;
import java.util.function.BiPredicate;

/** 验证不规则空地裁切、设施活动区、负坐标及重复规划确定性。 */
public final class MortalCityParkTest {
    private MortalCityParkTest() {}
    public static void run() {
        var specs=List.of(new MortalCityParks.Spec(9,1,"horizontal_bar"),new MortalCityParks.Spec(6,1,"horizontal_bar"),new MortalCityParks.Spec(5,5,"table_tennis"));
        BiPredicate<Integer,Integer> available=(x,z)->x>3&&x<120-z/6&&z>3&&z<124&&!(x<32&&z<45);
        long seed=0;
        while(!MortalCityParks.sportsTile(seed,0,0))seed++;
        var park=MortalCityParks.plan(seed,0,0,available,specs);
        var again=MortalCityParks.plan(seed,0,0,available,specs);
        int courts=0;
        for(int x=-8;x<8;x++)for(int z=-8;z<8;z++)if(MortalCityParks.sportsTile(seed,x,z)){
            courts++;
            check(!MortalCityParks.sportsTile(seed,x+1,z) && !MortalCityParks.sportsTile(seed,x,z+1),"Adjacent courts");
        }
        check(courts>10 && courts<90,"Court density out of range");
        check(MortalCityParks.plan(seed,1,0,(x,z)->true,specs).facilities.isEmpty(),"Court in excluded tile");
        check(park.facilities.size()==4,"Expected two tables and both bars");
        check(park.facilities.equals(again.facilities)&&park.trees.equals(again.trees)&&park.benches.equals(again.benches),"Non-deterministic park");
        int paths=0,flowers=0,peak=0;
        for(int x=-2;x<130;x++)for(int z=-2;z<130;z++) {
            var s=park.sample(x,z);check(s.equals(again.sample(x,z)),"Sampling order changes park");
            if(s.surface()!=MortalCityParks.Surface.NONE)check(available.test(x,z),"Park overwrites protected land");
            if(s.surface()==MortalCityParks.Surface.PATH){paths++;check(s.height()==0,"Raised walkway");}
            if(s.surface()==MortalCityParks.Surface.FLOWERS)flowers++;
            peak=Math.max(peak,s.height());
        }
        check(paths>0&&flowers>0&&!park.trees.isEmpty()&&peak>0&&peak<=4,"Missing procedural garden features");
        for(var f:park.facilities) {
            var r=f.bounds();for(int x=r.x()-2;x<r.maxX()+2;x++)for(int z=r.z()-2;z<r.maxZ()+2;z++)
                check(park.sample(x,z).surface()==MortalCityParks.Surface.COURT,"No clearance around sport equipment");
        }
        for(int i=0;i<park.facilities.size();i++)for(int j=i+1;j<park.facilities.size();j++)check(!park.facilities.get(i).bounds().intersects(park.facilities.get(j).bounds()),"Overlapping equipment");
        for(var tree:park.trees)for(int dx=-3;dx<=3;dx++)for(int dz=-3;dz<=3;dz++)check(park.sample(tree.x()+dx,tree.z()+dz).surface()==MortalCityParks.Surface.GRASS,"Tree over path or facility");
        while(!MortalCityParks.sportsTile(seed,-1,-1))seed++;
        var negative=MortalCityParks.plan(seed,-1,-1,(x,z)->available.test(x+128,z+128),specs);
        check(!negative.facilities.isEmpty(),"Negative-coordinate park missing");
        var narrow=MortalCityParks.plan(42,0,0,(x,z)->x>50&&x<57,specs);
        check(narrow.facilities.isEmpty()&&narrow.trees.isEmpty(),"Facilities forced into narrow strip");
        System.out.println("Procedural park masks, sport clearance, terrain and deterministic planning passed");
    }
    private static void check(boolean value,String message){if(!value)throw new AssertionError(message);}
}
