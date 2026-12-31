package com.qidate.qisplan2.client.renderer;

import com.mojang.blaze3d.vertex.PoseStack;
import com.qidate.qisplan2.ghost.module.form.GhostShapePlan;
import com.qidate.qisplan2.ghost.module.host.item.GhostItemData;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/** 形态物品只负责从组件取快照。手持、展示框及背包的摆放交给 display 变换。 */
public final class GhostShapeItemRenderer extends BlockEntityWithoutLevelRenderer {
    private final java.util.Map<ResourceLocation,GhostShapePlan.Carrier> carriers=new java.util.HashMap<>();

    public GhostShapeItemRenderer() {
        super(Minecraft.getInstance().getBlockEntityRenderDispatcher(),Minecraft.getInstance().getEntityModels());
    }

    @Override public void renderByItem(ItemStack stack, ItemDisplayContext context, PoseStack pose,
                                       MultiBufferSource buffers, int light, int overlay) {
        var shell=com.qidate.qisplan2.item.GhostPreset.of(stack).id();
        var plan = carriers.computeIfAbsent(shell,GhostShapePlan.Carrier::new).update(GhostItemData.getModules(stack));
        var mc = Minecraft.getInstance();
        float time = mc.level == null ? 0 : mc.level.getGameTime()%24000 + mc.getTimer().getGameTimeDeltaPartialTick(false);
        pose.pushPose();
        pose.translate(.5,.51,.5);
        // 物品矩阵已经包含展示旋转，广告牌只保留缩放。背包坐标的 Y 轴向下。
        float scale = pose.last().pose().getScale(new Vector3f()).x;
        var camera = new Matrix4f().scaling(scale,context==ItemDisplayContext.GUI ? -scale : scale,scale);
        GhostShapeMesh.draw(plan,pose,buffers,time,light,overlay,camera);
        pose.popPose();
    }
}
