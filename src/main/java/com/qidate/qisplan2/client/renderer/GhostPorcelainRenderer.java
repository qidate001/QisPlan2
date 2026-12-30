package com.qidate.qisplan2.client.renderer;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.qidate.qisplan2.block.GhostPorcelainBlock;
import com.qidate.qisplan2.block.entity.GhostPorcelainBlockEntity;
import com.qidate.qisplan2.ghost.module.form.GhostShapePlan;
import com.qidate.qisplan2.ghost.module.implementation.porcelain.GhostPorcelainModule;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;

/** 方块只提供朝向和刻字表面，静态骨架及其部件与物品、独立厉鬼完全共用。 */
public final class GhostPorcelainRenderer implements BlockEntityRenderer<GhostPorcelainBlockEntity> {
    private final GhostShapePlan.Carrier carrier = new GhostShapePlan.Carrier(GhostPorcelainModule.ID);
    private final GhostTextBlockRenderer<GhostPorcelainBlockEntity> text;

    public GhostPorcelainRenderer(BlockEntityRendererProvider.Context context) {
        text = new GhostTextBlockRenderer<>(context);
    }

    @Override public void render(GhostPorcelainBlockEntity entity,float partialTick,PoseStack pose,
                                 MultiBufferSource buffers,int light,int overlay) {
        var plan = carrier.update(entity.getModules());
        float time = entity.getLevel()==null ? 0 : entity.getLevel().getGameTime()%24000+partialTick;
        var camera = GhostShapeRendering.camera(pose.last().pose());
        pose.pushPose();
        pose.translate(.5,0,.5);
        pose.mulPose(Axis.YP.rotationDegrees(180-entity.getBlockState().getValue(GhostPorcelainBlock.FACING).toYRot()));
        GhostShapeMesh.draw(plan,pose,buffers,time,light,overlay,camera);
        pose.popPose();
        text.render(entity,partialTick,pose,buffers,light,overlay);
    }

    @Override public boolean shouldRenderOffScreen(GhostPorcelainBlockEntity entity) { return true; }
}
