package com.qidate.qisplan2.ghost.module.host;

import com.qidate.qisplan2.core.ModDataComponents;
import com.qidate.qisplan2.ghost.module.GhostModuleHost;
import com.qidate.qisplan2.ghost.module.host.attachment.GhostAttachedItemSnapshot;
import com.qidate.qisplan2.item.GhostPreset;
import com.qidate.qisplan2.item.ModularGhostItem;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;

/** 身体换形只留一份活跃模块。随身物品只保存外壳、名称、画幅等其余组件。 */
public final class GhostBodyStack {
    private ItemStack shell = ItemStack.EMPTY;

    public void remember(ItemStack stack) {
        shell = stack.getItem() instanceof ModularGhostItem ? stack.copyWithCount(1) : ItemStack.EMPTY;
        if (!shell.isEmpty()) shell.remove(ModDataComponents.GHOST_MODULES.get());
    }

    public ItemStack export(GhostModuleHost host, GhostPreset fallback) {
        if (shell.isEmpty()) return fallback.stack(host.getModules());
        var stack = shell.copy();
        stack.set(ModDataComponents.GHOST_MODULES.get(),java.util.List.copyOf(host.getModules()));
        return stack;
    }

    public void save(CompoundTag tag, HolderLookup.Provider registries) {
        if (!shell.isEmpty()) tag.put("BodyItem", GhostAttachedItemSnapshot.save(shell,registries));
    }

    public void load(CompoundTag tag, HolderLookup.Provider registries) {
        remember(tag.contains("BodyItem") ? GhostAttachedItemSnapshot.restore(tag.getCompound("BodyItem"),registries) : ItemStack.EMPTY);
    }
}
