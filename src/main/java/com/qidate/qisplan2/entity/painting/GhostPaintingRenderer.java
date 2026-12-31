package com.qidate.qisplan2.entity.painting;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.qidate.qisplan2.client.renderer.PaintingTextures;
import com.qidate.qisplan2.client.renderer.GhostShapeRendering;
import com.qidate.qisplan2.ghost.module.form.GhostShape;
import com.qidate.qisplan2.ghost.module.form.GhostShapePlan;
import com.qidate.qisplan2.entity.ModularGhostEntity;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;

public class GhostPaintingRenderer extends EntityRenderer<GhostPaintingEntity> {
    public GhostPaintingRenderer(EntityRendererProvider.Context context) {
        super(context);
        shadowRadius = 0;
    }

    @Override
    public void render(GhostPaintingEntity entity, float entityYaw, float partialTick, PoseStack poses,
                       MultiBufferSource buffers, int light) {
        draw(poses, buffers, light, entity.getDirection(), entity.getVariant(),
                GhostPaintingFrame.forVariant(entity.getPaintingId()), getTextureLocation(entity));
        var plan = entity.shapePlan();
        if (plan.body().renderer().equals(GhostShape.PICTURE) && !plan.mounts().isEmpty()) {
            var camera = GhostShapeRendering.camera(poses.last().pose());
            poses.pushPose();
            poses.mulPose(Axis.YP.rotationDegrees(180-entity.getDirection().toYRot()));
            var variant = entity.getVariant();
            poses.translate(0,-variant.height()*.5,0);
            // 横竖画只改变挂点间距，不能把眼睛等部件拉成扁片。
            GhostShapeRendering.mounts(plan,"root",poses,buffers,entity.tickCount+partialTick,light,camera,
                    variant.width()/1.5f,variant.height()/2f);
            poses.popPose();
        }
        super.render(entity, entityYaw, partialTick, poses, buffers, light);
    }

    /** 独立实体以脚底为原点，两格高，复用挂墙画的边框和动态画面。 */
    public static void shape(ModularGhostEntity entity, GhostShapePlan plan, PoseStack poses,
                             MultiBufferSource buffers, int light, float yaw, float time) {
        var id = plan.body().asset();
        var variant = GhostPaintingVariants.get(id);
        var camera = GhostShapeRendering.camera(poses.last().pose());
        poses.pushPose();
        poses.mulPose(Axis.YP.rotationDegrees(180-yaw));
        poses.pushPose();
        poses.translate(0,1,0);
        poses.scale(.5f,.5f,1);
        draw(poses,buffers,light,Direction.NORTH,variant,GhostPaintingFrame.forVariant(id),
                PaintingTextures.texture(entity.getId(),id,variant.texture()));
        poses.popPose();
        GhostShapeRendering.mounts(plan,"root",poses,buffers,time,light,camera);
        poses.popPose();
    }

    static void draw(PoseStack poses, MultiBufferSource buffers, int light, Direction facing,
                     GhostPaintingVariant variant, GhostPaintingFrame frame, ResourceLocation texture) {
        poses.pushPose();
        // 统一以局部 +Z 朝墙外，画布和木框一起转向，东西墙也保持正面可读。
        poses.mulPose(Axis.YP.rotationDegrees(-facing.toYRot()));
        boolean framed = frame.render(poses, buffers, light, variant);
        float w = variant.width() * .5f;
        float h = variant.height() * .5f;
        float z = .01f;
        float insetV = 0;
        if (framed) {
            w *= frame.openingWidth / frame.width;
            h *= frame.openingHeight / frame.height;
            z = frame.canvasZ();
            // 横框适配 13×7 的挂墙范围，居中裁去少量上下边缘以保持画面比例。
            insetV = .5f * (1 - h * frame.openingWidth / (w * frame.openingHeight));
        }
        var canvas = buffers.getBuffer(RenderType.entityCutoutNoCull(texture));
        var pose = poses.last();
        corner(canvas, pose, -w, -h, z, 0, 1 - insetV, light);
        corner(canvas, pose,  w, -h, z, 1, 1 - insetV, light);
        corner(canvas, pose,  w,  h, z, 1, insetV, light);
        corner(canvas, pose, -w,  h, z, 0, insetV, light);
        poses.popPose();
    }

    private static void corner(VertexConsumer out, PoseStack.Pose pose, float x, float y, float z,
                               float u, float v, int light) {
        out.addVertex(pose, x, y, z).setColor(-1).setUv(u, v)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, 0, 0, 1);
    }

    @Override
    public ResourceLocation getTextureLocation(GhostPaintingEntity entity) {
        return PaintingTextures.texture(entity);
    }
}
