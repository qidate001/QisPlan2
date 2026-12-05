package com.qidate.qisplan2.worldgen.city;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;

/** 高速专用断面：双向六车道、路肩与护栏；只改当前列，不带城市人行道。 */
public final class MortalCityHighwayRenderer {
    private MortalCityHighwayRenderer() {}
    /** 路面保持 Y=64 接入城环路；低丘开挖、高覆盖山体打隧道，水面或低地架桥。 */
    public static void column(WorldGenLevel level,int x,int z,MortalCityHighways.Sample road,MortalCityTerrain.Column terrain){
        if(road==null||road.distance()>=MortalCityHighways.HALF_WIDTH)return;
        double cross=road.distance();int top=(terrain.halfHeight()+1)/2;
        int centerTop=(MortalCityTerrain.sample(level.getSeed(),(int)Math.floor(road.centerX()),(int)Math.floor(road.centerZ())).halfHeight()+1)/2;
        boolean tunnel=centerTop>=78;
        // 覆盖较浅的丘陵开挖到地表；隧道只清空净空，保留上方山体。
        int clearTop=tunnel?74:Math.max(74,top+1);
        for(int y=64;y<clearTop;y++)level.setBlock(new BlockPos(x,y,z),Blocks.AIR.defaultBlockState(),2);
        level.setBlock(new BlockPos(x,62,z),Blocks.STONE_BRICKS.defaultBlockState(),2);
        boolean stripe=cross>=23&&cross<24 || (Math.abs(cross-8)<0.5||Math.abs(cross-15)<0.5)&&((int)road.along()%16<8);
        var surface=cross<1?Blocks.YELLOW_CONCRETE:stripe?Blocks.SMOOTH_QUARTZ:Blocks.CYAN_TERRACOTTA;
        level.setBlock(new BlockPos(x,63,z),surface.defaultBlockState(),2);
        if(tunnel){
            // 顶灯距离路面十格，仅靠顶灯会使车道中部过暗；路面另设连续嵌灯带。
            if(cross<1||Math.abs(cross-8)<0.65||Math.abs(cross-15)<0.65||Math.abs(cross-22)<0.65)
                level.setBlock(new BlockPos(x,63,z),Blocks.SEA_LANTERN.defaultBlockState(),2);
            // 四条连续顶灯带，避免宽隧道只有洞口亮、中间漆黑；顶部及侧壁使用实体衬砌挡水。
            var roof=Math.abs(cross-7)<0.65||Math.abs(cross-21)<0.65?Blocks.SEA_LANTERN:Blocks.SMOOTH_STONE;
            level.setBlock(new BlockPos(x,74,z),roof.defaultBlockState(),2);
            if(cross>=29)for(int y=64;y<74;y++)level.setBlock(new BlockPos(x,y,z),Blocks.POLISHED_ANDESITE.defaultBlockState(),2);
        }else if(cross>=29){
            level.setBlock(new BlockPos(x,64,z),Blocks.STONE_BRICK_WALL.defaultBlockState(),2);
            if((int)road.along()%32<2)level.setBlock(new BlockPos(x,65,z),Blocks.SEA_LANTERN.defaultBlockState(),2);
        }
        // 桥梁采用周期承墩而非把湖泊填平；桥面统一高于水面四格。
        if(top<62 && ((int)road.along()%48<3) && (cross<2||cross>26))
            for(int y=Math.max(26,top);y<62;y++)level.setBlock(new BlockPos(x,y,z),Blocks.STONE_BRICKS.defaultBlockState(),2);
    }
}
