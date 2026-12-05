package com.qidate.qisplan2.worldgen.city;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** 路灯只按确定性道路几何定位；杆位随模板旋转，邻区块查询得到同一组候选。 */
public final class MortalCityStreetlights {
    public record Spec(int width,int depth,int anchorX,int anchorZ,int front,String usage,int spacing) {}
    private MortalCityStreetlights() {}

    /** 同时采样映射后的骨干道路和世界坐标支路，仅返回当前区块相交的完整模板占地。 */
    public static List<MortalCityLayout.Placement> plan(long seed,MortalCityLayout.Plan plan,
            MortalCityLayout.Rect chunk,List<Spec> specs) {
        List<MortalCityLayout.Placement> result=new ArrayList<>();Set<String> used=new HashSet<>();
        var logical=MortalCityRoadNetwork.logical(seed,chunk.x(),chunk.z());
        int rx=(int)Math.floor(logical.x()/768),rz=(int)Math.floor(logical.z()/768);
        List<MortalCityLayout.Road> main=new ArrayList<>(plan.networkRoads());
        for(int x=rx-1;x<=rx+1;x++)for(int z=rz-1;z<=rz+1;z++) {
            main.add(new MortalCityLayout.Road(new MortalCityLayout.Rect(x*768-38,z*768,x*768+38,(z+1)*768),true,x*768));
            main.add(new MortalCityLayout.Road(new MortalCityLayout.Rect(x*768,z*768-38,(x+1)*768,z*768+38),false,z*768));
        }
        collect(seed,plan,chunk,specs,main,true,result,used);
        collect(seed,plan,chunk,specs,plan.roads(),false,result,used);
        return List.copyOf(result);
    }

    /** 直路两侧共用同一纵向节距；交叉口附近交给转角灯，不在路中央落杆。 */
    private static void collect(long seed,MortalCityLayout.Plan plan,MortalCityLayout.Rect chunk,List<Spec> specs,
            List<MortalCityLayout.Road> roads,boolean mapped,List<MortalCityLayout.Placement> out,Set<String> used) {
        for(var road:roads) {
            int half=(road.vertical()?road.bounds().width():road.bounds().depth())/2;
            int start=road.vertical()?road.bounds().z():road.bounds().x(),end=road.vertical()?road.bounds().maxZ():road.bounds().maxX();
            String usage=half<=9?"small_road":"road";
            List<Integer> choices=new ArrayList<>();for(int i=0;i<specs.size();i++)if(specs.get(i).usage().equals(usage))choices.add(i);
            if(choices.isEmpty())continue;
            int selected=choices.get(Math.floorMod(MortalCityTerrain.hash(seed,road.center(),road.vertical()?1:2),choices.size()));
            Spec spec=specs.get(selected);int spacing=spec.spacing();
            for(int along=Math.floorDiv(start,spacing)*spacing;along<end;along+=spacing) {
                if(along<start+12 || along>end-12)continue;
                boolean junction=false;
                for(var other:roads)if(other.vertical()!=road.vertical()) {
                    int a=other.vertical()?other.bounds().z():other.bounds().x(),b=other.vertical()?other.bounds().maxZ():other.bounds().maxX();
                    int h=(other.vertical()?other.bounds().width():other.bounds().depth())/2;
                    if(road.center()>=a-40 && road.center()<=b+40 && Math.abs(along-other.center())<h+12){junction=true;break;}
                }
                if(junction)continue;
                for(int side:new int[]{-1,1}) {
                    int across=road.center()+side*(half-3);
                    int x=road.vertical()?across:along,z=road.vertical()?along:across;
                    int facing=road.vertical()?(side<0?3:1):(side<0?0:2);
                    add(seed,plan,chunk,specs,selected,x,z,Math.floorMod(facing-spec.front(),4),mapped,out,used);
                }
            }
        }
        // 转角双臂灯目前仅用于骨干路交点，避免小支路频繁堆叠大型灯具。
        if(!mapped)return;
        int corner=-1;for(int i=0;i<specs.size();i++)if(specs.get(i).usage().equals("corner")){corner=i;break;}
        if(corner<0)return;
        for(var v:roads)if(v.vertical())for(var h:roads)if(!h.vertical()) {
            int x=v.center(),z=h.center();
            if(x<h.bounds().x()-38||x>h.bounds().maxX()+38||z<v.bounds().z()-38||z>v.bounds().maxZ()+38)continue;
            int hw=v.bounds().width()/2,hh=h.bounds().depth()/2;
            for(int sx:new int[]{-1,1})for(int sz:new int[]{-1,1}) {
                int turn=sx>0?(sz<0?0:1):(sz>0?2:3);
                add(seed,plan,chunk,specs,corner,x+sx*(hw-2),z+sz*(hh-2),turn,true,out,used);
            }
        }
    }

    /** 将局部杆位旋转到实际落点；检查完整占地，拒绝水岸、建筑和不合适的路面位置。 */
    private static void add(long seed,MortalCityLayout.Plan plan,MortalCityLayout.Rect chunk,List<Spec> specs,int index,
            int x,int z,int turn,boolean mapped,List<MortalCityLayout.Placement> out,Set<String> used) {
        if(mapped){var p=MortalCityRoadNetwork.world(seed,x+0.5,z+0.5);x=(int)Math.floor(p.x());z=(int)Math.floor(p.z());}
        // 查询余量必须覆盖模板的最长灯臂，不能假设所有路灯都不超过八格。
        int reach=specs.stream().mapToInt(s->Math.max(s.width(),s.depth())).max().orElse(0);
        if(x<chunk.x()-reach||x>chunk.maxX()+reach||z<chunk.z()-reach||z>chunk.maxZ()+reach)return;
        if(MortalCityRoadNetwork.surface(seed,plan.networkRoads(),plan.roads(),x,z)!=MortalCityRoadStyle.Surface.SIDEWALK)return;
        Spec s=specs.get(index);
        int ax=s.anchorX(),az=s.anchorZ();
        int dx=switch(turn){case 1->s.depth()-1-az;case 2->s.width()-1-ax;case 3->az;default->ax;};
        int dz=switch(turn){case 1->ax;case 2->s.depth()-1-az;case 3->s.width()-1-ax;default->az;};
        int w=turn%2==0?s.width():s.depth(),d=turn%2==0?s.depth():s.width();
        var bounds=new MortalCityLayout.Rect(x-dx,z-dz,x-dx+w,z-dz+d);
        if(!MortalCityTerrain.buildable(seed,bounds))return;
        for(var b:plan.buildings())if(b.bounds().intersects(bounds))return;
        // 同杆位先确定唯一候选，再按区块裁切；不能因某模板在邻区块没有切片就改选另一个。
        if(!used.add(x+":"+z))return;
        if(!bounds.intersects(chunk))return;
        out.add(new MortalCityLayout.Placement(index,turn,bounds,MortalCityTerrain.hash(seed,x,z)));
    }
}
