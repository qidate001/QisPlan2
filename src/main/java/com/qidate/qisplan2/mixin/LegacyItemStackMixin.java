package com.qidate.qisplan2.mixin;

import com.qidate.qisplan2.ghost.module.host.LegacyGhostHosts;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.Tag;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import java.util.Optional;

@Mixin(ItemStack.class)
public abstract class LegacyItemStackMixin {
    @Inject(method = "parse", at = @At("HEAD"), cancellable = true)
    private static void qisplan2$restoreShell(HolderLookup.Provider registries, Tag tag,
                                             CallbackInfoReturnable<Optional<ItemStack>> result) {
        if (!(tag instanceof CompoundTag item)) return;
        var migrated = LegacyGhostHosts.item(item, registries);
        if (migrated != item) result.setReturnValue(ItemStack.parse(registries, migrated));
    }
}
