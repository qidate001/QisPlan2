package com.qidate.qisplan2.client.model;

import com.qidate.qisplan2.entity.ModularGhostEntity;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.model.GeoModel;

/** 使用形态解析结果定位资源，模型切换不需要重新生成实体。 */
public final class AnimatedModularGhostModel<T extends ModularGhostEntity> extends GeoModel<T> {
    /** 同名资源约定让外观实体无需再声明一套模型定位代码。 */
    private ResourceLocation resource(T entity,String prefix,String suffix) {
        var id=entity.shapePlan().body().asset();
        return ResourceLocation.fromNamespaceAndPath(id.getNamespace(),prefix+id.getPath()+suffix);
    }
    /** 读取该实体类型的 GeckoLib 骨骼模型。 */
    @Override public ResourceLocation getModelResource(T entity) { return resource(entity,"geo/",".geo.json"); }
    /** 读取用户提供的实体材质。 */
    @Override public ResourceLocation getTextureResource(T entity) { return resource(entity,"textures/entity/",".png"); }
    /** 读取该实体的通用动作实现。 */
    @Override public ResourceLocation getAnimationResource(T entity) { return resource(entity,"animations/entity/",".animation.json"); }
}
