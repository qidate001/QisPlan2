package com.qidate.qisplan2.ghost.domain.client.renderer;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.qidate.qisplan2.QisPlan2;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;

public final class GhostDomainRenderPipeline {

    private GhostDomainRenderPipeline() {}

    /**
     * 执行一个完整的鬼域后处理效果。
     *
     * <p>
     * 该方法包含完整流程：
     * 判断 → Shader → 深度准备 → Shader 配置 → 绘制。
     * </p>
     */
    public static void render(GhostDomainRenderEffect effect) {
        Minecraft minecraft = Minecraft.getInstance();

        if (minecraft.level == null)
            return;

        /*
         * ========================================================
         * 判断当前效果是否需要渲染
         * ========================================================
         */

        if (!effect.shouldRender(minecraft))
            return;


        /*
         * ========================================================
         * 准备深度
         * ========================================================
         */

        prepareDepth();

        /*
         * ========================================================
         * 执行已经准备好深度的后处理
         * ========================================================
         */

        renderPrepared(effect, minecraft);
    }

    /**
     * 执行一个已经完成深度准备的鬼域后处理效果。
     *
     * <p>
     * 调用此方法之前，调用者必须已经执行：
     * {@link #prepareDepth()}
     * </p>
     *
     * <p>
     * 该方法不会再次复制深度。
     * </p>
     */
    public static void renderPrepared(GhostDomainRenderEffect effect, Minecraft minecraft) {

        /*
         * ========================================================
         * 判断当前效果是否需要渲染
         * ========================================================
         */

        if (!effect.shouldRender(minecraft))
            return;

        /*
         * ========================================================
         * 获取 Shader
         * ========================================================
         */

        var shaderId = effect.shaderId();

        if (!GhostDomainShaderRegistry.isRegistered(shaderId))
            return;


        ShaderInstance shader = GhostDomainShaderRegistry.get(shaderId);
        if (effect.renderBatch(shader, minecraft)) return;

        /*
         * ========================================================
         * 获取当前 Effect 对应的所有 GhostDomain。
         * ========================================================
         */

        for (var domain : effect.getDomains(minecraft)) {

            /*
             * ====================================================
             * 配置当前 Shader 的公共输入。
             * ====================================================
             */

            setupShader(shader);

            /*
             * 专属纹理由效果自行绑定，管线不识别具体效果或 sampler 名称。
             */
            effect.setupSamplers(shader, minecraft, domain);

            /*
             * ====================================================
             * 配置当前 GhostDomain 专属 Uniform。
             * ====================================================
             */

            effect.setupUniforms(shader, minecraft, domain);

            /*
             * ====================================================
             * 绘制当前 GhostDomain。
             *
             * 每一个 Domain 都必须独立绘制一次。
             * ====================================================
             */

            drawFullscreenQuad();
        }
    }

    /**
     * 绘制一个覆盖整个屏幕的 Quad。
     */
    public static void drawFullscreenQuad() {

        Minecraft minecraft = Minecraft.getInstance();

        var mainTarget = minecraft.getMainRenderTarget();

        /*
         * 后处理不需要深度测试。
         */
        RenderSystem.disableDepthTest();

        /*
         * 后处理不会向深度缓冲写入内容。
         */
        RenderSystem.depthMask(false);

        /*
         * 确保当前 viewport 对应主渲染目标。
         */
        RenderSystem.viewport(0, 0, mainTarget.width, mainTarget.height);

        Tesselator tesselator =
                Tesselator.getInstance();

        BufferBuilder buffer =
                tesselator.begin(
                        VertexFormat.Mode.QUADS,
                        DefaultVertexFormat.POSITION
                );

        buffer.addVertex(-1.0F, 1.0F, 0.0F);
        buffer.addVertex(-1.0F, -1.0F, 0.0F);
        buffer.addVertex(1.0F, -1.0F, 0.0F);
        buffer.addVertex(1.0F, 1.0F, 0.0F);

        BufferUploader.drawWithShader(buffer.buildOrThrow());

        /*
         * 恢复后续世界/第一人称渲染需要的状态。
         */
        RenderSystem.depthMask(true);
        RenderSystem.enableDepthTest();

        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
    }



    /** 颜色使用合成后的主目标，深度来自当前画质保留的世界几何。 */
    public static void prepareDepth() {
        Minecraft minecraft = Minecraft.getInstance();
        GhostDomainDepthTarget.prepare(minecraft.getMainRenderTarget(), minecraft.levelRenderer.getTranslucentTarget());
    }

    /**
     * 准备指定 Shader 的后处理输入。
     *
     * <p>
     * DiffuseSampler 使用本次绘制前复制的独立颜色纹理。
     * 每个 Domain 都重新捕获颜色，使后续叠加读取上一遍结果而不读写同一附件。
     * MainDepthSampler 使用独立于主目标的世界深度纹理。
     * </p>
     */
    public static void setupShader(ShaderInstance shader) {

        Minecraft minecraft =
                Minecraft.getInstance();

        var mainTarget =
                minecraft.getMainRenderTarget();

        /*
         * 设置当前后处理 Shader。
         */
        RenderSystem.setShader(() -> shader);

        /*
         * 本次绘制的只读颜色快照；不可直接采样正在写入的主颜色附件。
         */
        shader.setSampler("DiffuseSampler", GhostDomainColorTarget.capture(mainTarget));

        /*
         * 安全的深度副本。
         *
         * 绝对不能直接使用 mainTarget 的 Depth Attachment，
         * 否则会再次触发 Framebuffer Feedback。
         */
        shader.setSampler("MainDepthSampler", GhostDomainDepthTarget.textureId());
    }
}