package com.qidate.qisplan2.worldgen.city;

import java.util.ArrayList;
import java.util.List;

/** 街区级连接关系：错位丁字口、单侧支干道、长街区及少量十字口，仍使用完整矩形用地。 */
public final class MortalCityStreetPattern {
    public record Pattern(List<MortalCityLayout.Road> roads,List<MortalCityLayout.Rect> districts) {}
    private MortalCityStreetPattern() {}

    /** 种子决定结构与轴向；入口位置保持 128 格级别间隔，避免相邻丁字路口挤成碎小路口。 */
    public static Pattern plan(long seed,int rx,int rz) {
        long hash=MortalCityTerrain.hash(seed^0x535452454554L,rx,rz);
        int mode=(int)Math.floorMod(hash,4),cx=256+128*(int)Math.floorMod(hash>>>5,3);
        int left=256+128*(int)Math.floorMod(hash>>>11,3),right=256+128*(int)Math.floorMod(hash>>>17,3);
        if(mode==0&&left==right)right=left==512?256:left+128;
        boolean transpose=(hash&256)!=0;
        // 每个城市单元覆盖四个规划区宽度。靠近中心交点的四个象限各留一块大地，
        // 次干道仍可错位和转向，避免把狭长市区仅有的可建区域分成小条。
        int span=MortalCityAtlas.SPACING/MortalCityLayout.REGION_SIZE;
        int u=Math.floorMod(transpose?rz:rx,span),v=Math.floorMod(transpose?rx:rz,span);
        if((u==0 || u==span-1) && (v==0 || v==span-1)){
            cx=u==0?Math.max(448,cx):Math.min(320,cx);
            if(u==0 || mode==3)left=v==0?Math.max(448,left):Math.min(320,left);
            else right=v==0?Math.max(448,right):Math.min(320,right);
        }
        int lo=MortalCityLayout.ARTERIAL_HALF,hi=768-lo,h=MortalCityRoadStyle.COLLECTOR_HALF_WIDTH;
        List<MortalCityLayout.Road> roads=new ArrayList<>();List<MortalCityLayout.Rect> districts=new ArrayList<>();
        roads.add(new MortalCityLayout.Road(new MortalCityLayout.Rect(cx-h,lo,cx+h,hi),true,cx,true));
        if(mode==2) {
            districts.add(new MortalCityLayout.Rect(lo,lo,cx-h,hi));
            districts.add(new MortalCityLayout.Rect(cx+h,lo,hi,hi));
        } else {
            roads.add(new MortalCityLayout.Road(new MortalCityLayout.Rect(lo,left-h,cx-h,left+h),false,left,true));
            districts.add(new MortalCityLayout.Rect(lo,lo,cx-h,left-h));
            districts.add(new MortalCityLayout.Rect(lo,left+h,cx-h,hi));
            if(mode==1)districts.add(new MortalCityLayout.Rect(cx+h,lo,hi,hi));
            else {
                if(mode==3)right=left;
                roads.add(new MortalCityLayout.Road(new MortalCityLayout.Rect(cx+h,right-h,hi,right+h),false,right,true));
                districts.add(new MortalCityLayout.Rect(cx+h,lo,hi,right-h));
                districts.add(new MortalCityLayout.Rect(cx+h,right+h,hi,hi));
            }
        }
        List<MortalCityLayout.Road> worldRoads=new ArrayList<>();List<MortalCityLayout.Rect> worldDistricts=new ArrayList<>();
        // 横纵轴转换同时影响中心坐标，不能仅旋转道路包围盒。
        for(var r:roads) {
            boolean vertical=transpose?!r.vertical():r.vertical();
            worldRoads.add(new MortalCityLayout.Road(transform(r.bounds(),rx,rz,transpose),vertical,r.center()+(vertical?rx:rz)*768,true));
        }
        for(var r:districts)worldDistricts.add(transform(r,rx,rz,transpose));
        return new Pattern(List.copyOf(worldRoads),List.copyOf(worldDistricts));
    }
    /** 仅交换局部坐标轴并平移，不旋转或剪切建筑模板。 */
    private static MortalCityLayout.Rect transform(MortalCityLayout.Rect r,int rx,int rz,boolean transpose) {
        return new MortalCityLayout.Rect(rx*768+(transpose?r.z():r.x()),rz*768+(transpose?r.x():r.z()),rx*768+(transpose?r.maxZ():r.maxX()),rz*768+(transpose?r.maxX():r.maxZ()));
    }
}
