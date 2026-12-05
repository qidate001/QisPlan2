package com.qidate.qisplan2.worldgen.city;

import com.qidate.qisplan2.core.ModBlocks;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.state.BlockState;

/** 地形材质适配：将纯几何高度转换成方块，供生成与高度查询共用。 */
final class MortalCityTerrainBlocks {
    private MortalCityTerrainBlocks() {}

    /** 返回指定高度的完整地层；最低层为基岩，水面固定，半格沙滩支持含水。 */
    static BlockState at(MortalCityTerrain.Column c, int y, int minY) {
        if (y == minY) return Blocks.BEDROCK.defaultBlockState();
        int top = Math.floorDiv(c.halfHeight(), 2);
        if (y < top) {
            if (y < top - 4) return Blocks.STONE.defaultBlockState();
            if (top>150 && y==top-1) return Blocks.SNOW_BLOCK.defaultBlockState();
            if (top>120) return Blocks.STONE.defaultBlockState();
            if (c.beach()) return Blocks.SAND.defaultBlockState();
            if (c.halfHeight() < MortalCityTerrain.SEA_LEVEL * 2) return Blocks.GRAVEL.defaultBlockState();
            return (y == top - 1 ? Blocks.GRASS_BLOCK : Blocks.DIRT).defaultBlockState();
        }
        if (y == top && (c.halfHeight() & 1) != 0)
            return (c.beach() ? ModBlocks.SAND_SLAB : ModBlocks.GRAVEL_SLAB).get().defaultBlockState().setValue(SlabBlock.WATERLOGGED, y < MortalCityTerrain.SEA_LEVEL);
        return (y < MortalCityTerrain.SEA_LEVEL ? Blocks.WATER : Blocks.AIR).defaultBlockState();
    }
}
