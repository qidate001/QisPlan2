package com.qidate.qisplan2.client.renderer;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.logging.LogUtils;
import com.mojang.math.Axis;
import com.qidate.qisplan2.block.ModularGhostBlock;
import com.qidate.qisplan2.client.GhostShellModels;
import com.qidate.qisplan2.item.GhostPreset;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.GsonHelper;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoorHingeSide;

import java.io.IOException;
import java.util.Locale;

/** 和局部 variants 共用一份资源。偏移以模型像素计量，先定朝向，再偏移，最后绕局部原点旋转。 */
public record GhostShellLayout(Orientation orientation, float x, float y, float z, float yaw, Text text, boolean offscreen) {
    public enum Orientation { FIXED, FACING, HINGE }
    public enum Text { NONE, CENTER, VERTICAL, NUMBER }
    private static final GhostShellLayout DEFAULT = new GhostShellLayout(Orientation.FIXED, 0, 0, 0, 0, Text.NONE, false);

    /** 方块实体渲染器在资源重载时重建。只覆盖 variants 的资源包继续使用原布局。 */
    static GhostShellLayout load(ResourceManager resources, GhostPreset preset) {
        var path = GhostShellModels.blockFile(preset);
        var layers = resources.getResourceStack(path);
        for (var layer : layers.reversed()) {
            try (var reader = layer.openAsReader()) {
                var file = JsonParser.parseReader(reader).getAsJsonObject();
                if (file.has("qisplan2:display")) return parse(file.getAsJsonObject("qisplan2:display"));
            } catch (RuntimeException | IOException ex) {
                LogUtils.getLogger().warn("无法读取外壳布局 {}，资源包 {}", path, layer.sourcePackId(), ex);
            }
        }
        return DEFAULT;
    }

    public static GhostShellLayout parse(JsonObject display) {
        var orientation = Orientation.valueOf(GsonHelper.getAsString(display, "orientation", "fixed").toUpperCase(Locale.ROOT));
        var text = Text.valueOf(GsonHelper.getAsString(display, "text", "none").toUpperCase(Locale.ROOT));
        var offset = display.getAsJsonArray("offset");
        if (offset != null && offset.size() != 3) throw new IllegalArgumentException("offset 应包含三个坐标");
        return new GhostShellLayout(orientation, offset == null ? 0 : offset.get(0).getAsFloat(),
                offset == null ? 0 : offset.get(1).getAsFloat(), offset == null ? 0 : offset.get(2).getAsFloat(),
                GsonHelper.getAsFloat(display, "yaw", 0), text, GsonHelper.getAsBoolean(display, "offscreen", false));
    }

    public void apply(BlockState state, PoseStack pose) {
        pose.translate(.5, 0, .5);
        if (orientation != Orientation.FIXED) {
            var facing = state.getValue(ModularGhostBlock.FACING);
            if (orientation == Orientation.HINGE && state.getValue(ModularGhostBlock.OPEN))
                facing = state.getValue(ModularGhostBlock.HINGE) == DoorHingeSide.LEFT
                        ? facing.getClockWise() : facing.getCounterClockWise();
            pose.mulPose(Axis.YP.rotationDegrees(180 - facing.toYRot()));
        }
        pose.translate(x / 16, y / 16, z / 16);
        if (yaw != 0) pose.mulPose(Axis.YP.rotationDegrees(yaw));
    }
}
