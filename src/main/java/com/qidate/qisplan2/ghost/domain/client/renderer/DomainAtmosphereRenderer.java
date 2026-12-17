package com.qidate.qisplan2.ghost.domain.client.renderer;

import com.mojang.blaze3d.systems.RenderSystem;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import java.io.IOException;
import java.util.Set;
import com.qidate.qisplan2.ghost.domain.client.ClientGhostDomain;
import com.qidate.qisplan2.ghost.domain.client.DomainRenderQuality;
import com.qidate.qisplan2.ghost.domain.client.ClientGhostDomainManager;
import com.qidate.qisplan2.ghost.isolation.client.ClientGhostIsolationManager;
import com.qidate.qisplan2.ghost.isolation.client.GhostIsolationRegionTarget;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.system.MemoryUtil;
import java.util.Arrays;

/**
 * 模块视觉片段的批量后处理。每批最多 32 个空间，融合组件只占一个空间槽。
 * 32 是 GPU 临时数组的批大小，不是鬼域数量上限；更多空间自动分批。
 * 保存的是光学参数与 GPU 存储，不缓存随摄像机、深度、时间改变的最终画面。
 */
public final class DomainAtmosphereRenderer implements GhostDomainRenderEffect {
    public static final DomainAtmosphereRenderer INSTANCE = new DomainAtmosphereRenderer();
    public static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath("qisplan2", "domain_atmosphere");
    private static final ResourceLocation LITE_ID = ID.withPath("domain_atmosphere_lite");

    /** 两种程序各注册一次，切换画质时无需重新编译或重载资源。 */
    static void registerPrograms(RegisterShadersEvent event, Set<ResourceLocation> loaded) throws IOException {
        if(loaded.add(ID))INSTANCE.normal=new DomainShaderPrograms(event,ID,false);
        if(loaded.add(LITE_ID))INSTANCE.simple=new DomainShaderPrograms(event,LITE_ID,true);
    }

    private DomainShaderPrograms normal,simple;
    private int uploadedWidth;
    private static final int BATCH_SIZE = 32;
    private int texture;
    private float[] uploaded = new float[0];
    private float[] staging = new float[0];
    private DomainAtmosphereRenderer() {}

    /** 共享着色器资源。 */
    @Override public ResourceLocation shaderId() { return DomainRenderQuality.full() ? ID : LITE_ID; }
    /** 没有当前维度的可见大气时跳过整批颜色复制。 */
    @Override public boolean shouldRender(Minecraft minecraft) {
        if (minecraft.level == null || !DomainRenderQuality.atmosphere()) return false;
        for (var domain : ClientGhostDomainManager.getDomains()) {
            if (!domain.getDimension().equals(minecraft.level.dimension().location())
                    || domain.getRenderRadius() <= 0 || domain.visibility() <= 0) continue;
            if (!domain.visuals(!DomainRenderQuality.full()).isEmpty()) return true;
        }
        return false;
    }
    /** 隔绝空间由共享身份纹理处理。 */
    @Override public boolean useIsolationStencil() { return false; }
    /** 本效果通过合批入口设置参数，不进入逐域路径。 */
    @Override public void setupUniforms(ShaderInstance shader, Minecraft minecraft, ClientGhostDomain domain) {}

    /** 合成参数、上传变化的数据并绘制；每批只复制一次屏幕颜色。 */
    @Override public boolean renderBatch(ShaderInstance fallback, Minecraft minecraft) {
        var ids = GhostDomainConflictTextures.domainIds();
        if (ids.isEmpty() || minecraft.level == null) return true;
        boolean lite=!DomainRenderQuality.full();
        var programs=lite?simple:normal;
        var layout=programs.layout;
        int stride=4*layout.width();
        if (staging.length != ids.size() * stride) staging = new float[ids.size() * stride];
        Arrays.fill(staging, 0);
        for (int i = 0; i < ids.size(); i++) {
            var domain = ClientGhostDomainManager.get(ids.get(i));
            if (domain == null || !domain.getDimension().equals(minecraft.level.dimension().location())
                    || domain.visuals(lite).isEmpty()) continue;
            // 保留隐藏域的几何槽位和对抗关系，只跳过它自己的光学贡献。
            float visibility=domain.visibility();
            if(visibility<=0)continue;
            var palette=domain.palette();
            int offset=i*stride;
            staging[offset]=palette.red(); staging[offset+1]=palette.green(); staging[offset+2]=palette.blue();
            var region=domain.getSourceRegionUUID();
            staging[offset+3]=region==null ? 0 : (ClientGhostIsolationManager.getRegionIndex(region)+1)/256F;
            staging[offset+4]=visibility;
            for(var effect:domain.visuals(lite))
                layout.merge(staging,offset,effect,domain.getLayer(),domain.getStrength());
        }
        upload(layout.width());
        // 矩阵求逆每帧仅在 CPU 做一次，不再让每个像素、每个域重复求逆。
        var inverseProjection=new Matrix4f(RenderSystem.getProjectionMatrix()).invert();
        var inverseView=new Matrix4f(GhostDomainMatrices.getModelViewMatrix()).invert();
        var camera=minecraft.gameRenderer.getMainCamera().getPosition();
        for (int offset=0; offset<ids.size(); offset+=BATCH_SIZE) {
            boolean active=false;
            for (int i=offset; i<Math.min(ids.size(),offset+BATCH_SIZE); i++)
                if (staging[i*stride+5]>0) { active=true; break; }
            if (!active) continue;
            var shader=programs.select(staging,offset,Math.min(ids.size(),offset+BATCH_SIZE),fallback);
            GhostDomainRenderPipeline.setupShader(shader);
            GhostDomainConflictTextures.bind(shader, ids.get(0));
            shader.setSampler("AtmosphereData", texture);
            shader.setSampler("RegionIdentity", GhostIsolationRegionTarget.get().getColorTextureId());
            shader.safeGetUniform("InverseProjection").set(inverseProjection);
            shader.safeGetUniform("InverseView").set(inverseView);
            shader.safeGetUniform("CameraPos").set((float)camera.x,(float)camera.y,(float)camera.z);
            shader.safeGetUniform("Time").set((minecraft.level.getGameTime()%24000)/20F);
            shader.safeGetUniform("BatchOffset").set(offset);
            shader.safeGetUniform("BatchCount").set(Math.min(BATCH_SIZE, ids.size()-offset));
            GhostDomainRenderPipeline.drawFullscreenQuad();
        }
        return true;
    }

    /** 参数未变则零上传；尺寸未变则复用显存。保存绑定，避免污染其他渲染器。 */
    private void upload(int width) {
        if (texture!=0 && uploadedWidth==width && Arrays.equals(uploaded,staging)) return;
        int active=GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
        RenderSystem.activeTexture(GL13.GL_TEXTURE0);
        int previous=GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        var buffer=MemoryUtil.memAllocFloat(staging.length);
        try {
            if (texture==0) texture=GL11.glGenTextures();
            RenderSystem.bindTexture(texture);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D,GL11.GL_TEXTURE_MIN_FILTER,GL11.GL_NEAREST);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D,GL11.GL_TEXTURE_MAG_FILTER,GL11.GL_NEAREST);
            buffer.put(staging).flip();
            GhostTextureUpload.rgba32f(width,staging.length/(4*width),buffer,
                    uploadedWidth!=width || uploaded.length!=staging.length);
            uploadedWidth=width;
            uploaded=staging.clone();
        } finally {
            MemoryUtil.memFree(buffer);
            RenderSystem.bindTexture(previous); RenderSystem.activeTexture(active);
        }
    }
    /** 退出世界释放显存与组合缓存；新世界不会复用旧空间序号。 */
    public void clear() {
        uploadedWidth=0;
        if (texture!=0) RenderSystem.deleteTexture(texture);
        texture=0; uploaded=new float[0]; staging=new float[0];
    }
}
