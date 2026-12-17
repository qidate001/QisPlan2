package com.qidate.qisplan2.worldgen.city;

import com.qidate.qisplan2.worldgen.city.MortalCityLayout.Rect;
import com.qidate.qisplan2.worldgen.city.MortalCityLayout.Road;

import java.util.ArrayList;
import java.util.List;

/** 先扣除环路、河岸和公共设施，再按实际可用的矩形划地。所有采样都在世界坐标中完成。 */
final class MortalCityBuildableLand {
    private static final int CELL=6;
    private static final int GAP=MortalCityPacking.ROAD_WIDTH;
    private MortalCityBuildableLand() {}

    static List<Rect> parcels(long seed, Rect area, List<MortalCityCivicSites.Site> civic,
                              int minimum, List<Road> roads) {
        if(area.width()<minimum || area.depth()<minimum)return List.of();
        var sites=civic.stream().map(MortalCityCivicSites.Site::reserve).filter(area::intersects).toList();
        if(sites.isEmpty() && MortalCityAtlas.buildable(seed,area) && MortalCityTerrain.buildable(seed,area))
            return List.of(area);

        int cols=Math.ceilDiv(area.width(),CELL), rows=Math.ceilDiv(area.depth(),CELL);
        boolean[][] free=new boolean[rows][cols];
        boolean[] previous=new boolean[cols+1];
        // 检验每格四角，最后一行和一列保留不足六格的余量。
        for(int j=0;j<=rows;j++){
            int z=Math.min(area.maxZ(),area.z()+j*CELL);
            boolean left=false,aboveLeft=false;
            for(int i=0;i<=cols;i++){
                int x=Math.min(area.maxX(),area.x()+i*CELL);
                boolean valid=MortalCityAtlas.district(seed,x,z).inward(x,z)>=55;
                if(valid) {
                    var terrain=MortalCityTerrain.sample(seed,x,z);
                    valid=terrain.coastDistance()>=127 && terrain.riverDistance()>=49;
                }
                if(i>0 && j>0 && valid && left && previous[i] && aboveLeft){
                    boolean clear=true;
                    for(var reserve:sites)if(reserve.x()<x && reserve.maxX()>area.x()+(i-1)*CELL
                            && reserve.z()<z && reserve.maxZ()>area.z()+(j-1)*CELL){clear=false;break;}
                    free[j-1][i-1]=clear;
                }
                aboveLeft=previous[i];previous[i]=valid;left=valid;
            }
        }
        List<Rect> parcels=new ArrayList<>();
        for(Rect r;(r=largest(area,free,minimum))!=null;){
            for(var other:parcels)separate(r,other,roads);
            parcels.add(r);
            // 后续矩形与已经划出的街坊之间预留一条支路。水岸本身无需补路。
            int firstX=Math.max(0,(r.x()-area.x()-GAP)/CELL);
            int lastX=Math.min(cols,Math.ceilDiv(r.maxX()-area.x()+GAP,CELL));
            for(int j=Math.max(0,(r.z()-area.z()-GAP)/CELL);j<rows && area.z()+j*CELL<r.maxZ()+GAP;j++)
                java.util.Arrays.fill(free[j],firstX,lastX,false);
        }
        return parcels;
    }

    /** 将每行上方的连续可建高度视为直方图，单调栈一次扫描求最大内接地块。 */
    private static Rect largest(Rect area,boolean[][] free,int minimum){
        int cols=free[0].length;
        int[] heights=new int[cols+1],stack=new int[cols+1];
        Rect best=null;
        int score=0;
        for(int j=0;j<free.length;j++){
            int top=0,z=Math.min(area.maxZ(),area.z()+(j+1)*CELL);
            for(int i=0;i<=cols;i++){
                if(i<cols)heights[i]=free[j][i]?heights[i]+1:0;
                while(top>0 && heights[stack[top-1]]>heights[i]){
                    int startZ=area.z()+(j+1-heights[stack[--top]])*CELL;
                    int startX=area.x()+(top==0?0:stack[top-1]+1)*CELL;
                    int endX=Math.min(area.maxX(),area.x()+i*CELL);
                    int w=endX-startX,d=z-startZ;
                    if(w>=minimum && d>=minimum && w*d>score){
                        score=w*d;best=new Rect(startX,startZ,endX,z);
                    }
                }
                stack[top++]=i;
            }
        }
        return best;
    }

    /** 裁地留下的支路短缺口延伸到环路或现有道路，只在完整路宽无建筑时延伸。 */
    static Road connect(long seed,Road road,List<MortalCityLayout.Placement> buildings,
                        List<MortalCityCivicSites.Site> sites,List<Road> network,List<Road> local){
        Rect r=road.bounds();
        for(int sign:new int[]{-1,1}){
            boolean vertical=road.vertical();
            int start=vertical?(sign<0?r.z():r.maxZ()):(sign<0?r.x():r.maxX());
            for(int step=0;step<80;step++){
                int along=start+sign*step+(sign<0?-1:0);
                int x=vertical?road.center():along,z=vertical?along:road.center();
                if(step==0 && local.stream().anyMatch(other->other!=road && other.bounds().contains(x,z)))break;
                if(MortalCityRoadNetwork.surface(seed,network,List.of(),x,z)!=MortalCityRoadStyle.Surface.PAVING
                        || !MortalCityTerrain.sample(seed,x,z).urban())break;
                if(MortalCityAtlas.district(seed,x,z).inward(x,z)>34)continue;
                int end=along+(sign>0?1:0);
                Rect extended=vertical?new Rect(r.x(),Math.min(r.z(),end),r.maxX(),Math.max(r.maxZ(),end))
                        :new Rect(Math.min(r.x(),end),r.z(),Math.max(r.maxX(),end),r.maxZ());
                if(buildings.stream().noneMatch(b->extended.intersects(b.bounds()))
                        && sites.stream().noneMatch(site->extended.intersects(site.reserve())))r=extended;
                break;
            }
        }
        return new Road(r,road.vertical(),road.center(),road.arterialAccess());
    }

    /** 仅限实际路口继续延长车行道，封闭的一端仍保留完整人行道。 */
    static Road protectEnds(Road road,List<MortalCityLayout.Placement> buildings){
        var r=road.bounds();
        int d=MortalCityLayout.SECONDARY_HALF;
        Rect start=road.vertical()?new Rect(r.x(),r.z()-d,r.maxX(),r.z()):new Rect(r.x()-d,r.z(),r.x(),r.maxZ());
        Rect end=road.vertical()?new Rect(r.x(),r.maxZ(),r.maxX(),r.maxZ()+d):new Rect(r.maxX(),r.z(),r.maxX()+d,r.maxZ());
        boolean before=true,after=true;
        for(var building:buildings){
            if(start.intersects(building.bounds()))before=false;
            if(end.intersects(building.bounds()))after=false;
        }
        return before && after?road:new Road(r,road.vertical(),road.center(),road.arterialAccess(),before,after);
    }

    /** 同一片连续土地拆成相邻街坊时，在保留的间隔内接一条支路。 */
    private static void separate(Rect a,Rect b,List<Road> roads){
        int x=Math.max(a.x(),b.x()),z=Math.max(a.z(),b.z());
        int endX=Math.min(a.maxX(),b.maxX()),endZ=Math.min(a.maxZ(),b.maxZ());
        if(x-endX==GAP && endZ-z>=GAP)
            roads.add(new Road(new Rect(endX,z,x,endZ),true,endX+GAP/2,false));
        if(z-endZ==GAP && endX-x>=GAP)
            roads.add(new Road(new Rect(x,endZ,endX,z),false,endZ+GAP/2,false));
    }
}
