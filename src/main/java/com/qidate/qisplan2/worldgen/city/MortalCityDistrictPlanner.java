package com.qidate.qisplan2.worldgen.city;

import java.util.ArrayList;
import java.util.List;

/** 先由干道围出四边形街区，再在其中规划正交内部街道；不逐栋放大保护框。 */
final class MortalCityDistrictPlanner {
    private MortalCityDistrictPlanner() {}
    record District(List<MortalCityRoadNetwork.Point> polygon,MortalCityLayout.Rect interior) {}

    /** 在凸四边形中寻找最大轴对齐矩形，八格扫描端点，保留完整边界候选。 */
    static District district(long seed,MortalCityLayout.Rect logical) {
        var p=List.of(MortalCityRoadNetwork.world(seed,logical.x(),logical.z()),
                MortalCityRoadNetwork.world(seed,logical.maxX(),logical.z()),
                MortalCityRoadNetwork.world(seed,logical.maxX(),logical.maxZ()),
                MortalCityRoadNetwork.world(seed,logical.x(),logical.maxZ()));
        int min=(int)Math.ceil(p.stream().mapToDouble(MortalCityRoadNetwork.Point::z).min().orElseThrow());
        int max=(int)Math.floor(p.stream().mapToDouble(MortalCityRoadNetwork.Point::z).max().orElseThrow());
        List<Integer> cuts=new ArrayList<>();for(int z=min;z<=max;z+=8)cuts.add(z);cuts.add(max);
        for(var v:p) { cuts.add((int)Math.ceil(v.z()));cuts.add((int)Math.floor(v.z())); }
        cuts=cuts.stream().filter(z->z>=min&&z<=max).distinct().sorted().toList();
        MortalCityLayout.Rect best=null;long area=-1;
        for(int a:cuts)for(int c:cuts)if(c>a) {
            double left=Double.NEGATIVE_INFINITY,right=Double.POSITIVE_INFINITY;
            List<Double> levels=new ArrayList<>();levels.add((double)a);levels.add((double)c);
            for(var v:p)if(v.z()>a&&v.z()<c)levels.add(v.z());
            for(double z:levels) {var span=span(p,z,false);left=Math.max(left,span[0]);right=Math.min(right,span[1]);}
            int x=(int)Math.ceil(left),end=(int)Math.floor(right);
            long size=(long)(end-x)*(c-a);
            if(end>x&&size>area){best=new MortalCityLayout.Rect(x,a,end,c);area=size;}
        }
        if(best==null)throw new IllegalStateException("Invalid road district");
        return new District(p,best);
    }

    /** 横截或纵截凸四边形，返回实际街区边界。 */
    private static double[] span(List<MortalCityRoadNetwork.Point> p,double axis,boolean vertical) {
        double low=Double.POSITIVE_INFINITY,high=Double.NEGATIVE_INFINITY;
        for(int i=0;i<p.size();i++) {
            var a=p.get(i);var b=p.get((i+1)%p.size());
            double aa=vertical?a.x():a.z(),bb=vertical?b.x():b.z();
            double va=vertical?a.z():a.x(),vb=vertical?b.z():b.x();
            if(axis<Math.min(aa,bb)-1e-6||axis>Math.max(aa,bb)+1e-6)continue;
            if(Math.abs(bb-aa)<1e-6){low=Math.min(low,Math.min(va,vb));high=Math.max(high,Math.max(va,vb));}
            else {double v=va+(vb-va)*(axis-aa)/(bb-aa);low=Math.min(low,v);high=Math.max(high,v);}
        }
        return new double[]{low,high};
    }

    /** 正交支路穿过街区边缘余量接入真正干道，避免停在内接矩形的草坪边缘。 */
    static MortalCityLayout.Road connect(MortalCityLayout.Road road,District district) {
        var r=road.bounds();var box=district.interior();
        if(road.vertical()?(road.center()<box.x()||road.center()>=box.maxX()):(road.center()<box.z()||road.center()>=box.maxZ()))return road;
        var span=span(district.polygon(),road.center(),road.vertical());
        if(road.vertical()) {
            int start=r.z()==box.z()?(int)Math.floor(span[0]):r.z();
            int end=r.maxZ()==box.maxZ()?(int)Math.ceil(span[1]):r.maxZ();
            return new MortalCityLayout.Road(new MortalCityLayout.Rect(r.x(),start,r.maxX(),end),true,road.center(),false);
        }
        int start=r.x()==box.x()?(int)Math.floor(span[0]):r.x();
        int end=r.maxX()==box.maxX()?(int)Math.ceil(span[1]):r.maxX();
        return new MortalCityLayout.Road(new MortalCityLayout.Rect(start,r.z(),end,r.maxZ()),false,road.center(),false);
    }
}
