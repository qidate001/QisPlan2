package com.qidate.qisplan2.client.renderer;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import software.bernie.geckolib.cache.object.GeoBone;
import com.qidate.qisplan2.client.model.AnimatedModularGhostModel;
import com.qidate.qisplan2.entity.ModularGhostEntity;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import software.bernie.geckolib.renderer.GeoEntityRenderer;

/** 独特外观宿主共用的渲染器；所有灵异效果仍由模块与已有框架负责。 */
public final class AnimatedModularGhostRenderer<T extends ModularGhostEntity> extends GeoEntityRenderer<T> {
    org.joml.Matrix4f camera() { return GhostShapeRendering.camera(entityRenderTranslations); }

    /** 每根骨骼各自选材。未开放的眼睛、扣件等恢复原贴图，保留原有动画与隐身判定。 */
    @Override public void renderRecursively(PoseStack pose,T entity,GeoBone bone,RenderType type,
            MultiBufferSource buffers,VertexConsumer buffer,boolean rerender,float partial,int light,int overlay,int color) {
        if (!rerender && type!=null) {
            var overrides=GhostMaterials.bones(entity.shapePlan());
            if (!overrides.isEmpty()) {
                var texture=overrides.get(bone.getName());
                type=getRenderType(entity,texture==null ? getTextureLocation(entity) : texture,buffers,partial);
                if (type==null) return;
                buffer=buffers.getBuffer(type);
            }
        }
        super.renderRecursively(pose,entity,bone,type,buffers,buffer,rerender,partial,light,overlay,color);
    }

    /** 使用当前形态对应的模型、材质和动画，阴影不参与碰撞或能力判定。 */
    public AnimatedModularGhostRenderer(EntityRendererProvider.Context context) {
        super(context,new AnimatedModularGhostModel<>());
        this.shadowRadius=0.35F;
        addRenderLayer(new GhostGeoAttachmentLayer<>(this));
    }
}
