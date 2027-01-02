package com.qidate.qisplan2.client.renderer;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.model.geom.EntityModelSet;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.geom.ModelPart;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.qidate.qisplan2.ghost.module.form.GhostShape;
import com.qidate.qisplan2.ghost.module.form.GhostShapePlan;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.joml.Matrix4f;

import java.util.HashMap;
import java.util.Map;

/** 只在客户端注册表现适配器。自定义效果可选择自己的 RenderType 和着色器，无法读取宿主。 */
public final class GhostShapeRendering {
    private GhostShapeRendering() {}

    @FunctionalInterface
    public interface Effect {
        void draw(PoseStack pose, MultiBufferSource buffers, ResourceLocation asset, int color,
                  float size, float time, int light, Matrix4f camera);
    }

    /** 特殊主体只获取这一帧需要的展示数据，id 供客户端纹理缓存寻址。 */
    public record BodyPose(int id, com.qidate.qisplan2.entity.GhostWallMount.Layout wall, float yaw, float time) {}
    @FunctionalInterface public interface BodyRenderer {
        void draw(BodyPose frame, GhostShapePlan plan, PoseStack poses, MultiBufferSource buffers, int light);
    }
    private static final Map<ResourceLocation, BodyRenderer> BODIES = new HashMap<>();
    public static void registerBody(ResourceLocation key, BodyRenderer renderer) {
        if (BODIES.putIfAbsent(key,renderer) != null) throw new IllegalArgumentException("Duplicate body "+key);
    }
    public static BodyRenderer bodyRenderer(ResourceLocation key) { return BODIES.get(key); }

    private static final ItemStack MODEL_STACK = new ItemStack(Items.PAPER);
    private static final Map<ResourceLocation, Effect> EFFECTS = new HashMap<>();
    static {
        registerBody(GhostShape.PICTURE,com.qidate.qisplan2.entity.painting.GhostPaintingRenderer::shape);
        register(GhostShape.FLAME,GhostShapeRendering::flame);
        register(GhostShape.ITEM,GhostShapeRendering::item);
        register(GhostShape.BAKED,GhostShapeRendering::baked);
        register(GhostShape.GARMENT,GhostShapeRendering::garment);
        register(GhostShape.RIGID,GhostShapeMesh::held);
    }

    public static void register(ResourceLocation renderer, Effect effect) {
        if (EFFECTS.putIfAbsent(renderer,effect)!=null) throw new IllegalArgumentException("Duplicate effect "+renderer);
    }

    /** 保留入场时的相机坐标系，火舌只跟随变换后的骨骼位置，不随手腕翻面。 */
    public static Matrix4f camera(Matrix4f base) {
        return new Matrix4f(base).rotate(Minecraft.getInstance().getEntityRenderDispatcher().cameraOrientation());
    }

    public static boolean body(GhostShapePlan plan, PoseStack pose, MultiBufferSource buffers, float time, int light) {
        return billboard(plan,pose,buffers,time,light,null);
    }

    /** 静态媒介已经提供了展示矩阵，不能再把背包视角旋转成世界视角。 */
    static boolean billboard(GhostShapePlan plan, PoseStack pose, MultiBufferSource buffers, float time,
                             int light, Matrix4f displayCamera) {
        var body = plan.body();
        var effect = EFFECTS.get(body.renderer());
        if (effect == null) return false;
        var camera = displayCamera == null ? camera(pose.last().pose()) : displayCamera;
        pose.pushPose();
        pose.translate(0,.86,0);
        effect.draw(pose,buffers,body.asset(),body.color(),23,time,light,camera);
        pose.popPose();
        pose.pushPose();
        if (displayCamera == null) pose.mulPose(Minecraft.getInstance().getEntityRenderDispatcher().cameraOrientation());
        mounts(plan,"root",pose,buffers,time,light,camera);
        pose.popPose();
        return true;
    }

    public static void humanoid(GhostShapePlan plan, HumanoidModel<?> model, PoseStack pose,
                                MultiBufferSource buffers, float time, int light, Matrix4f camera) {
        for (var bone:plan.mounts().keySet()) {
            var part=switch (bone) {
                case "head" -> model.head;
                case "body" -> model.body;
                case "left_arm" -> model.leftArm;
                case "right_arm" -> model.rightArm;
                case "left_leg" -> model.leftLeg;
                case "right_leg" -> model.rightLeg;
                default -> null;
            };
            if (part==null) continue;
            pose.pushPose();
            part.translateAndRotate(pose);
            pose.scale(-1,-1,1);
            mounts(plan,bone,pose,buffers,time,light,camera);
            pose.popPose();
        }
    }

    public static void mounts(GhostShapePlan plan, String bone, PoseStack pose, MultiBufferSource buffers,
                       float time, int light, Matrix4f camera) {
        mounts(plan,bone,pose,buffers,time,light,camera,1,1);
    }

    public static void mounts(GhostShapePlan plan, String bone, PoseStack pose, MultiBufferSource buffers,
                              float time, int light, Matrix4f camera, float spacingX, float spacingY) {
        var list=plan.mounts().get(bone);
        if (list==null) return;
        var offset=GhostMaterials.offset(plan,bone);
        for (var mount:list) {
            var point=mount.socket();
            pose.pushPose();
            if (offset!=null) pose.translate(offset.x()/16,offset.y()/16,offset.z()/16);
            pose.translate(point.x()*spacingX/16,point.y()*spacingY/16,point.z()/16);
            if (mount.child()!=null) {
                // 挂点给出父坐标，握点与承托点属于子坐标。广告牌沿用相机朝向，尺寸随子树缩放。
                float scale=point.size();
                pose.scale(scale,scale,scale);
                pose.translate(0,-mount.part().pivotY()/16,-mount.part().pivotZ()/16);
                GhostShapeMesh.draw(mount.child(),pose,buffers,time,light,OverlayTexture.NO_OVERLAY,
                        new Matrix4f(camera).scale(scale));
            } else {
                var effect=EFFECTS.get(mount.part().renderer());
                pose.translate(0,-mount.part().pivotY()*point.size()/16,0);
                if (effect!=null) effect.draw(pose,buffers,mount.asset(),mount.part().color(),point.size(),
                        time+point.x()+Math.floorMod(bone.hashCode()*31,97)*.37f,light,camera);
            }
            pose.popPose();
        }
    }

    /** 通用物品没有独立的 ArmorItem 类型，穿戴时按胸甲槽同步人形姿态。 */
    private static HumanoidModel<?> worn;
    public static void worn(HumanoidModel<?> source,PoseStack pose,MultiBufferSource buffers,int light,ResourceLocation texture) {
        if (worn==null) return;
        worn.setAllVisible(false);
        worn.body.visible=worn.leftArm.visible=worn.rightArm.visible=true;
        worn.body.copyFrom(source.body);
        worn.leftArm.copyFrom(source.leftArm);
        worn.rightArm.copyFrom(source.rightArm);
        worn.young=source.young;
        worn.renderToBuffer(pose,buffers.getBuffer(RenderType.armorCutoutNoCull(texture)),light,OverlayTexture.NO_OVERLAY);
    }
    private static ModelPart garment;
    private static HumanoidModel<?> mannequin;

    /** 静态宿主也能选择人形主体。单独烘焙，避免复用实体上一次行走的姿态。 */
    static boolean mannequin(GhostShapePlan plan, PoseStack pose, MultiBufferSource buffers,
                              float time, int light, int overlay, Matrix4f camera) {
        if (mannequin==null) return false;
        pose.pushPose();
        pose.scale(-1,-1,1);
        pose.translate(0,-1.5,0);
        mannequin.renderToBuffer(pose,buffers.getBuffer(RenderType.entityCutoutNoCull(plan.body().asset())),light,overlay);
        humanoid(plan,mannequin,pose,buffers,time,light,camera);
        pose.popPose();
        return true;
    }

    /** 在模型重载时重新取得胸甲片。寿衣使用原版胸甲 UV，形态只提供肩线高度。 */
    static void bakeGarment(EntityModelSet models) {
        worn = new HumanoidModel<>(models.bakeLayer(ModelLayers.PLAYER_OUTER_ARMOR));
        mannequin = new HumanoidModel<>(models.bakeLayer(ModelLayers.PLAYER));
        garment = models.bakeLayer(ModelLayers.PLAYER_OUTER_ARMOR).getChild("body");
    }

    private static void garment(PoseStack pose, MultiBufferSource buffers, ResourceLocation asset, int color,
                                float size, float time, int light, Matrix4f camera) {
        if (garment == null) return;
        pose.scale(-size,-size,size);
        garment.render(pose,buffers.getBuffer(RenderType.entityCutoutNoCull(asset)),light,OverlayTexture.NO_OVERLAY);
    }

    /** 只在原点变换一次，附件相对于整件结构，不能随最后一片一起偏移。 */
    static void pieces(GhostShapePlan plan, PoseStack pose, MultiBufferSource buffers, float time,
                       int light, Matrix4f camera) {
        for (var piece : plan.body().pieces()) {
            pose.pushPose();
            pose.translate(piece.x()/16,piece.y()/16,piece.z()/16);
            pose.mulPose(Axis.YP.rotationDegrees(piece.yaw()));
            baked(pose,buffers,piece.asset(),-1,1,time,light,camera);
            pose.popPose();
        }
        mounts(plan,"root",pose,buffers,time,light,camera);
    }

    private static void baked(PoseStack pose, MultiBufferSource buffers, ResourceLocation asset, int color,
                              float size, float time, int light, Matrix4f camera) {
        renderModel(pose,buffers,asset,size,light,ItemDisplayContext.NONE);
    }

    private static void item(PoseStack pose, MultiBufferSource buffers, ResourceLocation asset, int color,
                             float size, float time, int light, Matrix4f camera) {
        renderModel(pose,buffers,asset,size,light,ItemDisplayContext.FIXED);
    }

    private static void renderModel(PoseStack pose, MultiBufferSource buffers, ResourceLocation asset,
                                    float size, int light, ItemDisplayContext context) {
        var mc=Minecraft.getInstance();
        var model=mc.getModelManager().getModel(ModelResourceLocation.standalone(asset));
        pose.scale(size,size,size);
        mc.getItemRenderer().render(MODEL_STACK,context,false,pose,buffers,
                light,OverlayTexture.NO_OVERLAY,model);
    }

    /** 复用鬼域火焰贴图。几层全亮火舌按时间错峰升起，保留深度遮挡，不改世界光照。 */
    private static void flame(PoseStack pose, MultiBufferSource buffers, ResourceLocation asset, int color,
                              float size, float time, int light, Matrix4f camera) {
        var anchor=pose.last().pose();
        var matrix=new Matrix4f(camera).setTranslation(anchor.m30(),anchor.m31(),anchor.m32()).scale(size/16);
        var v=buffers.getBuffer(RenderType.entityTranslucentEmissive(asset));
        int core=0xff000000 | color;
        quad(v,matrix,0,-.49f,0,.94f,.91f+(float)Math.sin(time*.31)*.06f,core);
        for (int i=0;i<6;i++) {
            float phase=time*.054f+i/6f;
            float t=phase-(float)Math.floor(phase);
            float x=(float)Math.sin(i*2.4+time*.16)*(.15f-.07f*t);
            float y=-.44f+t*.87f;
            int alpha=(int)(210*Math.sin(t*Math.PI));
            quad(v,matrix,x,y,.006f*(i+1),.64f-.31f*t,.60f-.23f*t,alpha<<24 | color);
        }
        quad(v,matrix,0,-.46f,.05f,.49f,.53f,0xdfffffff);
    }

    private static void quad(VertexConsumer v, Matrix4f m, float x, float y, float z, float w, float h, int color) {
        vertex(v,m,x-w/2,y,z,0,1,color);
        vertex(v,m,x+w/2,y,z,1,1,color);
        vertex(v,m,x+w/2,y+h,z,1,0,color);
        vertex(v,m,x-w/2,y+h,z,0,0,color);
    }
    private static void vertex(VertexConsumer v, Matrix4f m, float x, float y, float z, float u, float t, int color) {
        v.addVertex(m,x,y,z).setColor(color).setUv(u,t).setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(LightTexture.FULL_BRIGHT).setNormal(0,1,0);
    }
}
