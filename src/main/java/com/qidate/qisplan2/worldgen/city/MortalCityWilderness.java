package com.qidate.qisplan2.worldgen.city;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

/** 城外植被使用固定世界网格候选；邻区块重建同一棵树，只写属于自己的树干和树冠切片。 */
public final class MortalCityWilderness {
    private MortalCityWilderness() {}
    /** 森林密度随低频场变化，留出草甸；高地偏针叶，低地混合橡木和白桦。 */
    public static void render(WorldGenLevel level,BoundingBox box,MortalCityAtlas.Window roads){
        long seed=level.getSeed();
        for(int x=box.minX();x<=box.maxX();x++)for(int z=box.minZ();z<=box.maxZ();z++){
            if(MortalCityTerrain.boardwalk(seed,x,z)||MortalCityAtlas.district(seed,x,z).inward(x,z)>-35||blockedByRoad(seed,x,z,roads))continue;
            var c=MortalCityTerrain.sample(seed,x,z);int y=(c.halfHeight()+1)/2;
            if(c.beach()||y<=60||y>120)continue;
            long h=MortalCityTerrain.hash(seed+101,x,z);
            if(Math.floorMod(h,7)==0)put(level,box,x,y,z,(Math.floorMod(h,31)==0?Blocks.POPPY:Blocks.SHORT_GRASS).defaultBlockState());
        }
        for(int gx=Math.floorDiv(box.minX()-5,12);gx<=Math.floorDiv(box.maxX()+5,12);gx++)
            for(int gz=Math.floorDiv(box.minZ()-5,12);gz<=Math.floorDiv(box.maxZ()+5,12);gz++){
                long h=MortalCityTerrain.hash(seed+102,gx,gz);
                int x=gx*12+2+(int)Math.floorMod(h,8),z=gz*12+2+(int)Math.floorMod(h>>>12,8);
                double density=0.35+0.6*MortalCityTerrain.noise(seed+103,x/260.0,z/260.0);
                if((h>>>24&65535)/65536.0>density||MortalCityAtlas.district(seed,x,z).inward(x,z)>-42)continue;
                if(blockedByRoad(seed,x,z,roads)||blockedByRoad(seed,x-5,z,roads)||blockedByRoad(seed,x+5,z,roads)||blockedByRoad(seed,x,z-5,roads)||blockedByRoad(seed,x,z+5,roads))continue;
                var ground=MortalCityTerrain.sample(seed,x,z);int y=(ground.halfHeight()+1)/2;
                if(ground.beach()||y<=62||y>120)continue;
                boolean slope=false;
                for(int dx:new int[]{-3,3})for(int dz:new int[]{-3,3})if(Math.abs(MortalCityTerrain.sample(seed,x+dx,z+dz).halfHeight()/2-y)>2)slope=true;
                if(slope)continue;
                int height=6+(int)Math.floorMod(h>>>32,6);boolean pine=y>90||Math.floorMod(h,4)==0,birch=!pine&&Math.floorMod(h,3)==0;
                var log=(pine?Blocks.SPRUCE_LOG:birch?Blocks.BIRCH_LOG:Blocks.OAK_LOG).defaultBlockState();
                var leaves=(pine?Blocks.SPRUCE_LEAVES:birch?Blocks.BIRCH_LEAVES:Blocks.OAK_LEAVES).defaultBlockState().setValue(BlockStateProperties.PERSISTENT,true);
                for(int dy=0;dy<height;dy++)put(level,box,x,y+dy,z,log);
                for(int dy=pine?2:height-4;dy<=height;dy++){
                    int radius=pine?Math.min(4,1+(height-dy)/2):dy==height?1:3;
                    for(int dx=-radius;dx<=radius;dx++)for(int dz=-radius;dz<=radius;dz++)
                        if(dx*dx+dz*dz<=radius*radius+1&&(dx!=0||dz!=0||dy==height))put(level,box,x+dx,y+dy,z+dz,leaves);
                }
            }
    }
    /** 深埋隧道上方仍可长森林；地面高速、开挖路堑和洞口则完整避让。 */
    private static boolean blockedByRoad(long seed,int x,int z,MortalCityAtlas.Window roads){
        var road=roads.highway(x,z);if(road==null)return false;
        int top=(MortalCityTerrain.sample(seed,x,z).halfHeight()+1)/2;
        int centerTop=(MortalCityTerrain.sample(seed,(int)Math.floor(road.centerX()),(int)Math.floor(road.centerZ())).halfHeight()+1)/2;
        return top<82||centerTop<78;
    }

    /** 放置时只检查当前块是否为空或短草，绝不覆盖道路、建筑和相邻区块。 */
    private static void put(WorldGenLevel level,BoundingBox box,int x,int y,int z,BlockState state){
        var pos=new BlockPos(x,y,z);if(!box.isInside(pos))return;
        var old=level.getBlockState(pos);if(old.isAir()||old.is(Blocks.SHORT_GRASS))level.setBlock(pos,state,2);
    }
}
