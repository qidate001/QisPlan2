package com.qidate.qisplan2.worldgen.city;

import java.util.List;

/** 连续干道走廊的共享节点映射；内部支路保持世界坐标正交，不随干道整体剪切。
 * 相邻区域共用端点，横向与纵向走廊由世界种子确定。
 */
public final class MortalCityRoadNetwork {
    public static final double SHIFT = 768.0 / 5;
    private MortalCityRoadNetwork() {}
    public record Point(double x, double z) {}
    /** 局部逆映射的保守尺寸界，用于在斜街地块里放下完整矩形建筑。 */
    public record Metric(double xx, double xz, double zx, double zz) {
        public int width(int w, int d){return Math.max(w, (int)Math.ceil(xx * w + xz * d) + 2); }
        public int depth(int w, int d){return Math.max(d, (int)Math.ceil(zx * w + zz * d) + 2); }
    }
    /** 以六个区域为一个道路走廊单元，连续移动相邻干道节点，避免独立节点造成蛇形折返。 */
    private static double node(long seed,int x,int z,int axis) {
        // 市中心交点保持在规划原位，斜向偏移在外围逐渐展开，四侧都能容纳公共设施。
        if(Math.floorMod(x,4)==0 && Math.floorMod(z,4)==0)return 0;
        int mx=Math.floorDiv(x,6),mz=Math.floorDiv(z,6),lx=Math.floorMod(x,6),lz=Math.floorMod(z,6);
        long choice=MortalCityTerrain.hash(seed^0x4c414e45L,mx,mz);
        if((mx!=0||mz!=0)&&Math.floorMod(choice,3)==0)return 0;
        int direction=(int)Math.floorMod(choice>>>4,2)+1;
        if(axis!=direction)return 0;
        int along=axis==1?lz:lx,across=axis==1?lx:lz;
        return (along==2||along==3)&&(across==2||across==3)?SHIFT:0;
    }
    /** 正向映射：共享节点保证两侧区域在道路交界处使用同一端点。 */
    public static Point world(long seed,double u,double v) {
        int rx=(int)Math.floor(u/768),rz=(int)Math.floor(v/768);
        double a=u/768-rx,b=v/768-rz;
        double dx=interpolate(seed,rx,rz,a,b,1),dz=interpolate(seed,rx,rz,a,b,2);
        return new Point(u+dx,v+dz);
    }
    private static double interpolate(long seed,int x,int z,double a,double b,int axis) {
        return (node(seed, x, z, axis) * (1 - a) + node(seed, x + 1, z, axis) * a) * (1 - b)
                + (node(seed, x, z + 1, axis) * (1 - a) + node(seed, x + 1,z + 1, axis) * a) * b;
    }
    /** 位移场收缩系数不超过 0.4，固定点迭代可稳定反查，不依赖区块加载顺序。 */
    public static Point logical(long seed,double x,double z) {
        double u = x, v = z;
        for (int i = 0; i < 28; i++) {
            Point w = world(seed, u, v);
            double nu = x - (w.x - u), nv = z - (w.z - v);
            if (Math.max(Math.abs(nu - u), Math.abs(nv-v)) < 1e-9) return new Point(nu,nv);
            u = nu; v = nv;
        }
        return new Point(u, v);
    }
    /** 从局部雅可比的下界计算逆尺寸上界；直街不额外扩大片区。 */
    public static Metric metric(long seed,int rx,int rz) {
        double minA = 1, minD = 1, b = 0, c = 0;
        for (int i = 0; i < 2; i++) {
            minA = Math.min(minA, 1 + (node(seed,rx + 1,rz + i,1) - node(seed,rx,rz+i,1))/768);
            minD = Math.min(minD, 1 + (node(seed,rx + i,rz + 1,2) - node(seed,rx+i,rz,2))/768);
            b = Math.max(b, Math.abs(node(seed,rx + i,rz + 1,1) - node(seed,rx+i,rz,1))/768);
            c = Math.max(c, Math.abs(node(seed,rx + 1,rz + i,2) - node(seed,rx,rz+i,2))/768);
        }
        double det=minA*minD-b*c;
        return new Metric(minD/det,b/det,c/det,minA/det);
    }
    /** 合并斜向干道与世界坐标中的正交支路，车道优先打通交界的人行道。 */
    public static MortalCityRoadStyle.Surface surface(long seed,List<MortalCityLayout.Road> backbone,List<MortalCityLayout.Road> local,int x,int z) {
        var q=logical(seed,x+0.5,z+0.5);
        var a=MortalCityRoadStyle.sample(backbone,(int)Math.floor(q.x()),(int)Math.floor(q.z()));
        var b=MortalCityRoadStyle.sampleLocal(local,x,z);
        if(a==MortalCityRoadStyle.Surface.PAVING)return b;
        var access=collectorAccess(seed,backbone,local,x,z,q,a);
        if(access!=null)return access;
        if((a==MortalCityRoadStyle.Surface.SIDEWALK || a==MortalCityRoadStyle.Surface.HEDGE || a==MortalCityRoadStyle.Surface.HEDGE_EDGE || a==MortalCityRoadStyle.Surface.CENTER) && (b==MortalCityRoadStyle.Surface.ROAD||b==MortalCityRoadStyle.Surface.MARKING))return MortalCityRoadStyle.Surface.ROAD;
        return a;
    }

    /** 支路接入集散路时穿过近侧绿篱，并在路口旁留出贯通两侧的人行横道。 */
    private static MortalCityRoadStyle.Surface collectorAccess(long seed,List<MortalCityLayout.Road> backbone,
            List<MortalCityLayout.Road> local,int x,int z,Point q,MortalCityRoadStyle.Surface surface) {
        for(var collector:backbone) {
            if(MortalCityRoadStyle.driveHalf(collector)<=5 || !collector.bounds().contains((int)Math.floor(q.x()),(int)Math.floor(q.z())))continue;
            for(var branch:local) {
                if(branch.vertical()==collector.vertical())continue;
                int across=branch.vertical()?x:z,along=branch.vertical()?z:x;
                double lateral=Math.abs(across-branch.center()+0.5);
                if(lateral>=16)continue;
                int start=branch.vertical()?branch.bounds().z():branch.bounds().x();
                int end=branch.vertical()?branch.bounds().maxZ():branch.bounds().maxX();
                for(int side:new int[]{-1,1}) {
                    int endpoint=side<0?start:end;
                    double reach=side*(along-endpoint+0.5);
                    if(reach< -1 || reach>70)continue;
                    // 使用端点外两格判定实际接到哪条道路，避免切开远处无关的隔离带。
                    var contact=logical(seed,branch.vertical()?branch.center()+0.5:endpoint+side*2+0.5,
                            branch.vertical()?endpoint+side*2+0.5:branch.center()+0.5);
                    if(!collector.bounds().contains((int)Math.floor(contact.x()),(int)Math.floor(contact.z())))continue;
                    if(lateral>=11&&lateral<16 && surface!=MortalCityRoadStyle.Surface.SIDEWALK) {
                        // 行人通道横穿绿篱和中央栅栏，斑马线方向随支路轴向决定。
                        return Math.floorMod(along,4)<2?MortalCityRoadStyle.Surface.MARKING:MortalCityRoadStyle.Surface.ROAD;
                    }
                    if(lateral<5&&reach<=22 && surface!=MortalCityRoadStyle.Surface.CENTER) {
                        return MortalCityRoadStyle.Surface.ROAD;
                    }
                }
            }
        }
        return null;
    }

    /** 配置西/东侧偏好对应纵向道路，旋转九十度后对应横向道路。 */
    public static int preferredParity(long seed,int rx,int rz,double slope) {
        var a = world(seed, rx * 768 + 384, rz * 768 + 38);
        var b = world(seed, rx * 768 + 384, rz * 768 + 730);
        if (Math.abs((b.x - a.x) / (b.z - a.z) - slope) < 0.025) return 0;
        a = world(seed, rx * 768 + 38, rz * 768 + 384);
        b = world(seed, rx * 768 + 730,rz * 768 + 384);
        if (Math.abs(-(b.z - a.z) / (b.x - a.x) - slope) < 0.025) return 1;
        return -1;
    }
    /** 映射后地块的世界包围盒仅用于查询；实际占地由逆映射判定。 */
    public static MortalCityLayout.Rect bounds(long seed,MortalCityLayout.Rect r) {
        double minX=Double.POSITIVE_INFINITY,minZ=minX,maxX=Double.NEGATIVE_INFINITY,maxZ=maxX;
        for(int x:new int[]{r.x(),r.maxX()})for(int z:new int[]{r.z(),r.maxZ()}) {
            var p=world(seed,x,z);minX=Math.min(minX,p.x);maxX=Math.max(maxX,p.x);minZ=Math.min(minZ,p.z);maxZ=Math.max(maxZ,p.z);
        }
        return new MortalCityLayout.Rect((int)Math.floor(minX),(int)Math.floor(minZ),(int)Math.ceil(maxX),(int)Math.ceil(maxZ));
    }
}
