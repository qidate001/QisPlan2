package com.qidate.qisplan2.worldgen.city;

import java.util.ArrayList;
import java.util.List;

/** 有限城市的空间身份与城际交通。算法版本固定为 1，所有查询只依赖种子及坐标。 */
public final class MortalCityAtlas {
    public static final int SPACING=3072;
    public static final int MAX_RADIUS=1040;
    private MortalCityAtlas() {}

    /** 城市 ID 独立于显示名称，重名、切换语言均不会改变城市归属。 */
    public record City(int gridX,int gridZ,int x,int z,int radius,long nameSeed) {
        public String id(){return "city_v1_"+gridX+"_"+gridZ;}
        /** 两种低频边界变化打破正圆轮廓，最大半径始终不超过 1040 格。 */
        public double edge(double angle){return radius*(0.94+0.035*Math.sin(angle*3+(nameSeed&31))+0.025*Math.sin(angle*5));}
        /** 正数位于城内；城界含环城公路，建筑另留完整道路退距。 */
        public double inward(double px,double pz){double dx=px-x,dz=pz-z;return edge(Math.atan2(dz,dx))-Math.hypot(dx,dz);}
        public boolean contains(double px,double pz){return inward(px,pz)>=0;}
    }
    /** 出生城市固定中心，其余城市小幅错位；相邻城市之间始终留有自然间隔。 */
    public static City city(long seed,int gx,int gz){
        long h=MortalCityTerrain.hash(seed^0x434954595631L,gx,gz);
        int dx=gx==0&&gz==0?0:(int)Math.floorMod(h,257)-128;
        int dz=gx==0&&gz==0?0:(int)Math.floorMod(h>>>12,257)-128;
        return new City(gx,gz,gx*SPACING+dx,gz*SPACING+dz,884+(int)Math.floorMod(h>>>24,157),h);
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
            var a=city(seed,gx,gz);if(new MortalCityLayout.Rect(a.x()-MAX_RADIUS,a.z()-MAX_RADIUS,a.x()+MAX_RADIUS,a.z()+MAX_RADIUS).intersects(r))return true;
        }return false;
    }
    /** 每个区块/公园片区只建立一次邻域交通查询，逐方块采样不再分配城市或路段列表。 */
    public static final class Window {
        private final List<City> cities=new ArrayList<>();
        private final List<MortalCityHighways.Route> links=new ArrayList<>();
        public Window(long seed,int x,int z){
            var c=district(seed,x,z);
            for(int gx=c.gridX()-1;gx<=c.gridX()+1;gx++)for(int gz=c.gridZ()-1;gz<=c.gridZ()+1;gz++){
                var a=city(seed,gx,gz);cities.add(a);
                for(boolean vertical:new boolean[]{false,true}){
                    var end=city(seed,gx+(vertical?0:1),gz+(vertical?1:0));
                    // 窗口用于一个区块或 128 格公园片区，预留片区尺寸和选线最大绕行距离。
                    if(x>=Math.min(a.x(),end.x())-850&&x<=Math.max(a.x(),end.x())+850
                            &&z>=Math.min(a.z(),end.z())-850&&z<=Math.max(a.z(),end.z())+850)
                        links.add(MortalCityHighways.route(seed,gx,gz,vertical));
                }
            }
        }
        public City at(int x,int z){for(var c:cities)if(Math.abs(x-c.x())<=MAX_RADIUS&&Math.abs(z-c.z())<=MAX_RADIUS&&c.contains(x+0.5,z+0.5))return c;return null;}
        /** 高速采样与铺路、隧道、植被避让共用，城市内部只允许环城接头范围。 */
        public MortalCityHighways.Sample highway(int x,int z){
            var city=at(x,z);if(city!=null&&city.inward(x+0.5,z+0.5)>48)return null;
            MortalCityHighways.Sample best=null;
            for(var route:links){var s=route.sample(x+0.5,z+0.5);if(s!=null&&(best==null||s.distance()<best.distance()))best=s;}
            return best;
        }
        /** 环城路和城际路先合并路面，再画标线及步道，避免交会处被中央障碍阻断。 */
        public MortalCityRoadStyle.Surface road(int x,int z){
            double d=Double.POSITIVE_INFINITY;
            for(var c:cities)if(Math.abs(x-c.x())<MAX_RADIUS+30&&Math.abs(z-c.z())<MAX_RADIUS+30)d=Math.min(d,Math.abs(c.inward(x+0.5,z+0.5)-22));
            var highway=highway(x,z);
            if(highway!=null&&highway.distance()<MortalCityHighways.HALF_WIDTH){
                double cross=highway.distance();
                if(d<17)return MortalCityRoadStyle.Surface.ROAD;
                return cross<1||cross>=23&&cross<24||(Math.abs(cross-8)<0.5||Math.abs(cross-15)<0.5)&&((int)highway.along()%16<8)
                        ?MortalCityRoadStyle.Surface.MARKING:MortalCityRoadStyle.Surface.ROAD;
            }
            if(d>=22)return null;
            if(d>=17)return MortalCityRoadStyle.Surface.SIDEWALK;
            if(d<0.65||d>=15.5&&d<16.5)return MortalCityRoadStyle.Surface.MARKING;
            return MortalCityRoadStyle.Surface.ROAD;
        }
    }
}
