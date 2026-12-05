package com.qidate.qisplan2.worldgen.city;

import java.util.ArrayList;
import java.util.List;

/** 有限城市的空间身份与城际交通。算法版本固定为 1，所有查询只依赖种子及坐标。 */
public final class MortalCityAtlas {
    public static final int SPACING=3072;
    public static final int MAX_RADIUS=800;
    private MortalCityAtlas() {}

    /** 城市 ID 独立于显示名称，重名、切换语言均不会改变城市归属。 */
    public record City(int gridX,int gridZ,int x,int z,int radius,long nameSeed) {
        public String id(){return "city_v1_"+gridX+"_"+gridZ;}
        /** 两种低频边界变化打破正圆轮廓，最大半径始终不超过 800 格。 */
        public double edge(double angle){return radius*(0.94+0.035*Math.sin(angle*3+(nameSeed&31))+0.025*Math.sin(angle*5));}
        /** 正数位于城内；城界含环城公路，建筑另留完整道路退距。 */
        public double inward(double px,double pz){double dx=px-x,dz=pz-z;return edge(Math.atan2(dz,dx))-Math.hypot(dx,dz);}
        public boolean contains(double px,double pz){return inward(px,pz)>=0;}
    }
    /** 出生城市固定中心，其余城市小幅错位；相邻城市之间始终留有千格以上自然间隔。 */
    public static City city(long seed,int gx,int gz){
        long h=MortalCityTerrain.hash(seed^0x434954595631L,gx,gz);
        int dx=gx==0&&gz==0?0:(int)Math.floorMod(h,257)-128;
        int dz=gx==0&&gz==0?0:(int)Math.floorMod(h>>>12,257)-128;
        return new City(gx,gz,gx*SPACING+dx,gz*SPACING+dz,680+(int)Math.floorMod(h>>>24,121),h);
    }
    /** 一个空间单元最多包含一座城市；边界余量保证不需要扫描整个世界。 */
    public static City district(long seed,int x,int z){return city(seed,Math.floorDiv(x+SPACING/2,SPACING),Math.floorDiv(z+SPACING/2,SPACING));}
    public static City at(long seed,int x,int z){var c=district(seed,x,z);return c.contains(x+0.5,z+0.5)?c:null;}
    /** 野外查询只检查固定九个相邻单元，返回距离中心最近的城市。 */
    public static City nearest(long seed,int x,int z){
        var own=district(seed,x,z);City best=own;double distance=Double.POSITIVE_INFINITY;
        for(int gx=own.gridX()-1;gx<=own.gridX()+1;gx++)for(int gz=own.gridZ()-1;gz<=own.gridZ()+1;gz++){
            var c=city(seed,gx,gz);double d=Math.hypot(x-c.x(),z-c.z());if(d<distance){best=c;distance=d;}
        }return best;
    }
    /** 地块必须完整留在环城路内侧，不能只检查建筑中心而让模板切到城外。 */
    public static boolean buildable(long seed,MortalCityLayout.Rect r){
        var c=at(seed,r.x(),r.z());if(c==null)return false;
        for(int x=r.x();x<=r.maxX();x+=8)for(int z=r.z();z<=r.maxZ();z+=8)
            if(c.inward(x,z)<54)return false;
        for(int x=r.x();x<=r.maxX();x+=8)if(c.inward(x,r.maxZ())<54)return false;
        for(int z=r.z();z<=r.maxZ();z+=8)if(c.inward(r.maxX(),z)<54)return false;
        return c.inward(r.maxX(),r.maxZ())>=54;
    }
    /** 生成区域与城市包围盒完全无交集时，不执行昂贵的街区装箱。 */
    public static boolean intersects(long seed,MortalCityLayout.Rect r){
        var c=district(seed,(r.x()+r.maxX())/2,(r.z()+r.maxZ())/2);
        for(int gx=c.gridX()-1;gx<=c.gridX()+1;gx++)for(int gz=c.gridZ()-1;gz<=c.gridZ()+1;gz++){
            var a=city(seed,gx,gz);if(new MortalCityLayout.Rect(a.x()-800,a.z()-800,a.x()+800,a.z()+800).intersects(r))return true;
        }return false;
    }
    /** 一段城际主干道；所有区块共享相同端点，水面上按桥面生成。 */
    private record Link(City a,City b){
        double distance(double x,double z){
            double dx=b.x()-a.x(),dz=b.z()-a.z();double t=Math.max(0,Math.min(1,((x-a.x())*dx+(z-a.z())*dz)/(dx*dx+dz*dz)));
            return Math.hypot(x-a.x()-t*dx,z-a.z()-t*dz);
        }
    }
    /** 每个区块/公园片区只建立一次邻域交通查询，逐方块采样不再分配城市或路段列表。 */
    public static final class Window {
        private final List<City> cities=new ArrayList<>();
        private final List<Link> links=new ArrayList<>();
        public Window(long seed,int x,int z){
            var c=district(seed,x,z);
            for(int gx=c.gridX()-1;gx<=c.gridX()+1;gx++)for(int gz=c.gridZ()-1;gz<=c.gridZ()+1;gz++){
                var a=city(seed,gx,gz);cities.add(a);
                links.add(new Link(a,city(seed,gx+1,gz)));links.add(new Link(a,city(seed,gx,gz+1)));
            }
        }
        public City at(int x,int z){for(var c:cities)if(Math.abs(x-c.x())<=800&&Math.abs(z-c.z())<=800&&c.contains(x+0.5,z+0.5))return c;return null;}
        /** 环城路和城际路先合并路面，再画标线及步道，避免交会处被中央障碍阻断。 */
        public MortalCityRoadStyle.Surface road(int x,int z){
            double d=Double.POSITIVE_INFINITY;
            for(var c:cities)if(Math.abs(x-c.x())<830&&Math.abs(z-c.z())<830)d=Math.min(d,Math.abs(c.inward(x+0.5,z+0.5)-22));
            for(var l:links){
                // 城内利用既有主干道，城际段仅延伸到环城道路内侧，避免斜穿整座城区。
                if(l.a().inward(x+0.5,z+0.5)>42||l.b().inward(x+0.5,z+0.5)>42)continue;
                d=Math.min(d,l.distance(x+0.5,z+0.5));
            }
            if(d>=22)return null;
            if(d>=17)return MortalCityRoadStyle.Surface.SIDEWALK;
            if(d<0.65||d>=15.5&&d<16.5)return MortalCityRoadStyle.Surface.MARKING;
            return MortalCityRoadStyle.Surface.ROAD;
        }
    }
}
