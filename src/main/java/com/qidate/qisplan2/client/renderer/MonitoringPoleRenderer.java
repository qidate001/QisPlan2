package com.qidate.qisplan2.client.renderer;

import com.qidate.qisplan2.block.MonitoringPoleBlock;
import com.qidate.qisplan2.block.entity.MonitoringPoleBlockEntity;
import com.qidate.qisplan2.core.ModBlocks;
import com.qidate.qisplan2.item.MonitoringPoleItem;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.AABB;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.extensions.common.IClientItemExtensions;
import net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent;
import software.bernie.geckolib.animatable.GeoAnimatable;
import software.bernie.geckolib.model.GeoModel;
import software.bernie.geckolib.renderer.GeoBlockRenderer;
import software.bernie.geckolib.renderer.GeoItemRenderer;

@EventBusSubscriber(modid="qisplan2",value=Dist.CLIENT)
public final class MonitoringPoleRenderer extends GeoBlockRenderer<MonitoringPoleBlockEntity> {
    public MonitoringPoleRenderer(){
        super(new Model<>());
        // 摄像头向前探出杆身，扩大水平渲染范围。
        withScale(1.52f);
    }

    @Override public AABB getRenderBoundingBox(MonitoringPoleBlockEntity pole){
        return new AABB(pole.getBlockPos()).inflate(1.1,0,1.1).expandTowards(0,MonitoringPoleBlock.HEIGHT-1,0);
    }

    @SubscribeEvent public static void extensions(RegisterClientExtensionsEvent event){
        event.registerItem(new IClientItemExtensions(){
            private final GeoItemRenderer<MonitoringPoleItem> renderer=new GeoItemRenderer<>(new Model<>());
            @Override public BlockEntityWithoutLevelRenderer getCustomRenderer(){return renderer;}
        },ModBlocks.MONITORING_POLE_ITEM.get());
    }

    private static final class Model<T extends GeoAnimatable> extends GeoModel<T> {
        private static final ResourceLocation GEO=ResourceLocation.parse("qisplan2:geo/block/monitoring_pole.geo.json");
        private static final ResourceLocation TEXTURE=ResourceLocation.parse("qisplan2:textures/block/monitoring_pole.png");
        private static final ResourceLocation ANIMATION=ResourceLocation.parse("qisplan2:animations/monitoring_pole.animation.json");
        @Override public ResourceLocation getModelResource(T object){return GEO;}
        @Override public ResourceLocation getTextureResource(T object){return TEXTURE;}
        @Override public ResourceLocation getAnimationResource(T object){return ANIMATION;}
    }
}
