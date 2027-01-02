package com.qidate.qisplan2.client.renderer;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.Map;
import com.qidate.qisplan2.ghost.module.form.GhostAssets;
import com.qidate.qisplan2.ghost.module.form.GhostShape;
import com.qidate.qisplan2.ghost.module.form.GhostShapePlan;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import software.bernie.geckolib.cache.GeckoLibCache;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.util.RenderUtil;

/** 共用基岩骨架的静态姿态。宿主提供原点、朝向和光照，无需伪造实体或动画控制器。 */
public final class GhostShapeMesh {
    private GhostShapeMesh() {}

    public static boolean draw(GhostShapePlan plan, PoseStack pose, MultiBufferSource buffers, float time,
                               int light, int overlay, Matrix4f camera) {
        var body = plan.body();
        if (body.renderer().equals(GhostShape.FLAME))
            return GhostShapeRendering.billboard(plan,pose,buffers,time,light,camera);
        if (body.renderer().equals(GhostShape.HUMANOID))
            return GhostShapeRendering.mannequin(plan,pose,buffers,time,light,overlay,camera);
        if (body.renderer().equals(GhostShape.BAKED)) {
            GhostShapeRendering.pieces(plan,pose,buffers,time,light,camera);
            return true;
        }
        return draw(body.asset(),plan,pose,buffers,time,light,overlay,camera);
    }

    /** 不含子树的静态装饰只绘制网格。完整结构由 draw 递归绘制。 */
    static void held(PoseStack pose, MultiBufferSource buffers, ResourceLocation asset, int color,
                     float size, float time, int light, Matrix4f camera) {
        pose.scale(size,size,size);
        draw(asset,GhostShapePlan.EMPTY,pose,buffers,time,light,OverlayTexture.NO_OVERLAY,camera);
    }

    private static boolean draw(ResourceLocation asset, GhostShapePlan plan, PoseStack pose,
                                MultiBufferSource buffers, float time, int light, int overlay, Matrix4f camera) {
        // 每次从当前资源缓存取烘焙结果，资源包热重载不会残留已失效的骨骼。
        var model = GeckoLibCache.getBakedModels().get(GhostAssets.geometry(asset));
        if (model == null) return false;
        // 主体、插槽和子树共享缩放。广告牌的尺寸来自相机矩阵，需同步调整且不能改写兄弟节点。
        float scale = GhostMaterials.rigidScale(asset);
        if (scale != 1) {
            pose.pushPose();
            pose.scale(scale, scale, scale);
            if (camera != null) camera = new Matrix4f(camera).scale(scale);
        }
        var texture = GhostAssets.texture(asset);
        var overrides = GhostMaterials.bones(plan);
        for (var bone : model.topLevelBones()) geometry(pose,bone,buffers,texture,overrides,light,overlay);
        // 附件可能切换 RenderType，必须等主体全部写完后再画，避免复用已提交的顶点缓冲。
        if (!plan.mounts().isEmpty()) for (var bone : model.topLevelBones())
            attachments(pose,bone,plan,buffers,time,light,camera);
        if (scale != 1) pose.popPose();
        return true;
    }

    private static void rest(PoseStack pose, GeoBone bone) {
        var initial = bone.getInitialSnapshot();
        if (initial == null) {
            RenderUtil.prepMatrixForBone(pose,bone);
            return;
        }
        // 动画模型的缓存可能刚刚被另一实体使用，读取初始姿态，绝不回写共享骨骼。
        RenderUtil.translateToPivotPoint(pose,bone);
        pose.mulPose(new Quaternionf().rotationZYX(initial.getRotZ(),initial.getRotY(),initial.getRotX()));
        RenderUtil.translateAwayFromPivotPoint(pose,bone);
    }

    private static void geometry(PoseStack pose, GeoBone bone, MultiBufferSource buffers,
                                 ResourceLocation texture, Map<String,ResourceLocation> overrides, int light, int overlay) {
        pose.pushPose();
        rest(pose,bone);
        if (!bone.isHidden() && !bone.getCubes().isEmpty()) {
            var vertices = buffers.getBuffer(RenderType.entityCutoutNoCull(overrides.getOrDefault(bone.getName(),texture)));
            for (var cube : bone.getCubes()) {
                pose.pushPose();
                RenderUtil.translateToPivotPoint(pose,cube);
                RenderUtil.rotateMatrixAroundCube(pose,cube);
                RenderUtil.translateAwayFromPivotPoint(pose,cube);
                var matrix = pose.last();
                var normal = new Vector3f();
                for (var quad : cube.quads()) {
                    if (quad == null) continue;
                    matrix.normal().transform(normal.set(quad.normal()));
                    RenderUtil.fixInvertedFlatCube(cube,normal);
                    for (var vertex : quad.vertices()) {
                        var v = vertex.position();
                        vertices.addVertex(matrix.pose(),v.x(),v.y(),v.z()).setColor(0xffffffff)
                                .setUv(vertex.texU(),vertex.texV()).setOverlay(overlay).setLight(light)
                                .setNormal(normal.x,normal.y,normal.z);
                    }
                }
                pose.popPose();
            }
        }
        if (!bone.isHidingChildren()) for (var child : bone.getChildBones())
            geometry(pose,child,buffers,texture,overrides,light,overlay);
        pose.popPose();
    }

    private static void attachments(PoseStack pose, GeoBone bone, GhostShapePlan plan,
                                    MultiBufferSource buffers, float time, int light, Matrix4f camera) {
        pose.pushPose();
        rest(pose,bone);
        if (!bone.isHidden()) GhostShapeRendering.mounts(plan,bone.getName(),pose,buffers,time,light,camera);
        if (!bone.isHidingChildren()) for (var child : bone.getChildBones())
            attachments(pose,child,plan,buffers,time,light,camera);
        pose.popPose();
    }
}
