package com.qidate.qisplan2.ghost.domain.client.renderer;

import com.qidate.qisplan2.ghost.module.domain.DimensionVisual;
import com.qidate.qisplan2.ghost.domain.client.ClientGhostDomain;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import java.io.IOException;
import java.util.Set;
import org.joml.Matrix4f;

/** 维度级常驻视觉共用屏幕颜色和深度快照，不制造假的鬼域参与对抗。 */
public final class DimensionVisualAdapter implements GhostDomainClientEffect<DimensionVisual> {
    @Override public void install(ResourceLocation module,DimensionVisual effect){
        GhostDomainRenderEffectRegistry.register(new Pass(effect));
    }
    @Override public void registerShaders(RegisterShadersEvent event,DimensionVisual effect,Set<ResourceLocation> loaded) throws IOException{
        if(loaded.add(effect.shader()))event.registerShader(new ShaderInstance(event.getResourceProvider(),effect.shader(),
                DefaultVertexFormat.POSITION),shader->GhostDomainShaderRegistry.register(effect.shader(),shader));
    }
    private record Pass(DimensionVisual effect) implements GhostDomainRenderEffect {
        public ResourceLocation shaderId(){return effect.shader();}
        public boolean shouldRender(Minecraft mc){return mc.level!=null && mc.level.dimension().location().equals(effect.dimension());}
        public boolean useIsolationStencil(){return false;}
        public void setupUniforms(ShaderInstance shader,Minecraft mc,ClientGhostDomain domain){}
        public boolean renderBatch(ShaderInstance shader,Minecraft mc){
            GhostDomainRenderPipeline.setupShader(shader);
            shader.safeGetUniform("Time").set((mc.level.getGameTime()%24000)/20F);
            shader.safeGetUniform("InverseProjection").set(new Matrix4f(RenderSystem.getProjectionMatrix()).invert());
            shader.safeGetUniform("InverseView").set(new Matrix4f(GhostDomainMatrices.getModelViewMatrix()).invert());
            var camera=mc.gameRenderer.getMainCamera().getPosition();
            shader.safeGetUniform("CameraPos").set((float)camera.x,(float)camera.y,(float)camera.z);
            GhostDomainRenderPipeline.drawFullscreenQuad();
            return true;
        }
    }
}
