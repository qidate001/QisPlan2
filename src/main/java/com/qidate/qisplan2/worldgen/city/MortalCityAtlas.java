package com.qidate.qisplan2.worldgen.city;

import java.util.ArrayList;
import java.util.List;

/** 有限城市的空间身份与城际交通。所有查询只依赖种子及坐标。 */
public final class MortalCityAtlas {
    public static final int SPACING=3072;
    public static final int MAX_RADIUS=1040;
    private MortalCityAtlas() {}
    public enum Shape { SQUARE, COAST, BENT, ROUND }

    /** 每城向曼哈顿距离严格更小的邻城接一条路，保证最终连到原点。
     * 其余近邻按种子补充支线。每个网格只允许一种对角方向，避免在野外产生十字交叉。 */
    private static boolean parent(City a,City b) {
        int x=a.gridX(),z=a.gridZ();
        if(x==0 && z==0)return false;
        int choice=x==0?1:z==0?0:Math.floorMod(a.nameSeed()>>>44,3);
        return b.gridX()==x-(choice==1?0:Integer.signum(x))
                && b.gridZ()==z-(choice==0?0:Integer.signum(z));
    }

    /** 无向路段的两端、命令和生成窗口使用相同的连通判定。 */
    public static boolean linked(long seed,City a,City b) {
        int dx=b.gridX()-a.gridX(),dz=b.gridZ()-a.gridZ();
        if(Math.max(Math.abs(dx),Math.abs(dz))!=1)return false;
        if(parent(a,b)||parent(b,a))return true;
        if(dx!=0 && dz!=0)return false;
        long salt=dx==0?0x1984L:0x4572L;
        return Math.floorMod(MortalCityTerrain.hash(seed^salt,Math.min(a.gridX(),b.gridX()),
                Math.min(a.gridZ(),b.gridZ())),100)<30;
    }

    public static List<City> neighbors(long seed,City a) {
        List<City> result=new ArrayList<>();
        for(int dx=-1;dx<=1;dx++)for(int dz=-1;dz<=1;dz++){
            var b=city(seed,a.gridX()+dx,a.gridZ()+dz);
            if(linked(seed,a,b))result.add(b);
        }
        return List.copyOf(result);
    }
    private static final int[][] FORWARD={{1,0},{0,1},{1,1},{1,-1}};

    /** 城市 ID 独立于显示名称，重名、切换语言均不会改变城市归属。 */
    public record City(int gridX,int gridZ,int x,int z,int radius,long nameSeed) {
        public String id(){return "city_v1_"+gridX+"_"+gridZ;}
        /** 以城市自身坐标定义轮廓，旋转只影响地貌，中心、名称和规划区编号保持稳定。 */
        public Shape shape() {
            return switch ((int)(nameSeed >>> 36) & 7) {
                case 0, 1 -> Shape.SQUARE;
                case 2, 3, 4 -> Shape.COAST;
                case 5, 6 -> Shape.BENT;
                default -> Shape.ROUND;
            };
        }

        /** 海岸采用局部横轴，正纵轴指向海面，四种朝向共享同一套计算。 */
        public double along(double px,double pz) {
            return switch ((int)(nameSeed >>> 40) & 3) {
                case 0 -> px-x; case 1 -> pz-z; case 2 -> x-px; default -> z-pz;
            };
        }

        public double across(double px,double pz) {
            return switch ((int)(nameSeed >>> 40) & 3) {
                case 0 -> pz-z; case 1 -> x-px; case 2 -> z-pz; default -> px-x;
            };
        }

        /** 湾岸的缓弯同时驱动临海街区、滨海环路和外侧沙滩。 */
        double bend(double u) {
            return (26+28*Math.min(1,Math.abs(u)/700))*Math.sin(u/310.0+(nameSeed & 31))+15*Math.sin(u/129.0);
        }

        /** 正数为城内。直接计算到轮廓的距离，长边和转角处的环路不会随极角变窄。 */
        public double inward(double px,double pz) {
            double u=along(px,pz),v=across(px,pz);
            return switch(shape()) {
                case COAST -> rounded(u,v-bend(u),radius*0.92,radius*0.51,260);
                case SQUARE -> rounded(u,v,radius*0.77,radius*0.73,198);
                case BENT -> Math.max(rounded(u+radius*0.22,v,radius*0.48,radius*0.81,245),
                        rounded(u,v-radius*0.24,radius*0.85,radius*0.40,240));
                case ROUND -> radius*(0.94+0.035*Math.sin(Math.atan2(pz-z,px-x)*3+(nameSeed&31))
                        +0.025*Math.sin(Math.atan2(pz-z,px-x)*5))-Math.hypot(u,v);
            };
        }

        /** 圆角矩形的有符号距离，可拼合不同宽度的城区。 */
        private static double rounded(double u,double v,double halfWidth,double halfDepth,double corner) {
            double a=Math.abs(u)-halfWidth+corner,b=Math.abs(v)-halfDepth+corner;
            return corner-Math.min(0,Math.max(a,b))-Math.hypot(Math.max(0,a),Math.max(0,b));
        }

        /** 仅在选线时反求射线交点，逐方块铺路直接使用 inward。 */
        public double edge(double angle) {
            double ux=Math.cos(angle),uz=Math.sin(angle),lo=0,hi=MAX_RADIUS;
            for(int i=0;i<18;i++){
                double mid=(lo+hi)*0.5;
                if(inward(x+ux*mid,z+uz*mid)>0)lo=mid;else hi=mid;
            }
            return lo;
        }
        public boolean contains(double px,double pz){return inward(px,pz)>=0;}
    }
    /** 出生城市固定中心，其余城市小幅错位；相邻城市之间始终留有自然间隔。 */
    public static City city(long seed,int gx,int gz){
        long h=MortalCityTerrain.hash(seed^0x434954595631L,gx,gz);
        int dx=gx==0&&gz==0?0:(int)Math.floorMod(h,257)-128;
        int dz=gx==0&&gz==0?0:(int)Math.floorMod(h>>>12,257)-128;
        // 狭长城区沿海岸方向保留中心偏移，横向收窄偏移，留足两侧街区。
        int shape=(int)(h>>>36)&7;
        if(shape>=2 && shape<=4){
            if(((h>>>40)&1)==0)dz/=4;else dx/=4;
        }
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
                var a=city(seed,gx,gz);
                cities.add(a);
                for(var delta:FORWARD){
                    var end=city(seed,gx+delta[0],gz+delta[1]);
                    if(!linked(seed,a,end))continue;
                    // 滨海出入口最多向侧方偏移 772 格，沿路线保留两座城中心的查询范围。
                    boolean coastal=a.shape()==Shape.COAST || end.shape()==Shape.COAST;
                    int padX=coastal && delta[0]==0?1650:850;
                    int padZ=coastal && delta[1]==0?1650:850;
                    if(x>=Math.min(a.x(),end.x())-padX&&x<=Math.max(a.x(),end.x())+padX
                            &&z>=Math.min(a.z(),end.z())-padZ&&z<=Math.max(a.z(),end.z())+padZ)
                        links.add(MortalCityHighways.route(seed,a,end));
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
