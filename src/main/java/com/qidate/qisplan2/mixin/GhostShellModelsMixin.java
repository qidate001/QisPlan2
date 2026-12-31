package com.qidate.qisplan2.mixin;

import com.qidate.qisplan2.client.GhostShellModels;
import net.minecraft.client.renderer.block.model.BlockModel;
import net.minecraft.client.resources.model.BlockStateModelLoader.LoadedJson;
import net.minecraft.client.resources.model.ModelManager;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;

/** 复用原版已经读取的资源及其优先级，在模型烘焙前接入局部定义。 */
@Mixin(ModelManager.class)
public abstract class GhostShellModelsMixin {
    @Inject(method = "loadBlockStates", at = @At("RETURN"), cancellable = true)
    private static void qisplan2$blockShells(ResourceManager resources, Executor executor,
            CallbackInfoReturnable<CompletableFuture<Map<ResourceLocation, List<LoadedJson>>>> result) {
        result.setReturnValue(result.getReturnValue().thenApply(GhostShellModels::blocks));
    }

    @Inject(method = "loadBlockModels", at = @At("RETURN"), cancellable = true)
    private static void qisplan2$itemShells(ResourceManager resources, Executor executor,
            CallbackInfoReturnable<CompletableFuture<Map<ResourceLocation, BlockModel>>> result) {
        result.setReturnValue(result.getReturnValue().thenApply(GhostShellModels::items));
    }
}
