package com.qidate.qisplan2.worldgen.city;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;

/** 主干道花坛的连续图案；在道路局部坐标中采样，横向、斜向及负坐标共用同一算法。 */
public final class MortalCityMedianGarden {
    public enum Plant { OAK_HEDGE, AZALEA_HEDGE, ROSE, LILAC, GRASS, FLOWER, EMPTY }
    public record Pattern(boolean rose,double cross,double along,long seed) {}
    public record Tree(int height,int radius,int dx,int dz) {}
    private MortalCityMedianGarden() {}

    /** 每段主干道稳定选择一种景观，图案不随生成区块重新起算。 */
    public static Pattern pattern(long seed,int x,int z) {
        int cx=Math.floorDiv(x+384,768)*768,cz=Math.floorDiv(z+384,768)*768;
        boolean vertical=Math.abs(x-cx+0.5)<13;
        int along=vertical?z:x,line=vertical?cx:cz;
        long style=MortalCityTerrain.hash(seed^0x4d454449414eL,line+(vertical?17:0),Math.floorDiv(along,768));
        return new Pattern((style&1)!=0,(vertical?x-cx:z-cz)+0.5,along+0.5,style);
    }

    /** 双绿篱为两条反相正弦曲线；玫瑰带加低矮叶片镶边，端头只生成矮篱与小花。 */
    public static Plant plant(Pattern p,double endDistance) {
        double phase=(p.along()+Math.floorMod(p.seed(),53))*Math.PI/40;
        double wave=7*Math.sin(phase),a=Math.abs(p.cross()-wave),b=Math.abs(p.cross()+wave);
        if(endDistance<0)return Math.abs(p.cross())>8||endDistance< -9?Plant.AZALEA_HEDGE:Plant.FLOWER;
        if(endDistance<8)return Plant.AZALEA_HEDGE;
        if(Math.abs(p.cross())>10.5)return Plant.OAK_HEDGE;
        if(p.rose()) {
            if(a<1.8)return Plant.ROSE;
            if(a<2.8)return Plant.AZALEA_HEDGE;
        } else {
            if(a<1.25&&b<1.25)return Math.cos(phase)>=0?Plant.AZALEA_HEDGE:Plant.OAK_HEDGE;
            if(a<1.25)return Plant.AZALEA_HEDGE;
            if(b<1.25)return Plant.OAK_HEDGE;
        }
        long hash=MortalCityTerrain.hash(p.seed(),(int)Math.floor(p.cross()),(int)Math.floor(p.along()));
        return switch((int)Math.floorMod(hash,13)){case 0,1->Plant.LILAC;case 2,3->Plant.FLOWER;case 4,5,6,7,8->Plant.GRASS;default->Plant.EMPTY;};
    }

    /** 两侧交替布树，完整图案带附近不落树干；树高与树冠半径由锚点决定。 */
    public static Tree tree(Pattern p,double endDistance,List<MortalCityLayout.Road> roads,int x,int z) {
        if(endDistance<22)return null;
        int slot=Math.floorDiv((int)Math.floor(p.along()),32);
        double along=slot*32+16;
        long hash=MortalCityTerrain.hash(p.seed(),slot,31);
        double cross=(slot%2==0?1:-1)*7.5;
        double wave=7*Math.sin((along+Math.floorMod(p.seed(),53))*Math.PI/40);
        if(Math.abs(cross-wave)<3||!p.rose()&&Math.abs(cross+wave)<3)return null;
        int da=(int)Math.floor(p.along()-along),dc=(int)Math.floor(p.cross()-cross);
        int radius=2+(int)Math.floorMod(hash,2),height=4+(int)Math.floorMod(hash>>>8,6);
        if(Math.abs(da)>radius||Math.abs(dc)>radius)return null;
        boolean vertical=Math.abs(x-Math.floorDiv(x+384,768)*768+0.5)<13;
        int rootX=vertical?x-dc:x-da,rootZ=vertical?z-da:z-dc;
        if(MortalCityRoadStyle.medianEndDistance(roads,rootX,rootZ)<22)return null;
        return new Tree(height,radius,dc,da);
    }

    /** 仅为已经确认为花坛的当前列写入植物，桥面和横穿步道不会进入本入口。 */
    public static void renderColumn(WorldGenLevel level,List<MortalCityLayout.Road> roads,int x,int z,int logicalX,int logicalZ) {
        Pattern p=pattern(level.getSeed(),logicalX,logicalZ);
        double end=MortalCityRoadStyle.medianEndDistance(roads,logicalX,logicalZ);
        Plant plant=plant(p,end);
        switch(plant) {
            case OAK_HEDGE->put(level,x,64,z,leaves(false));
            case AZALEA_HEDGE->put(level,x,64,z,leaves(true));
            case ROSE->tall(level,x,z,Blocks.ROSE_BUSH.defaultBlockState());
            case LILAC->tall(level,x,z,Blocks.LILAC.defaultBlockState());
            case GRASS->put(level,x,64,z,Blocks.SHORT_GRASS.defaultBlockState());
            case FLOWER->put(level,x,64,z,Math.floorMod(logicalX+logicalZ,3)==0?Blocks.CORNFLOWER.defaultBlockState():Blocks.AZURE_BLUET.defaultBlockState());
            default->{}
        }
        var tree=tree(p,end,roads,logicalX,logicalZ);if(tree==null)return;
        if(tree.dx()==0&&tree.dz()==0)for(int y=64;y<=64+tree.height();y++)put(level,x,y,z,Blocks.OAK_LOG.defaultBlockState());
        for(int dy=-2;dy<=2;dy++) {
            int radius=dy==2?1:tree.radius();
            if(tree.dx()*tree.dx()+tree.dz()*tree.dz()<=radius*radius+1&&(tree.dx()!=0||tree.dz()!=0||dy>0))
                put(level,x,64+tree.height()+dy,z,leaves(false));
        }
    }
    /** 景观叶片必须持久存在，不依赖自然树叶距离更新。 */
    private static BlockState leaves(boolean azalea) {return (azalea?Blocks.AZALEA_LEAVES:Blocks.OAK_LEAVES).defaultBlockState().setValue(BlockStateProperties.PERSISTENT,true);}
    /** 高花同时写上下半部，避免玫瑰、丁香只生成一半。 */
    private static void tall(WorldGenLevel level,int x,int z,BlockState state) {
        put(level,x,64,z,state.setValue(BlockStateProperties.DOUBLE_BLOCK_HALF,DoubleBlockHalf.LOWER));
        put(level,x,65,z,state.setValue(BlockStateProperties.DOUBLE_BLOCK_HALF,DoubleBlockHalf.UPPER));
    }
    /** 调用方已按当前区块逐列裁切，不访问相邻区块。 */
    private static void put(WorldGenLevel level,int x,int y,int z,BlockState state){level.setBlock(new BlockPos(x,y,z),state,2);}
}
