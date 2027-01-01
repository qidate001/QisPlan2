package com.qidate.qisplan2.entity;

import com.mojang.blaze3d.vertex.PoseStack;
import com.qidate.qisplan2.client.renderer.AnimatedModularGhostRenderer;
import com.qidate.qisplan2.client.renderer.GhostShapeRendering;
import com.qidate.qisplan2.client.renderer.GhostShapeMesh;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.texture.OverlayTexture;
import com.qidate.qisplan2.ghost.module.form.GhostShape;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import org.joml.Matrix4f;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.resources.ResourceLocation;

public class ModularGhostRenderer
        extends HumanoidMobRenderer<
        ModularGhostEntity,
        HumanoidModel<ModularGhostEntity>
        > {

    private final AnimatedModularGhostRenderer<ModularGhostEntity> animated;
    private Matrix4f camera;

    public ModularGhostRenderer(EntityRendererProvider.Context context) {
        super(context,new HumanoidModel<>(context.bakeLayer(ModelLayers.PLAYER)),.5f);
        animated=new AnimatedModularGhostRenderer<>(context);
        addLayer(new RenderLayer<>(this) {
            @Override public void render(PoseStack pose, MultiBufferSource buffers, int light, ModularGhostEntity entity,
                    float swing, float amount, float partial, float age, float yaw, float pitch) {
                if (!entity.isInvisible()) GhostShapeRendering.humanoid(entity.shapePlan(),getParentModel(),
                        pose,buffers,age,light,camera);
            }
        });
    }

    /** 同一个实体可热切换骨骼模型、独立特效或黑色人形。渲染选择不修改碰撞与 AI。 */
    @Override public void render(ModularGhostEntity entity,float yaw,float partial,PoseStack pose,
                                 MultiBufferSource buffers,int light) {
        var plan=entity.shapePlan();
        if (plan.body().renderer().equals(GhostShape.GEO)) {
            animated.render(entity,yaw,partial,pose,buffers,light);
            return;
        }
        if (!plan.body().renderer().equals(GhostShape.HUMANOID)) {
            if (entity.isInvisible()) return;
            boolean rendered;
            var custom = GhostShapeRendering.bodyRenderer(plan.body().renderer());
            if (custom != null) {
                custom.draw(new GhostShapeRendering.BodyPose(entity.getId(),entity.wall(),yaw,entity.tickCount+partial),
                        plan,pose,buffers,light);
                rendered = true;
            } else if (plan.body().renderer().equals(GhostShape.RIGID) || plan.body().renderer().equals(GhostShape.BAKED)) {
                var facing = GhostShapeRendering.camera(pose.last().pose());
                pose.pushPose();
                pose.mulPose(Axis.YP.rotationDegrees(180-yaw));
                rendered = GhostShapeMesh.draw(plan,pose,buffers,entity.tickCount+partial,light,OverlayTexture.NO_OVERLAY,facing);
                pose.popPose();
            } else rendered = GhostShapeRendering.body(plan,pose,buffers,entity.tickCount+partial,light);
            if (rendered) {
                if (shouldShowName(entity)) renderNameTag(entity,entity.getDisplayName(),pose,buffers,light,partial);
                return;
            }
        }
        camera=plan.mounts().isEmpty()?null:GhostShapeRendering.camera(pose.last().pose());
        super.render(entity,yaw,partial,pose,buffers,light);
    }

    @Override public ResourceLocation getTextureLocation(ModularGhostEntity entity) {
        var body=entity.shapePlan().body();
        return body.renderer().equals(GhostShape.HUMANOID)?body.asset():GhostShape.STEVE.asset();
    }
}
