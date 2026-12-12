package com.qidate.qisplan2.ghost.module.host.block;

import com.qidate.qisplan2.ghost.module.GhostModuleHost;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import java.util.HashSet;

/** 所有方块宿主查找共用此入口，调用方不再猜测上下半部或存储位置。 */
public final class GhostBlockHosts {
    private GhostBlockHosts() {}
    /** 支持间接指向，拒绝循环、缺失区块和无效结构；不返回半途的数据副本。 */
    public static BlockPos dataPosition(BlockGetter level,BlockPos pos) {
        var visited=new HashSet<BlockPos>();var current=pos.immutable();
        for(int depth=0;depth<32;depth++){
            if(!visited.add(current)||(level instanceof LevelReader reader&&!reader.hasChunkAt(current)))return null;
            var state=level.getBlockState(current);
            if(!(state.getBlock() instanceof GhostBlockDataLocator locator))return current;
            var next=locator.ghostDataPosition(level,current,state);
            if(next==null)return null;
            if(next.equals(current))return current;
            current=next.immutable();
        }
        return null;
    }
    /** 返回真正存储数据的方块实体，既可用于模块也可用于文字等宿主能力。 */
    public static BlockEntity blockEntity(BlockGetter level,BlockPos pos) {
        var data=dataPosition(level,pos);return data==null?null:level.getBlockEntity(data);
    }
    /** 优先使用实际方块实体；不可变静态方块绑定当前坐标，但继续共享原有定义。 */
    public static GhostModuleHost find(BlockGetter level,BlockPos pos) {
        var data=dataPosition(level,pos);if(data==null)return null;
        if(level.getBlockEntity(data) instanceof GhostModuleHost host)return host;
        return level.getBlockState(data).getBlock() instanceof GhostModuleHost host
                ? level instanceof Level world?new PositionedGhostBlockHost(host,world,data):host:null;
    }
}
