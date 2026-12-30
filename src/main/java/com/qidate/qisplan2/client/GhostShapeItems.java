package com.qidate.qisplan2.client;

import com.qidate.qisplan2.client.renderer.GhostShapeItemRenderer;
import com.qidate.qisplan2.ghost.module.GhostModuleRegistry;
import com.qidate.qisplan2.ghost.module.form.GhostShape;
import com.qidate.qisplan2.core.ModBlocks;
import com.qidate.qisplan2.core.ModItems;
import com.qidate.qisplan2.ghost.module.implementation.porcelain.GhostPorcelainModule;
import com.qidate.qisplan2.ghost.module.implementation.umbrella.GhostUmbrellaModule;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.client.extensions.common.IClientItemExtensions;
import net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent;

/** 物品注册只指定空壳来源，几何、材质、状态和可接受的部件都归形态所有。 */
public final class GhostShapeItems {
    private static final java.util.Map<Item,ResourceLocation> SHELLS = new java.util.IdentityHashMap<>();
    private GhostShapeItems() {}

    /** 普通手持物不受影响，只有声明了握柄的形态会请求抬臂。 */
    public static boolean hasGrip(Item item) {
        var shell = SHELLS.get(item);
        if (shell==null) return false;
        var module = GhostModuleRegistry.get(shell);
        if (module==null) return false;
        for (var part : module.form().shape().parts()) if (part.role().equals(GhostShape.GRIP)) return true;
        return false;
    }

    @SubscribeEvent public static void register(RegisterClientExtensionsEvent event) {
        bind(event,ModItems.GHOST_UMBRELLA.get(),GhostUmbrellaModule.ID);
        bind(event,ModBlocks.GHOST_PORCELAIN_ITEM.get(),GhostPorcelainModule.ID);
    }

    private static void bind(RegisterClientExtensionsEvent event, Item item, ResourceLocation shell) {
        SHELLS.put(item,shell);
        event.registerItem(new IClientItemExtensions() {
            private final GhostShapeItemRenderer renderer = new GhostShapeItemRenderer(shell);
            @Override public BlockEntityWithoutLevelRenderer getCustomRenderer() { return renderer; }
        },item);
    }
}
