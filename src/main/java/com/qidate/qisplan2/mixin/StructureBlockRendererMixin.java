package com.qidate.qisplan2.mixin;

import com.qidate.qisplan2.core.QisConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.blockentity.StructureBlockRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 放宽大型结构范围线的距离裁剪；只影响客户端，不强制加载远处区块。 */
@Mixin(StructureBlockRenderer.class)
public abstract class StructureBlockRendererMixin {
    /**
     * 扩展模式至少显示至 512 格，较高视距下按区块可视距离加 96 格余量。
     * 关闭开关时不干预原版返回值，恢复原版 96 格裁剪。
     */
    @Inject(method = "getViewDistance", at = @At("HEAD"), cancellable = true)
    private void qisplan2$extendViewDistance(CallbackInfoReturnable<Integer> cir) {
        if (QisConfig.UNLIMITED_STRUCTURE_SIZE.get()) {
            cir.setReturnValue(Math.max(512, Minecraft.getInstance().options.getEffectiveRenderDistance() * 16 + 96));
        }
    }
}
