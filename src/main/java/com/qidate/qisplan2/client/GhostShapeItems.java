package com.qidate.qisplan2.client;
import com.qidate.qisplan2.item.GhostPreset;
import net.minecraft.world.item.ItemStack;

import com.qidate.qisplan2.client.renderer.GhostShapeItemRenderer;
import com.qidate.qisplan2.ghost.module.GhostModuleRegistry;
import com.qidate.qisplan2.ghost.module.form.GhostShape;
import com.qidate.qisplan2.ghost.module.form.GhostFormOverride;
import com.qidate.qisplan2.ghost.module.host.item.GhostItemData;
import com.qidate.qisplan2.core.ModItems;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.client.extensions.common.IClientItemExtensions;
import net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent;

/** 物品注册只指定空壳来源，几何、材质、状态和可接受的部件都归形态所有。 */
public final class GhostShapeItems {
    private GhostShapeItems() {}

    public static boolean hasGrip(ItemStack stack) {
        var shell=GhostPreset.of(stack);
        if (shell==GhostPreset.EMPTY) return false;
        var module=GhostModuleRegistry.get(shell.id());
        return module!=null && module.form().shape().parts().stream().anyMatch(p->p.role().equals(GhostShape.GRIP));
    }

    /** 预设用稳定字符串保存。资源按各自的谓词分开选择，保留蜡烛原有点燃变体。 */
    @SubscribeEvent public static void setup(net.neoforged.fml.event.lifecycle.FMLClientSetupEvent event) {
        event.enqueueWork(()->{
            for (var preset:GhostPreset.values()) {
                net.minecraft.client.renderer.item.ItemProperties.register(ModItems.MODULAR_GHOST_ITEM.get(),
                        preset.id().withPrefix("shell/"),(stack,level,entity,seed)-> {
                            if (GhostPreset.of(stack)!=preset) return 0f;
                            // 无专用物品资源的换形实例复用形态树；真正的空壳仍显示原有图标。
                            if (preset==GhostPreset.EMPTY && GhostItemData.getModules(stack).stream()
                                    .noneMatch(e -> e.hasCustomKey(GhostFormOverride.KEY,"model"))) return 0f;
                            return 1f;
                        });
            }
        });
    }

    @SubscribeEvent public static void register(RegisterClientExtensionsEvent event) {
        event.registerItem(new IClientItemExtensions() {
            private final GhostShapeItemRenderer renderer=new GhostShapeItemRenderer();
            @Override public BlockEntityWithoutLevelRenderer getCustomRenderer() { return renderer; }
        },ModItems.MODULAR_GHOST_ITEM.get());
    }
}
