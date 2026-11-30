package com.qidate.qisplan2.client.renderer;

import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.animatable.GeoAnimatable;
import software.bernie.geckolib.model.GeoModel;

/** 方块与物品共用用户制作的基岩骨骼模型和贴图。 */
public final class GhostPorcelainModel<T extends GeoAnimatable> extends GeoModel<T> {
    /** 加载宿主共用的基岩几何资源。 */
    @Override public ResourceLocation getModelResource(T object){return ResourceLocation.parse("qisplan2:geo/block/ghost_porcelain.geo.json");}
    /** 使用与几何 UV 对应的用户贴图。 */
    @Override public ResourceLocation getTextureResource(T object){return ResourceLocation.parse("qisplan2:textures/block/ghost_porcelain.png");}
    /** 无动画控制器，空动画资源只满足模型资源协议。 */
    @Override public ResourceLocation getAnimationResource(T object){return ResourceLocation.parse("qisplan2:animations/ghost_porcelain.animation.json");}
}
