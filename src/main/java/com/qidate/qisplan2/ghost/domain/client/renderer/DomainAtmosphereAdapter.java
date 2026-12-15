package com.qidate.qisplan2.ghost.domain.client.renderer;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.qidate.qisplan2.ghost.module.domain.GhostDomainAtmosphere;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import java.io.IOException;
import java.util.Set;

/** 大气声明共享一个渲染器，同种与混合表现都不按模块重复注册绘制。 */
public final class DomainAtmosphereAdapter implements GhostDomainClientEffect<GhostDomainAtmosphere> {
    /** 注册单例，注册表会去重。 */
    @Override public void install(ResourceLocation module, GhostDomainAtmosphere effect) {
        GhostDomainRenderEffectRegistry.register(DomainAtmosphereRenderer.INSTANCE);
    }
    /** 资源重载时只编译一次通用着色器。 */
    @Override public void registerShaders(RegisterShadersEvent event, GhostDomainAtmosphere effect,
            Set<ResourceLocation> loaded) throws IOException {
        var id = DomainAtmosphereRenderer.ID;
        if (loaded.add(id)) event.registerShader(new ShaderInstance(event.getResourceProvider(), DomainAtmosphereRenderer.programId(), DefaultVertexFormat.POSITION),
                shader -> GhostDomainShaderRegistry.register(id, shader));
    }
}
