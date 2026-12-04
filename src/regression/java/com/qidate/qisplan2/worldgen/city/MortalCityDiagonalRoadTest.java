package com.qidate.qisplan2.worldgen.city;

import java.util.List;

/** 稀疏随机路网：横纵斜路、直路保留、共享节点连续、完整建筑保护。 */
public final class MortalCityDiagonalRoadTest {
    private MortalCityDiagonalRoadTest() {}
    public static void run() {
        int horizontal=0,vertical=0,straight=0;
        for(int rx=-8;rx<=8;rx++)for(int rz=-8;rz<=8;rz++) {
            var a=MortalCityRoadNetwork.world(42,rx*768,rz*768);
            var b=MortalCityRoadNetwork.world(42,(rx+1)*768,rz*768);
            var c=MortalCityRoadNetwork.world(42,rx*768,(rz+1)*768);
            if(Math.abs(b.z()-a.z())>1)horizontal++;else straight++;
            if(Math.abs(c.x()-a.x())>1)vertical++;else straight++;
            var q=MortalCityRoadNetwork.logical(42,a.x(),a.z());
            check(Math.abs(q.x()-rx*768)<0.001&&Math.abs(q.z()-rz*768)<0.001,"Node inverse discontinuity");
        }
        check(horizontal>0&&vertical>0&&straight>horizontal+vertical,"Network not sparse or missing direction");
        for(long seed:new long[]{42,691})for(int rx=-2;rx<=2;rx++)for(int rz=-2;rz<=2;rz++) {
            var metric=MortalCityRoadNetwork.metric(seed,rx,rz);
            var templates=List.of(new MortalCityLayout.Footprint(153,143,1,10,1,0,"campus",0,metric,-1),
                    new MortalCityLayout.Footprint(164,98,0,10,1,0,"apartment",0,metric,-1));
            var plan=MortalCityLayout.plan(seed,rx,rz,templates);
            for(var candidate:plan.buildings()) {
                var f=templates.get(candidate.template());
                var placed=MortalCityRoadNetwork.place(seed,candidate,f.width(),f.depth());
                var r=placed.bounds();
                check(r.width()*r.depth()==f.width()*f.depth(),"Building deformed");
                for(int x=r.x();x<r.maxX();x+=3)for(int z=r.z();z<r.maxZ();z+=3) {
                    var q=MortalCityRoadNetwork.logical(seed,x+0.5,z+0.5);int u=(int)Math.floor(q.x()),v=(int)Math.floor(q.z());
                    check(candidate.bounds().contains(u,v),"Building outside polygon parcel");
                    check(MortalCityRoadStyle.sample(plan.roads(),u,v)==MortalCityRoadStyle.Surface.PAVING,"Road intersects building");
                }
            }
            for(int t=0;t<=768;t+=16) {
                var a=MortalCityRoadNetwork.world(seed,rx*768-0.001,rz*768+t);
                var b=MortalCityRoadNetwork.world(seed,rx*768+0.001,rz*768+t);
                check(Math.hypot(a.x()-b.x(),a.z()-b.z())<0.01,"Region road seam");
            }
        }
        System.out.println("Random city network: horizontal slopes="+horizontal+", vertical slopes="+vertical+", straight="+straight);
    }
    private static void check(boolean value,String message){if(!value)throw new AssertionError(message);}
}
