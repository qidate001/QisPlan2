package com.qidate.qisplan2.ghost.module.host.block;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;

/** 多部分方块的物理声明。只定位数据，不判断任何厉鬼模块。 */
public interface GhostBlockDataLocator {
    /** 返回数据位置；结构损坏时返回 null。不得为了查找而强制加载区块。 */
    BlockPos ghostDataPosition(BlockGetter level, BlockPos pos, BlockState state);
}
