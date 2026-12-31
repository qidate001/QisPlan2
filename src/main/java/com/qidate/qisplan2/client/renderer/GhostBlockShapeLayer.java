package com.qidate.qisplan2.client.renderer;

import com.mojang.blaze3d.vertex.PoseStack;
import com.qidate.qisplan2.block.ModularGhostBlock;
import com.qidate.qisplan2.block.entity.ModularGhostBlockEntity;
import com.qidate.qisplan2.core.ModBlocks;
import com.qidate.qisplan2.ghost.module.GhostModuleRegistry;
import com.qidate.qisplan2.ghost.module.composition.GhostModuleComponents;
import com.qidate.qisplan2.ghost.module.form.GhostShape;
import com.qidate.qisplan2.ghost.module.form.GhostShapePlan;
import com.qidate.qisplan2.ghost.tombstone.client.GhostTombstoneTextLayout;
import com.qidate.qisplan2.item.GhostPreset;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.world.level.block.RenderShape;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;

import java.util.EnumMap;

/** 静态几何由区块绘制，动态主体和附件沿用形态树。布局只从对应外壳的配置读取。 */
public final class GhostBlockShapeLayer implements BlockEntityRenderer<ModularGhostBlockEntity> {
    private final EnumMap<GhostPreset, Layer> layers = new EnumMap<>(GhostPreset.class);

    private record Layer(GhostShellLayout layout, GhostShapePlan.Carrier carrier, boolean dynamic,
                         boolean onlyMounted, BlockEntityRenderer<ModularGhostBlockEntity> text) {}

    private GhostBlockShapeLayer(BlockEntityRendererProvider.Context context) {
        var resources = Minecraft.getInstance().getResourceManager();
        for (var preset : GhostPreset.values()) {
            if (!preset.placeable()) continue;
            var layout = GhostShellLayout.load(resources, preset);
            boolean dynamic = preset.block().renderShape() == RenderShape.ENTITYBLOCK_ANIMATED;
            var module = GhostModuleRegistry.get(preset.id());
            boolean onlyMounted = module != null && module.form().shape().parts().stream().allMatch(GhostShape.Part::onlyWhenMounted);
            BlockEntityRenderer<ModularGhostBlockEntity> text = switch (layout.text()) {
                case NONE -> null;
                case CENTER -> new GhostTextBlockRenderer<>(context);
                case NUMBER -> new GhostDoorPlateBlockEntityRenderer(context);
                case VERTICAL -> new GhostTextBlockRenderer<>(context, (value, font) ->
                        GhostTombstoneTextLayout.layout(value, font).stream().map(g ->
                                new GhostTextBlockRenderer.Glyph(g.text(), g.x(), g.y(), g.rotation(), g.scale())).toList());
            };
            layers.put(preset, new Layer(layout, new GhostShapePlan.Carrier(preset.id(), !dynamic), dynamic, onlyMounted, text));
        }
    }

    public static void register(EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(ModBlocks.MODULAR_GHOST_BLOCK_ENTITY.get(), GhostBlockShapeLayer::new);
    }

    @Override public boolean shouldRenderOffScreen(ModularGhostBlockEntity host) {
        return layers.get(host.shell()).layout.offscreen();
    }

    @Override public void render(ModularGhostBlockEntity host, float partial, PoseStack pose, MultiBufferSource buffers,
                                 int light, int overlay) {
        if (!ModularGhostBlock.primary(host.getBlockState())) return;
        var layer = layers.get(host.shell());
        var entries = host.getModules();
        // 保留静态方块的快速路径。动态外壳在模块已取空时仍需绘制主体。
        boolean bare = entries.isEmpty() || (layer.onlyMounted && entries.size() == 1
                && entries.getFirst().id().equals(host.shell().id()) && GhostModuleComponents.read(entries.getFirst()).isEmpty());
        if (layer.dynamic || !bare) {
            var plan = layer.carrier.update(entries);
            if (layer.dynamic || !plan.mounts().isEmpty()) {
                float time = host.getLevel() == null ? 0 : host.getLevel().getGameTime() % 24000 + partial;
                var camera = GhostShapeRendering.camera(pose.last().pose());
                pose.pushPose();
                layer.layout.apply(host.getBlockState(), pose);
                if (layer.dynamic) GhostShapeMesh.draw(plan, pose, buffers, time, light, overlay, camera);
                else GhostShapeRendering.mounts(plan, "root", pose, buffers, time, light, camera);
                pose.popPose();
            }
        }
        if (layer.text != null) layer.text.render(host, partial, pose, buffers, light, overlay);
    }
}
