package com.qidate.qisplan2.entity.painting;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.qidate.qisplan2.ghost.module.form.GhostAssets;
import com.qidate.qisplan2.ghost.module.implementation.painting.GhostPaintingModule;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import org.joml.Vector3f;
import software.bernie.geckolib.cache.GeckoLibCache;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.util.RenderUtil;

import java.util.ArrayList;
import java.util.List;

/** 外框、内口、背面和画布深度均按原始 Geo 模型像素填写。 */
enum GhostPaintingFrame {
    HORIZONTAL("horizontal", 160, 90, 128, 72, 3, .5f),
    VERTICAL("vertical", 72, 96, 54, 72, 2, -.5f);

    // 挂画中心距墙 1/32 格，背面稍离墙。厚度单独缩放，避免横画从墙上凸出太多。
    private static final float BACK = -.025f;
    private static final float DEPTH = 1f / 32;
    final ResourceLocation model, texture;
    final float width, height, openingWidth, openingHeight;
    private final float backZ, paperZ;
    private BakedGeoModel source;
    private Point[] vertices;

    GhostPaintingFrame(String orientation, int width, int height, int openingWidth, int openingHeight,
                       int backZ, float paperZ) {
        var frame = GhostAssets.asset(GhostPaintingModule.ID,"frame_" + orientation);
        model = GhostAssets.geometry(frame);
        texture = GhostAssets.texture(frame);
        this.width = width;
        this.height = height;
        this.openingWidth = openingWidth;
        this.openingHeight = openingHeight;
        this.backZ = backZ;
        this.paperZ = paperZ;
    }

    static GhostPaintingFrame forVariant(ResourceLocation id) {
        return GhostPaintingVariants.vertical(id) ? VERTICAL : HORIZONTAL;
    }

    float canvasZ() {
        return BACK + (backZ - paperZ) * DEPTH;
    }

    boolean render(PoseStack poses, MultiBufferSource buffers, int light, GhostPaintingVariant variant) {
        var baked = GeckoLibCache.getBakedModels().get(model);
        if (baked == null) return false;
        // 两种静态框各缓存一份局部顶点。资源重载后 GeckoLib 会替换模型对象。
        if (source != baked) {
            var points = new ArrayList<Point>();
            var local = new PoseStack();
            for (var bone : baked.topLevelBones()) collect(bone, local, points);
            vertices = points.toArray(Point[]::new);
            source = baked;
        }

        poses.pushPose();
        poses.translate(0, -variant.height() * .5f, BACK + backZ * DEPTH);
        // 模型的雕花与压边位于北面（-Z）。
        poses.mulPose(Axis.YP.rotationDegrees(180));
        poses.scale(variant.width() * 16 / width, variant.height() * 16 / height, 16 * DEPTH);
        var out = buffers.getBuffer(RenderType.entityCutout(texture));
        var pose = poses.last();
        for (var v : vertices) {
            out.addVertex(pose, v.position).setColor(-1).setUv(v.u, v.v)
                    .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light)
                    .setNormal(pose, v.normal.x, v.normal.y, v.normal.z);
        }
        poses.popPose();
        return true;
    }

    private record Point(Vector3f position, Vector3f normal, float u, float v) {}

    private static void collect(GeoBone bone, PoseStack poses, List<Point> points) {
        poses.pushPose();
        RenderUtil.prepMatrixForBone(poses, bone);
        for (var cube : bone.getCubes()) {
            poses.pushPose();
            RenderUtil.translateToPivotPoint(poses, cube);
            RenderUtil.rotateMatrixAroundCube(poses, cube);
            RenderUtil.translateAwayFromPivotPoint(poses, cube);
            var pose = poses.last();
            for (var quad : cube.quads()) {
                if (quad == null) continue;
                var normal = pose.normal().transform(new Vector3f(quad.normal()));
                for (var v : quad.vertices()) {
                    var pos = pose.pose().transformPosition(new Vector3f(v.position()));
                    points.add(new Point(pos, normal, v.texU(), v.texV()));
                }
            }
            poses.popPose();
        }
        for (var child : bone.getChildBones()) collect(child, poses, points);
        poses.popPose();
    }
}
