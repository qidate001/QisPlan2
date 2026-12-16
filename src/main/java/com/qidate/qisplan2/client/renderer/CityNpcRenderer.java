package com.qidate.qisplan2.client.renderer;

import com.qidate.qisplan2.QisPlan2;
import com.qidate.qisplan2.entity.CityNpc;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.model.GeoModel;
import software.bernie.geckolib.renderer.GeoEntityRenderer;

/** 路人共享模型、材质与动作资源，个人资料只保存在服务端。 */
public final class CityNpcRenderer extends GeoEntityRenderer<CityNpc> {
    private static final ResourceLocation MODEL = ResourceLocation.fromNamespaceAndPath(QisPlan2.MODID,"geo/npc.geo.json");
    private static final ResourceLocation TEXTURE = ResourceLocation.fromNamespaceAndPath(QisPlan2.MODID,"textures/entity/npc.png");
    private static final ResourceLocation ANIMATION = ResourceLocation.fromNamespaceAndPath(QisPlan2.MODID,"animations/entity/npc.animation.json");

    public CityNpcRenderer(EntityRendererProvider.Context context) {
        super(context, new GeoModel<CityNpc>() {
            @Override public ResourceLocation getModelResource(CityNpc npc) { return MODEL; }
            @Override public ResourceLocation getTextureResource(CityNpc npc) { return TEXTURE; }
            @Override public ResourceLocation getAnimationResource(CityNpc npc) { return ANIMATION; }
        });
        shadowRadius = 0.32F;
    }
}
