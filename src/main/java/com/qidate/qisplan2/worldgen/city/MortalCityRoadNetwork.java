package com.qidate.qisplan2.worldgen.city;

/** 稀疏随机的共享路网节点。双线性映射让一个区域内的每条道路保持直线，
 * 穿过节点后可改变方向；横纵向独立变化，大部分节点仍保留原位置。
 */
public final class MortalCityRoadNetwork {
    public static final double SHIFT=768.0/5;
    private MortalCityRoadNetwork() {}
    public record Point(double x,double z) {}
    /** 局部逆映射的保守尺寸界，用于在斜街地块里放下完整矩形建筑。 */
    public record Metric(double xx,double xz,double zx,double zz) {
        public int width(int w,int d){return Math.max(w,(int)Math.ceil(xx*w+xz*d)+2);}
        public int depth(int w,int d){return Math.max(d,(int)Math.ceil(zx*w+zz*d)+2);}
    }
    /** 八分之一节点沿某一轴移动，两个轴独立；入口所在区域四角不动。 */
    private static double node(long seed,int x,int z,int axis) {
        if((x==0||x==1)&&(z==0||z==1))return 0;
        return Math.floorMod(MortalCityTerrain.hash(seed+axis*0x632be59bd9b4e019L,x,z),8)==0?SHIFT:0;
    }
    /** 正向映射：共享节点保证两侧区域在道路交界处使用同一端点。 */
    public static Point world(long seed,double u,double v) {
        int rx=(int)Math.floor(u/768),rz=(int)Math.floor(v/768);
        double a=u/768-rx,b=v/768-rz;
        double dx=interpolate(seed,rx,rz,a,b,1),dz=interpolate(seed,rx,rz,a,b,2);
        return new Point(u+dx,v+dz);
    }
    private static double interpolate(long seed,int x,int z,double a,double b,int axis) {
        return (node(seed,x,z,axis)*(1-a)+node(seed,x+1,z,axis)*a)*(1-b)
                +(node(seed,x,z+1,axis)*(1-a)+node(seed,x+1,z+1,axis)*a)*b;
    }
    /** 位移场收缩系数不超过 0.4，固定点迭代可稳定反查，不依赖区块加载顺序。 */
    public static Point logical(long seed,double x,double z) {
        double u=x,v=z;
        for(int i=0;i<28;i++) {
            Point w=world(seed,u,v);
            double nu=x-(w.x-u),nv=z-(w.z-v);
            if(Math.max(Math.abs(nu-u),Math.abs(nv-v))<1e-9)return new Point(nu,nv);
            u=nu;v=nv;
        }
        return new Point(u,v);
    }
    /** 从局部雅可比的下界计算逆尺寸上界；直街不额外扩大片区。 */
    public static Metric metric(long seed,int rx,int rz) {
        double minA=1,minD=1,b=0,c=0;
        for(int i=0;i<2;i++) {
            minA=Math.min(minA,1+(node(seed,rx+1,rz+i,1)-node(seed,rx,rz+i,1))/768);
            minD=Math.min(minD,1+(node(seed,rx+i,rz+1,2)-node(seed,rx+i,rz,2))/768);
            b=Math.max(b,Math.abs(node(seed,rx+i,rz+1,1)-node(seed,rx+i,rz,1))/768);
            c=Math.max(c,Math.abs(node(seed,rx+1,rz+i,2)-node(seed,rx,rz+i,2))/768);
        }
        double det=minA*minD-b*c;
        return new Metric(minD/det,b/det,c/det,minA/det);
    }
    /** 配置西/东侧偏好对应纵向道路，旋转九十度后对应横向道路。 */
    public static int preferredParity(long seed,int rx,int rz,double slope) {
        var a=world(seed,rx*768+384,rz*768+38);var b=world(seed,rx*768+384,rz*768+730);
        if(Math.abs((b.x-a.x)/(b.z-a.z)-slope)<0.025)return 0;
        a=world(seed,rx*768+38,rz*768+384);b=world(seed,rx*768+730,rz*768+384);
        if(Math.abs(-(b.z-a.z)/(b.x-a.x)-slope)<0.025)return 1;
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
    /** 完整模板放在预留地块中央；仅平移与四向旋转，不剪切建筑本身。 */
    public static MortalCityLayout.Placement place(long seed,MortalCityLayout.Placement candidate,int width,int depth) {
        int turn=candidate.rotation(),w=turn%2==0?width:depth,d=turn%2==0?depth:width;
        var r=candidate.bounds();var center=world(seed,(r.x()+r.maxX())/2.0,(r.z()+r.maxZ())/2.0);
        int x=(int)Math.round(center.x-w/2.0),z=(int)Math.round(center.z-d/2.0);
        var actual=new MortalCityLayout.Rect(x,z,x+w,z+d);
        for(int px:new int[]{x,x+w-1})for(int pz:new int[]{z,z+d-1}) {
            var q=logical(seed,px+0.5,pz+0.5);
            if(q.x<r.x()||q.x>=r.maxX()||q.z<r.z()||q.z>=r.maxZ())throw new IllegalArgumentException("Building outside network parcel");
        }
        return new MortalCityLayout.Placement(candidate.template(),turn,actual,candidate.seed());
    }
}
