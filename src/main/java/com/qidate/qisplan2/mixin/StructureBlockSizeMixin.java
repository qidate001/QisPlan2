package com.qidate.qisplan2.mixin;
import com.qidate.qisplan2.core.QisConfig;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import net.minecraft.world.level.block.entity.StructureBlockEntity;
/** 读取结构数据时按开关保留完整尺寸与偏移。 */
@Mixin(StructureBlockEntity.class)
public abstract class StructureBlockSizeMixin {
    /** 扩展正向上界，尺寸下界仍为零。 */
    @ModifyConstant(method="loadAdditional", constant=@Constant(intValue=48))
    private int maximum(int value) { return QisConfig.UNLIMITED_STRUCTURE_SIZE.get() ? Integer.MAX_VALUE : value; }
    /** 扩展负方向偏移。 */
    @ModifyConstant(method="loadAdditional", constant=@Constant(intValue=-48))
    private int minimum(int value) { return QisConfig.UNLIMITED_STRUCTURE_SIZE.get() ? -Integer.MAX_VALUE : value; }
}
