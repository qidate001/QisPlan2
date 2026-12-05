package com.qidate.qisplan2.worldgen.city;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

/** 公园落地方块层：只写当前区块；路径、地形和树冠共用同一份纯坐标规划。 */
public final class MortalCityParkRenderer {
    private MortalCityParkRenderer() {}
    /** 填筑草坡、铺装、花带、树木与休息设施，NBT 运动设施由统一模板放置器处理。 */
    public static void render(WorldGenLevel level,BoundingBox box,MortalCityParks.Plan park) {
        for(int x=box.minX();x<=box.maxX();x++)for(int z=box.minZ();z<=box.maxZ();z++) {
            var s=park.sample(x,z);if(s.surface()==MortalCityParks.Surface.NONE)continue;
            int y=63+s.height();long hash=MortalCityTerrain.hash(level.getSeed(),x,z);
            for(int ground=63;ground<y;ground++)put(level,box,x,ground,z,Blocks.DIRT.defaultBlockState());
            var block=switch(s.surface()) {
                case PATH->Math.floorMod(hash,9)==0?Blocks.ANDESITE:Blocks.SMOOTH_STONE;
                case COURT->Math.floorMod(x,12)<3?Blocks.ORANGE_TERRACOTTA:Blocks.SMOOTH_SANDSTONE;
                default->Blocks.GRASS_BLOCK;
            };
            put(level,box,x,y,z,block.defaultBlockState());
            // 原空地装饰阶段可能已放短草；设施地面应保持平整干净。
            put(level,box,x,y+1,z,Blocks.AIR.defaultBlockState());
            if(s.surface()==MortalCityParks.Surface.FLOWERS) {
                boolean rim=false;
                for(var direction:Direction.Plane.HORIZONTAL)if(park.sample(x+direction.getStepX(),z+direction.getStepZ()).surface()!=MortalCityParks.Surface.FLOWERS){rim=true;break;}
                if(rim){put(level,box,x,y+1,z,Blocks.SMOOTH_STONE_SLAB.defaultBlockState());continue;}
                var flower=switch((int)Math.floorMod(hash,7)){case 0->Blocks.ALLIUM;case 1->Blocks.CORNFLOWER;case 2->Blocks.OXEYE_DAISY;case 3->Blocks.AZURE_BLUET;default->Blocks.SHORT_GRASS;};
                put(level,box,x,y+1,z,flower.defaultBlockState());
            } else if(s.surface()==MortalCityParks.Surface.GRASS&&Math.floorMod(hash,9)==0)
                put(level,box,x,y+1,z,Blocks.SHORT_GRASS.defaultBlockState());
        }
        for(var tree:park.trees) {
            int ground=64+park.sample(tree.x(),tree.z()).height(),top=ground+tree.height();
            var log=(tree.slender()?Blocks.BIRCH_LOG:Blocks.OAK_LOG).defaultBlockState();
            var leaves=(tree.slender()?Blocks.BIRCH_LEAVES:Blocks.OAK_LEAVES).defaultBlockState().setValue(BlockStateProperties.PERSISTENT,true);
            for(int y=ground;y<=top;y++)put(level,box,tree.x(),y,tree.z(),log);
            for(int dy=-2;dy<=2;dy++) {
                int radius=tree.slender()?(dy==2?1:2):(dy==2?1:3);
                for(int dx=-radius;dx<=radius;dx++)for(int dz=-radius;dz<=radius;dz++)
                    if(dx*dx+dz*dz<=radius*radius+1&&(dx!=0||dz!=0||dy>0))put(level,box,tree.x()+dx,top+dy,tree.z()+dz,leaves);
            }
        }
        for(var bench:park.benches) {
            int y=64+park.sample(bench.x(),bench.z()).height();
            for(int i=-1;i<=1;i++) {
                int x=bench.x()+(bench.alongX()?i:0),z=bench.z()+(bench.alongX()?0:i);
                put(level,box,x,y,z,Blocks.OAK_STAIRS.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING,bench.alongX()?Direction.NORTH:Direction.WEST));
            }
            int x=bench.x()+(bench.alongX()?2:0),z=bench.z()+(bench.alongX()?0:2);
            put(level,box,x,y,z,Blocks.STONE_BRICK_WALL.defaultBlockState());
            put(level,box,x,y+1,z,Blocks.LANTERN.defaultBlockState());
        }
    }
    /** 裁切写入范围，跨区块树冠由相邻区块重建自己的切片，不触发邻区块加载。 */
    private static void put(WorldGenLevel level,BoundingBox box,int x,int y,int z,BlockState state) {
        var pos=new BlockPos(x,y,z);if(box.isInside(pos))level.setBlock(pos,state,2);
    }
}
