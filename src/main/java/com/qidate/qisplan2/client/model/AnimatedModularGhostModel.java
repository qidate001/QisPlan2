package com.qidate.qisplan2.client.model;

import com.qidate.qisplan2.ghost.module.form.GhostAssets;
import com.qidate.qisplan2.entity.ModularGhostEntity;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.model.GeoModel;

/** 使用形态解析结果定位资源，模型切换不需要重新生成实体。 */
public final class AnimatedModularGhostModel<T extends ModularGhostEntity> extends GeoModel<T> {
    @Override public ResourceLocation getModelResource(T entity) {
        return GhostAssets.geometry(entity.shapePlan().body().asset());
    }

    @Override public ResourceLocation getTextureResource(T entity) {
        return GhostAssets.texture(entity.shapePlan().body().asset());
    }

    @Override public ResourceLocation getAnimationResource(T entity) {
        return GhostAssets.animation(entity.shapePlan().body().asset());
    }
}
