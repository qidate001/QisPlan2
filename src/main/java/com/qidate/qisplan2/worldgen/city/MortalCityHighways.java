package com.qidate.qisplan2.worldgen.city;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 城际道路选线：固定走廊内最小代价动态规划，弯曲惩罚后用二次曲线细分平滑。 */
public final class MortalCityHighways {
    public static final int HALF_WIDTH=30;
    private static final int LATERAL=64, RANGE=10, SLOPES=5;
    private record Key(long seed,int x,int z,int endX,int endZ) {}
    private static final Map<Key,Route> CACHE=new LinkedHashMap<>(128,0.75f,true);
    private MortalCityHighways() {}
    public record Point(double x,double z) {}
    public record Sample(double distance,double along,double centerX,double centerZ) {}
    /** 路线不可变；长度参数用于灯具和标线，不按区块重置。 */
    public static final class Route {
        public final List<Point> points;
        private final double[] lengths;
        private final double minX,minZ,maxX,maxZ;
        Route(List<Point> points){
            this.points=List.copyOf(points);lengths=new double[points.size()];
            double x0=Double.POSITIVE_INFINITY,z0=x0,x1=-x0,z1=-x0;
            for(int i=0;i<points.size();i++){
                var p=points.get(i);x0=Math.min(x0,p.x());z0=Math.min(z0,p.z());x1=Math.max(x1,p.x());z1=Math.max(z1,p.z());
                if(i>0)lengths[i]=lengths[i-1]+Math.hypot(p.x()-points.get(i-1).x(),p.z()-points.get(i-1).z());
            }minX=x0;minZ=z0;maxX=x1;maxZ=z1;
        }
        /** 包围盒先排除远方路段，再求近点；不访问或加载世界区块。 */
        public Sample sample(double x,double z){
            if(x<minX-32||x>maxX+32||z<minZ-32||z>maxZ+32)return null;
            double best=32*32,along=0,cx=0,cz=0;
            for(int i=1;i<points.size();i++){
                var a=points.get(i-1);var b=points.get(i);
                if(x<Math.min(a.x(),b.x())-32||x>Math.max(a.x(),b.x())+32||z<Math.min(a.z(),b.z())-32||z>Math.max(a.z(),b.z())+32)continue;
                double dx=b.x()-a.x(),dz=b.z()-a.z(),sq=dx*dx+dz*dz;
                double t=Math.max(0,Math.min(1,((x-a.x())*dx+(z-a.z())*dz)/sq));
                double ex=x-a.x()-t*dx,ez=z-a.z()-t*dz,d=ex*ex+ez*ez;
                if(d<best){best=d;along=lengths[i-1]+t*Math.sqrt(sq);cx=a.x()+t*dx;cz=a.z()+t*dz;}
            }return best<32*32?new Sample(Math.sqrt(best),along,cx,cz):null;
        }
    }
    /** 统一从西向东或从北向南规划，同一条路只缓存一次，斜向连接也包含完整终点。 */
    public static synchronized Route route(long seed,MortalCityAtlas.City a,MortalCityAtlas.City b){
        if(a.gridX()>b.gridX() || a.gridX()==b.gridX() && a.gridZ()>b.gridZ())return route(seed,b,a);
        var key=new Key(seed,a.gridX(),a.gridZ(),b.gridX(),b.gridZ());
        var found=CACHE.get(key);if(found!=null)return found;
        found=plan(seed,a,b);CACHE.put(key,found);if(CACHE.size()>128)CACHE.remove(CACHE.keySet().iterator().next());return found;
    }
    /** 面向海湾的出城口移到步道端部以外。斜向和正向出口错开，避免共用一个桥头。 */
    static Point exit(MortalCityAtlas.City city,MortalCityAtlas.City target){
        double dx=target.x()-city.x(),dz=target.z()-city.z();
        double u=city.along(target.x(),target.z()),v=city.across(target.x(),target.z());
        if(city.shape()==MortalCityAtlas.Shape.COAST && v>0.5*Math.abs(u)){
            double inset=Math.abs(u)<0.2*v?185:75;
            double along=Math.copySign(city.radius()*0.92-inset,u);
            // 圆角半径 260，在内缩 22 格的环路中心线上解析求交。
            double across=city.bend(along)+city.radius()*0.51-260+Math.sqrt(238*238-(260-inset)*(260-inset));
            double ax=city.along(city.x()+1,city.z()),az=city.along(city.x(),city.z()+1);
            return new Point(city.x()+ax*along-az*across,city.z()+az*along+ax*across);
        }
        double radius=city.edge(Math.atan2(dz,dx))-22;
        double scale=radius/Math.hypot(dx,dz);
        return new Point(city.x()+dx*scale,city.z()+dz*scale);
    }

    /** 端点固定在双方环城道路上，按实际接头方向计算绕行代价。 */
    public static Route plan(long seed,MortalCityAtlas.City a,MortalCityAtlas.City b){
        Point p=exit(a,b),q=exit(b,a);
        double dx=q.x()-p.x(),dz=q.z()-p.z(),distance=Math.hypot(dx,dz),ux=dx/distance,uz=dz/distance;
        return solve(p,q,(x,z)->{
            // 检查车道全宽，不能只让中心线绕开湖泊而把一半道路铺在水里。
            double cost=0;
            for(int side=-1;side<=1;side++){
                var c=MortalCityTerrain.sample(seed,(int)Math.round(x-uz*side*60),(int)Math.round(z+ux*side*60));
                double height=c.halfHeight()/2.0;
                cost+=height<60?28+(60-height)*0.5:height>76?7+(height-76)*0.10:Math.abs(height-64)*0.22;
                var city=MortalCityAtlas.at(seed,(int)x,(int)z);
                if(city!=null&&city.inward(x,z)>45)cost+=1000;
            }return cost/3;
        });
    }
    @FunctionalInterface public interface Cost {double at(double x,double z);}
    /** 有向走廊允许最多 640 格侧向绕行；代价包括路长、地形和转向变化，不追求几何最短线。 */
    public static Route solve(Point p,Point q,Cost terrain){
        double dx=q.x()-p.x(),dz=q.z()-p.z(),distance=Math.hypot(dx,dz),ux=dx/distance,uz=dz/distance;
        int steps=Math.max(4,(int)Math.ceil(distance/96)),width=RANGE*2+1;
        double step=distance/steps;double[][][] best=new double[steps+1][width][SLOPES];int[][][] previous=new int[steps+1][width][SLOPES];
        for(var slice:best)for(var row:slice)Arrays.fill(row,Double.POSITIVE_INFINITY);
        best[0][RANGE][2]=0;
        for(int i=1;i<=steps;i++)for(int j=0;j<width;j++){
            if((i<=2||i>=steps-2)&&j!=RANGE)continue;
            double lateral=(j-RANGE)*LATERAL,x=p.x()+ux*i*step-uz*lateral,z=p.z()+uz*i*step+ux*lateral;
            for(int slope=-2;slope<=2;slope++){
                int last=j-slope;if(last<0||last>=width)continue;
                double travel=Math.hypot(step,slope*LATERAL)/step;
                double routeCost=0;
                // 边中点也采样，避免跳过较窄湖泊和山脊。
                for(int sample=1;sample<=3;sample++){
                    double t=sample/3.0,along=(i-1+t)*step,side=(last-RANGE+slope*t)*LATERAL;
                    routeCost+=terrain.at(p.x()+ux*along-uz*side,p.z()+uz*along+ux*side)/3;
                }
                for(int old=-2;old<=2;old++){
                    double score=best[i-1][last][old+2]+travel*(1+routeCost)+1.8*(slope-old)*(slope-old)+0.03*Math.abs(j-RANGE);
                    if(score<best[i][j][slope+2]){best[i][j][slope+2]=score;previous[i][j][slope+2]=old;}
                }
            }
        }
        int j=RANGE,slope=0;double score=Double.POSITIVE_INFINITY;
        for(int k=-2;k<=2;k++)if(best[steps][j][k+2]<score){score=best[steps][j][k+2];slope=k;}
        List<Point> points=new ArrayList<>();
        for(int i=steps;i>=0;i--){double lateral=(j-RANGE)*LATERAL;points.addFirst(new Point(p.x()+ux*i*step-uz*lateral,p.z()+uz*i*step+ux*lateral));if(i>0){int old=previous[i][j][slope+2];j-=slope;slope=old;}}
        points.set(0,p);points.set(points.size()-1,q);
        // Chaikin 细分保留端点，消除折线拐角；三轮后路线由短线段逼近平滑曲线。
        for(int round=0;round<3;round++){
            List<Point> smooth=new ArrayList<>();smooth.add(points.getFirst());
            for(int i=1;i<points.size();i++){var a=points.get(i-1);var b=points.get(i);smooth.add(mix(a,b,0.25));smooth.add(mix(a,b,0.75));}
            smooth.add(points.getLast());points=smooth;
        }return new Route(points);
    }
    private static Point mix(Point a,Point b,double t){return new Point(a.x()+(b.x()-a.x())*t,a.z()+(b.z()-a.z())*t);}
}
