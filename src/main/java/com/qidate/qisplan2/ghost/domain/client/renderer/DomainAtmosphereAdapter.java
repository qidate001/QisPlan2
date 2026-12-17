package com.qidate.qisplan2.ghost.domain.client.renderer;

import com.qidate.qisplan2.ghost.module.domain.GhostDomainVisualEffect;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import java.io.IOException;
import java.util.Set;

/** 大气声明共享一个渲染器，同种与混合表现都不按模块重复注册绘制。 */
public final class DomainAtmosphereAdapter implements GhostDomainClientEffect<GhostDomainVisualEffect> {
    /** 注册单例，注册表会去重。 */
    @Override public void install(ResourceLocation module, GhostDomainVisualEffect effect) {
        GhostDomainRenderEffectRegistry.register(DomainAtmosphereRenderer.INSTANCE);
    }
    /** 由共享渲染器统一注册两档画质。 */
    @Override public void registerShaders(RegisterShadersEvent event, GhostDomainVisualEffect effect,
            Set<ResourceLocation> loaded) throws IOException {
        DomainAtmosphereRenderer.registerPrograms(event, loaded);
    }
}
