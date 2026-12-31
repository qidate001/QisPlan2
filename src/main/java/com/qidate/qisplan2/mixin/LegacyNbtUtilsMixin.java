package com.qidate.qisplan2.mixin;

import com.qidate.qisplan2.ghost.module.host.LegacyGhostHosts;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(NbtUtils.class)
public abstract class LegacyNbtUtilsMixin {
    @ModifyVariable(method = "readBlockState", at = @At("HEAD"), argsOnly = true)
    private static CompoundTag qisplan2$restoreShell(CompoundTag tag) {
        return LegacyGhostHosts.state(tag);
    }
}
