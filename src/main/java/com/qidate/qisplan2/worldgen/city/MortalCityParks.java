package com.qidate.qisplan2.worldgen.city;

import java.util.ArrayList;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.List;
import java.util.function.BiPredicate;

/** 纯坐标公园规划：可用空间掩码、连通绿地、步道、草坡与活动区，不读取邻区块。 */
public final class MortalCityParks {
    public static final int SIZE=128, CELL=4, GRID=SIZE/CELL;
    public enum Surface { NONE, GRASS, PATH, FLOWERS, COURT }
    public record Spec(int width,int depth,String role) {}
    public record Tree(int x,int z,int height,boolean slender) {}
    public record Bench(int x,int z,boolean alongX) {}
    private record Region(MortalCityLayout.Rect bounds,int cells,MortalCityLayout.Rect court) {}
    public record Sample(Surface surface,int height) {}
    /** 私有数组不暴露给调用方；一份不可变规划可供同一片区的所有区块重用。 */
    public static final class Plan {
        private final int x,z;private final long seed;private final int[] regions,depth;
        private final List<Region> shapes;
        public final List<Tree> trees;public final List<Bench> benches;public final List<MortalCityLayout.Placement> facilities;
        private Plan(int x,int z,long seed,int[] regions,int[] depth,List<Region> shapes,List<Tree> trees,List<Bench> benches,List<MortalCityLayout.Placement> facilities) {
            this.x=x;this.z=z;this.seed=seed;this.regions=regions;this.depth=depth;this.shapes=List.copyOf(shapes);
            this.trees=List.copyOf(trees);this.benches=List.copyOf(benches);this.facilities=List.copyOf(facilities);
        }
        /** 精细采样步道与花带；坡地在边缘、步道及活动区附近回落至同一地面。 */
        public Sample sample(int wx,int wz) {
            int gx=Math.floorDiv(wx-x,CELL),gz=Math.floorDiv(wz-z,CELL);
            if(gx<0||gz<0||gx>=GRID||gz>=GRID)return new Sample(Surface.NONE,0);
            int index=gz*GRID+gx,id=regions[index];if(id<0)return new Sample(Surface.NONE,0);
            Region r=shapes.get(id);var b=r.bounds();
            if(r.court()!=null && r.court().contains(wx,wz))return new Sample(Surface.COURT,0);
            double edge=depth[index]*CELL+Math.min(Math.min(Math.floorMod(wx-x,CELL),3-Math.floorMod(wx-x,CELL)),Math.min(Math.floorMod(wz-z,CELL),3-Math.floorMod(wz-z,CELL)));
            boolean vertical=b.depth()>b.width();double along=vertical?wz:wx,cross=vertical?wx:wz;
            double center=vertical?(b.x()+b.maxX())/2.0:(b.z()+b.maxZ())/2.0;
            double bend=Math.sin((along+(seed&255))/19.0)*Math.min(5,Math.min(b.width(),b.depth())/8.0);
            double spine=Math.abs(cross-center-bend);
            // 只有成片的公园才铺环道和主径，狭长退界保留树丛和花带。
            boolean garden=r.cells()>=180 && Math.min(b.width(),b.depth())>=36;
            boolean ring=garden && depth[index]==1;
            // 活动区中心到主径的横向连接不爬坡，也不会被花坛截断。
            boolean link=r.court()!=null && (vertical?Math.abs(wz-(r.court().z()+r.court().maxZ())/2)<2:Math.abs(wx-(r.court().x()+r.court().maxX())/2)<2);
            if(ring || garden && spine<1.7 || link)return new Sample(Surface.PATH,0);
            double relief=Math.min(Math.max(0,edge-9),Math.max(0,spine-3));
            if(r.court()!=null) {
                var c=r.court();double dx=Math.max(Math.max(c.x()-wx,wx-c.maxX()),0),dz=Math.max(Math.max(c.z()-wz,wz-c.maxZ()),0);
                relief=Math.min(relief,Math.hypot(dx,dz)/2);
            }
            int height=r.cells()>100?(int)Math.min(4,Math.max(0,relief/5)*(0.7+0.3*Math.sin(wx/27.0+wz/31.0))):0;
            double flowers=Math.sin(wx/9.0+wz/15.0+(seed&31))+Math.cos(wz/12.0-wx/17.0);
            return new Sample(flowers>1.25&&depth[index]>=2?Surface.FLOWERS:Surface.GRASS,height);
        }
    }
    private MortalCityParks() {}

    /** 每片与四邻比较稳定优先级。只有局部最高的片区能建球场，相邻片区不能连排。 */
    static boolean sportsTile(long seed,int tileX,int tileZ){
        long rank=MortalCityTerrain.hash(seed,tileX,tileZ);
        return rank>MortalCityTerrain.hash(seed,tileX-1,tileZ) && rank>MortalCityTerrain.hash(seed,tileX+1,tileZ)
                && rank>MortalCityTerrain.hash(seed,tileX,tileZ-1) && rank>MortalCityTerrain.hash(seed,tileX,tileZ+1);
    }

    /** 将可建设空地细分为四格单元；每个单元逐格验证，斜道路不会被方形公园覆盖。 */
    public static Plan plan(long seed,int tileX,int tileZ,BiPredicate<Integer,Integer> available,List<Spec> specs) {
        int x=tileX*SIZE,z=tileZ*SIZE;int[] ids=new int[GRID*GRID],depth=new int[GRID*GRID];Arrays.fill(ids,-1);
        boolean[] free=new boolean[ids.length];
        for(int gz=0;gz<GRID;gz++)for(int gx=0;gx<GRID;gx++) {
            boolean valid=true;
            for(int dx=0;dx<CELL&&valid;dx++)for(int dz=0;dz<CELL&&valid;dz++)valid=available.test(x+gx*CELL+dx,z+gz*CELL+dz);
            free[gz*GRID+gx]=valid;
        }
        List<Region> shapes=new ArrayList<>();List<MortalCityLayout.Placement> facilities=new ArrayList<>();
        boolean[] visited=new boolean[free.length];
        boolean allowCourt=!specs.isEmpty() && sportsTile(seed,tileX,tileZ);
        for(int start=0;start<free.length;start++)if(free[start]&&!visited[start]) {
            List<Integer> component=new ArrayList<>();ArrayDeque<Integer> queue=new ArrayDeque<>();queue.add(start);visited[start]=true;
            int minX=GRID,minZ=GRID,maxX=0,maxZ=0;
            while(!queue.isEmpty()) {
                int i=queue.removeFirst(),gx=i%GRID,gz=i/GRID;component.add(i);minX=Math.min(minX,gx);maxX=Math.max(maxX,gx);minZ=Math.min(minZ,gz);maxZ=Math.max(maxZ,gz);
                for(int n:neighbors(i))if(n>=0&&free[n]&&!visited[n]){visited[n]=true;queue.add(n);}
            }
            if(component.size()<12 || maxX-minX<2 || maxZ-minZ<2)continue;
            int id=shapes.size();for(int i:component)ids[i]=id;
            var bounds=new MortalCityLayout.Rect(x+minX*CELL,z+minZ*CELL,x+(maxX+1)*CELL,z+(maxZ+1)*CELL);
            MortalCityLayout.Rect court=null;
            // 每片最多一处活动区。按种子从不同角落搜索，避免全部贴在西北角。
            long corner=MortalCityTerrain.hash(seed+83,tileX,tileZ);
            if(allowCourt && component.size()>=240)outer:for(int j=0;j<=maxZ-minZ-10;j++)for(int i=0;i<=maxX-minX-11;i++) {
                int gx=(corner&1)==0?minX+2+i:maxX-9-i;
                int gz=(corner&2)==0?minZ+2+j:maxZ-8-j;
                boolean fit=true;for(int a=gx-1;a<gx+9&&fit;a++)for(int b=gz-1;b<gz+8&&fit;b++)fit=ids[b*GRID+a]==id;
                if(fit){court=new MortalCityLayout.Rect(x+gx*CELL,z+gz*CELL,x+(gx+8)*CELL,z+(gz+7)*CELL);break outer;}
            }
            shapes.add(new Region(bounds,component.size(),court));
            if(court!=null){allowCourt=false;facilities(seed,court,specs,facilities);}
        }
        Arrays.fill(depth,GRID);ArrayDeque<Integer> q=new ArrayDeque<>();
        for(int i=0;i<ids.length;i++)if(ids[i]>=0)for(int n:neighbors(i))if(n<0||ids[n]!=ids[i]){depth[i]=0;q.add(i);break;}
        while(!q.isEmpty()){int i=q.removeFirst();for(int n:neighbors(i))if(n>=0&&ids[n]==ids[i]&&depth[n]>depth[i]+1){depth[n]=depth[i]+1;q.add(n);}}
        Plan bare=new Plan(x,z,seed,ids,depth,shapes,List.of(),List.of(),facilities);
        List<Tree> trees=new ArrayList<>();List<Bench> benches=new ArrayList<>();
        for(int wx=x+6;wx<x+SIZE-5;wx+=9)for(int wz=z+6;wz<z+SIZE-5;wz+=9) {
            long hash=MortalCityTerrain.hash(seed,wx,wz);int tx=wx+(int)Math.floorMod(hash,3)-1,tz=wz+(int)Math.floorMod(hash>>>5,3)-1;
            if(Math.floorMod(hash>>>9,4)==0)continue;
            if(garden(bare,tx,tz,3))trees.add(new Tree(tx,tz,5+(int)Math.floorMod(hash>>>12,4),(hash&16)!=0));
        }
        for(int wx=x+5;wx<x+SIZE-5;wx+=16)for(int wz=z+5;wz<z+SIZE-5;wz+=16) {
            if(!garden(bare,wx,wz,2))continue;
            boolean pathX=bare.sample(wx+3,wz).surface()==Surface.PATH||bare.sample(wx-3,wz).surface()==Surface.PATH;
            boolean pathZ=bare.sample(wx,wz+3).surface()==Surface.PATH||bare.sample(wx,wz-3).surface()==Surface.PATH;
            if(!pathX&&!pathZ)continue;
            boolean blocked=false;for(var tree:trees)if(Math.abs(tree.x()-wx)<6&&Math.abs(tree.z()-wz)<6){blocked=true;break;}
            if(!blocked)benches.add(new Bench(wx,wz,pathZ));
        }
        return new Plan(x,z,seed,ids,depth,shapes,trees,benches,facilities);
    }

    /** 树冠和长椅占地只能在绿地上，且不能悬空跨越明显的高差。 */
    private static boolean garden(Plan plan,int x,int z,int radius) {
        int height=plan.sample(x,z).height();
        for(int dx=-radius;dx<=radius;dx++)for(int dz=-radius;dz<=radius;dz++) {
            var s=plan.sample(x+dx,z+dz);
            if(s.surface()!=Surface.GRASS||Math.abs(s.height()-height)>(radius==2?0:1))return false;
        }
        return true;
    }
    /** 网格邻接保持行边界，不会把上一行末尾连到下一行开头。 */
    private static int[] neighbors(int i) {int x=i%GRID,z=i/GRID;return new int[]{x>0?i-1:-1,x<GRID-1?i+1:-1,z>0?i-GRID:-1,z<GRID-1?i+GRID:-1};}

    /** 设施按功能分排，预留通道和运动空间；尺寸来自真实 NBT，超出活动区即跳过。 */
    private static void facilities(long seed,MortalCityLayout.Rect court,List<Spec> specs,List<MortalCityLayout.Placement> out) {
        int tableX=court.x()+4,barX=court.x()+4;
        for(int i=0;i<specs.size();i++) {
            Spec s=specs.get(i);int count=s.role().equals("table_tennis")?2:1;
            for(int n=0;n<count;n++) {
                int x=s.role().equals("table_tennis")?tableX:barX,z=s.role().equals("table_tennis")?court.z()+4:court.maxZ()-7;
                var r=new MortalCityLayout.Rect(x,z,x+s.width(),z+s.depth());
                if(r.maxX()<=court.maxX()-3&&r.maxZ()<=court.maxZ()-3)out.add(new MortalCityLayout.Placement(i,0,r,MortalCityTerrain.hash(seed,x,z)));
                if(s.role().equals("table_tennis"))tableX+=s.width()+5;else barX+=s.width()+4;
            }
        }
    }
}
