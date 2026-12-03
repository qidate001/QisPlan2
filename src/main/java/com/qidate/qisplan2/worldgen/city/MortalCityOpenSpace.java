package com.qidate.qisplan2.worldgen.city;

import java.util.ArrayList;
import java.util.List;

/** 处理已无法容纳完整建筑的退界余量；大用地先由规划器拆分，这里只负责留下的开放空间。 */
public final class MortalCityOpenSpace {
    private MortalCityOpenSpace() {}

    /** 把建筑周围余量分解为互不重叠的矩形，足够宽的部分作为绿地，窄条保留步道。 */
    public static List<MortalCityLayout.Rect> lawns(MortalCityLayout.Plan plan) {
        List<MortalCityLayout.Rect> result=new ArrayList<>();
        for(var lot:plan.blocks()) {
            var building=plan.buildings().stream().filter(b->lot.contains(b.bounds().x(),b.bounds().z())
                    &&lot.contains(b.bounds().maxX()-1,b.bounds().maxZ()-1)).findFirst();
            if(building.isEmpty()) { add(result,lot); continue; }
            var b=building.get().bounds();
            add(result,new MortalCityLayout.Rect(lot.x(),lot.z(),lot.maxX(),b.z()));
            add(result,new MortalCityLayout.Rect(lot.x(),b.maxZ(),lot.maxX(),lot.maxZ()));
            add(result,new MortalCityLayout.Rect(lot.x(),b.z(),b.x(),b.maxZ()));
            add(result,new MortalCityLayout.Rect(b.maxX(),b.z(),lot.maxX(),b.maxZ()));
        }
        return List.copyOf(result);
    }

    /** 至少十二格宽才设置绿地，边缘保留三格铺装通行带。 */
    private static void add(List<MortalCityLayout.Rect> result,MortalCityLayout.Rect r) {
        if(r.width()>=12&&r.depth()>=12)result.add(new MortalCityLayout.Rect(r.x()+3,r.z()+3,r.maxX()-3,r.maxZ()-3));
    }

    /** 入口优先，小组件周围保留一格铺装底座，不在桌椅底下放植物。 */
    public static boolean lawnAt(int x,int z,List<MortalCityLayout.Rect> lawns,List<MortalCityLayout.Rect> paths,
                                 List<MortalCityLayout.Placement> widgets) {
        if(lawns.stream().noneMatch(r->r.contains(x,z))||paths.stream().anyMatch(r->r.contains(x,z)))return false;
        for(var widget:widgets) { var r=widget.bounds(); if(x>=r.x()-1&&x<r.maxX()+1&&z>=r.z()-1&&z<r.maxZ()+1)return false; }
        return true;
    }
}
