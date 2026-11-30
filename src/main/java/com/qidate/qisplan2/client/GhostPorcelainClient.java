package com.qidate.qisplan2.client;

import com.qidate.qisplan2.QisPlan2;
import com.qidate.qisplan2.core.ModBlocks;
import com.qidate.qisplan2.item.GhostPorcelainItem;
import com.qidate.qisplan2.client.renderer.GhostPorcelainModel;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.extensions.common.IClientItemExtensions;
import net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent;
import software.bernie.geckolib.renderer.GeoItemRenderer;

/** 客户端专用物品渲染注册，专用服务器不加载客户端模型类。 */
@EventBusSubscriber(modid=QisPlan2.MODID,value=Dist.CLIENT)
public final class GhostPorcelainClient {
    private GhostPorcelainClient(){}
    /** 注册背包与手持状态使用的同一 Geo 模型。 */
    @SubscribeEvent public static void extensions(RegisterClientExtensionsEvent event){
        event.registerItem(new IClientItemExtensions(){
            private final GeoItemRenderer<GhostPorcelainItem> renderer=new GeoItemRenderer<>(new GhostPorcelainModel<>());
            /** 返回该物品专用渲染器。 */
            @Override public BlockEntityWithoutLevelRenderer getCustomRenderer(){return renderer;}
        },ModBlocks.GHOST_PORCELAIN_ITEM.get());
    }
}
