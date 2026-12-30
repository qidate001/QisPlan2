package com.qidate.qisplan2.client;

import com.qidate.qisplan2.core.ModDataComponents;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemStack;

import java.util.Objects;

/** 只在同物品、同数量且差异局限于灵异运行状态时沿用手持高度。不修改实际物品。 */
public final class GhostHeldItemUpdate {
    private GhostHeldItemUpdate() {}

    public static boolean continuous(ItemStack before, ItemStack after) {
        if (before==after || before.isEmpty() || after.isEmpty() || !ItemStack.isSameItem(before,after)
                || before.getCount()!=after.getCount()) return false;
        var modules = ModDataComponents.GHOST_MODULES.get();
        var old = before.get(modules);
        var next = after.get(modules);
        if (old==null || next==null || old.isEmpty() || old.size()!=next.size()) return false;
        for (int i=0;i<old.size();i++) if (!old.get(i).id().equals(next.get(i).id())) return false;
        var a = before.getComponents();
        var b = after.getComponents();
        for (var key : a.keySet())
            if (!Objects.equals(a.get(key),b.get(key)) && !runtime(key)) return false;
        for (var key : b.keySet()) if (!a.has(key) && !runtime(key)) return false;
        return true;
    }

    private static boolean runtime(DataComponentType<?> type) {
        if (type == ModDataComponents.GHOST_MODULES.get()) return true;
        var key = BuiltInRegistries.DATA_COMPONENT_TYPE.getKey(type);
        if (key==null || !"qisplan2".equals(key.getNamespace())) return false;
        return switch (key.getPath()) {
            case "ghost_umbrella_open", "ghost_umbrella_opened_at", "ghost_divination_crashed_until" -> true;
            default -> false;
        };
    }
}
