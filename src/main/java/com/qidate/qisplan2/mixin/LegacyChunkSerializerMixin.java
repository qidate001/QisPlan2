package com.qidate.qisplan2.mixin;

import com.qidate.qisplan2.ghost.module.host.LegacyGhostHosts;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.chunk.storage.ChunkSerializer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(ChunkSerializer.class)
public abstract class LegacyChunkSerializerMixin {
    @ModifyVariable(method = "read", at = @At("HEAD"), argsOnly = true)
    private static CompoundTag qisplan2$restoreShell(CompoundTag tag) {
        return LegacyGhostHosts.chunk(tag);
    }
}
