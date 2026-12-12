package com.qidate.qisplan2.ghost.module.host.block;

import com.qidate.qisplan2.ghost.module.GhostModuleHost;
import com.qidate.qisplan2.ghost.module.data.GhostModuleData;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import java.util.List;

/** 静态方块定义的临时坐标绑定；不复制模块、不让全局 Block 保存位置或运行状态。 */
public record PositionedGhostBlockHost(GhostModuleHost definition,Level level,BlockPos position) implements GhostModuleHost {
    /** 固定坐标快照，拒绝 MutableBlockPos 在后续查询中改变位置。 */
    public PositionedGhostBlockHost {position=position.immutable();}
    /** 仍读取原有不可变模块定义。 */
    @Override public List<GhostModuleData.Entry> getModules(){return definition.getModules();}
    /** 静态宿主没有实例存储，不能由一次能力调用消耗或写入全局定义。 */
    @Override public boolean allowsAbilityRevivalStimulation(){return false;}
}
