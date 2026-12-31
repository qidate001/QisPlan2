package com.qidate.qisplan2.client.renderer;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.qidate.qisplan2.block.GhostPianoBlock;
import com.qidate.qisplan2.block.GhostTombstoneBlock;
import com.qidate.qisplan2.block.entity.AbstractModularGhostBlockEntity;
import com.qidate.qisplan2.block.entity.GhostTombstoneBlockEntity;
import com.qidate.qisplan2.core.ModBlocks;
import com.qidate.qisplan2.ghost.module.GhostModuleRegistry;
import com.qidate.qisplan2.ghost.module.composition.GhostModuleComponents;
import com.qidate.qisplan2.ghost.module.form.GhostShape;
import com.qidate.qisplan2.ghost.module.form.GhostShapePlan;
import com.qidate.qisplan2.ghost.module.implementation.GhostPianoModule;
import com.qidate.qisplan2.ghost.module.implementation.GhostStoveModule;
import com.qidate.qisplan2.ghost.module.implementation.door.GhostDoorModule;
import com.qidate.qisplan2.ghost.module.implementation.door.GhostDoorPlateModule;
import com.qidate.qisplan2.ghost.module.implementation.tombstone.GhostTombstoneModule;
import com.qidate.qisplan2.ghost.tombstone.client.GhostTombstoneTextLayout;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoorHingeSide;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;

/** 静态几何仍由区块批量绘制。方块适配器只负责原点、朝向和原有文字层。 */
public final class GhostBlockShapeLayer<T extends AbstractModularGhostBlockEntity> implements BlockEntityRenderer<T> {
    @FunctionalInterface
    private interface Placement {
        boolean apply(BlockState state, PoseStack pose);
    }

    private final GhostShapePlan.Carrier carrier;
    private final ResourceLocation bareShell;
    private final Placement placement;
    private final BlockEntityRenderer<T> text;

    private GhostBlockShapeLayer(ResourceLocation shell, Placement placement, BlockEntityRenderer<T> text) {
        this.carrier = new GhostShapePlan.Carrier(shell,true);
        var module = GhostModuleRegistry.get(shell);
        bareShell = module!=null && module.form().shape().parts().stream().allMatch(GhostShape.Part::onlyWhenMounted)
                ? shell : null;
        this.placement = placement;
        this.text = text;
    }

    public static void register(EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(ModBlocks.GHOST_STOVE_BLOCK_ENTITY.get(),
                ctx -> new GhostBlockShapeLayer<>(GhostStoveModule.ID,(s,p) -> true,null));
        event.registerBlockEntityRenderer(ModBlocks.GHOST_DOOR_BLOCK_ENTITY.get(),
                ctx -> new GhostBlockShapeLayer<>(GhostDoorModule.ID,GhostBlockShapeLayer::door,null));
        event.registerBlockEntityRenderer(ModBlocks.GHOST_PIANO_BLOCK_ENTITY.get(),
                ctx -> new GhostBlockShapeLayer<>(GhostPianoModule.ID,(state,pose) -> {
                    if (state.getValue(GhostPianoBlock.PART)!=GhostPianoBlock.Part.LEFT) return false;
                    face(pose,state.getValue(GhostPianoBlock.FACING));
                    pose.translate(.5,0,-1.5/16);
                    pose.mulPose(Axis.YP.rotationDegrees(180));
                    return true;
                },null));
        event.registerBlockEntityRenderer(ModBlocks.GHOST_DOOR_PLATE_BLOCK_ENTITY.get(),
                ctx -> new GhostBlockShapeLayer<>(GhostDoorPlateModule.ID,(state,pose) -> {
                    face(pose,state.getValue(BlockStateProperties.HORIZONTAL_FACING));
                    pose.translate(0,7.0/16,7.5/16);
                    return true;
                },new GhostDoorPlateBlockEntityRenderer(ctx)));
        event.registerBlockEntityRenderer(ModBlocks.GHOST_TOMBSTONE_BLOCK_ENTITY.get(),
                ctx -> new GhostBlockShapeLayer<>(GhostTombstoneModule.ID,(state,pose) -> {
                    if (state.getValue(GhostTombstoneBlock.PART)!=GhostTombstoneBlock.Part.LOWER) return false;
                    face(pose,state.getValue(GhostTombstoneBlock.FACING));
                    pose.translate(0,0,-5.0/16);
                    return true;
                },new GhostTextBlockRenderer<GhostTombstoneBlockEntity>(ctx,(value,font) ->
                        GhostTombstoneTextLayout.layout(value,font).stream().map(g ->
                                new GhostTextBlockRenderer.Glyph(g.text(),g.x(),g.y(),g.rotation(),g.scale())).toList())));
    }

    private static void face(PoseStack pose, Direction direction) {
        pose.mulPose(Axis.YP.rotationDegrees(180-direction.toYRot()));
    }

    private static boolean door(BlockState state, PoseStack pose) {
        if (state.getValue(DoorBlock.HALF)!=DoubleBlockHalf.LOWER) return false;
        var direction = state.getValue(DoorBlock.FACING);
        if (state.getValue(DoorBlock.OPEN)) direction = state.getValue(DoorBlock.HINGE)==DoorHingeSide.LEFT
                ? direction.getClockWise() : direction.getCounterClockWise();
        face(pose,direction);
        pose.translate(0,0,6.5/16);
        return true;
    }

    @Override public void render(T entity, float partial, PoseStack pose, MultiBufferSource buffers,
                                 int light, int overlay) {
        if (text!=null) text.render(entity,partial,pose,buffers,light,overlay);
        var entries = entity.getModules();
        // 普通未融合方块没有附件，避免为每个可见方块每帧构造外观快照。
        if (entries.isEmpty() || (entries.size()==1 && entries.getFirst().id().equals(bareShell)
                && GhostModuleComponents.read(entries.getFirst()).isEmpty())) return;
        var plan = carrier.update(entries);
        if (plan.mounts().isEmpty()) return;
        var camera = GhostShapeRendering.camera(pose.last().pose());
        pose.pushPose();
        pose.translate(.5,0,.5);
        if (placement.apply(entity.getBlockState(),pose)) {
            float time = entity.getLevel()==null ? 0 : entity.getLevel().getGameTime()%24000+partial;
            GhostShapeRendering.mounts(plan,"root",pose,buffers,time,light,camera);
        }
        pose.popPose();
    }
}
