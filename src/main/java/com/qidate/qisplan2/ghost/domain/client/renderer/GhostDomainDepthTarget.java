package com.qidate.qisplan2.ghost.domain.client.renderer;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import net.minecraft.client.Minecraft;

/** 每帧选取一份可安全采样的世界深度。仅负责销毁本类分配的副本。 */
public final class GhostDomainDepthTarget {
    private static TextureTarget copy;
    private static int textureId = -1;

    private GhostDomainDepthTarget() {}

    /**
     * 极佳画质在透明合成的最后一步清空主目标并回写颜色，此时主深度已丢失。
     * 原版在绘制透明地形前将实体和不透明地形的深度复制到 translucent，
     * 合成阶段只读取它，因此可以直接复用，且不会读写同一个附件。
     */
    public static void prepare(RenderTarget main, RenderTarget translucent) {
        if (translucent != null && translucent != main && translucent.useDepth
                && translucent.width == main.width && translucent.height == main.height
                && translucent.getDepthTextureId() > 0
                && translucent.getDepthTextureId() != main.getDepthTextureId()) {
            textureId = translucent.getDepthTextureId();
            return;
        }

        // 流畅、普通画质直接绘制到主目标，先复制深度，避免帧缓冲读写反馈。
        boolean stencil = main.isStencilEnabled();
        try {
            if (copy == null || copy.width != main.width || copy.height != main.height
                    || copy.isStencilEnabled() != stencil) {
                destroy();
                copy = new TextureTarget(main.width, main.height, true, Minecraft.ON_OSX);
                if (stencil) copy.enableStencil();
            }
            copy.copyDepthFrom(main);
            textureId = copy.getDepthTextureId();
        } finally {
            main.bindWrite(true);
        }
    }

    public static int textureId() {
        return textureId;
    }

    public static void destroy() {
        textureId = -1;
        if (copy != null) {
            copy.destroyBuffers();
            copy = null;
        }
    }
}
