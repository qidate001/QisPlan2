package com.qidate.qisplan2.ghost.domain.client.renderer;

import com.google.gson.JsonParser;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.qidate.qisplan2.ghost.module.GhostModuleRegistry;
import com.qidate.qisplan2.ghost.module.domain.GhostDomainVisualEffect;
import com.qidate.qisplan2.ghost.module.domain.GhostDomainVisualEffect.Fragment;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceProvider;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/** 只在资源重载时组合程序。所有实例交由原版管理生命周期，不在绘制线程临时编译。 */
final class DomainShaderPrograms {
    private final Map<Integer,ResourceLocation> variants=new HashMap<>();
    final DomainShaderLayout layout;
    private final ResourceLocation id;

    /** 两档画质各有一个通用程序；普通档另缓存有限个常用组合，避免组合数指数增长。 */
    DomainShaderPrograms(RegisterShadersEvent event,ResourceLocation id,boolean lite) throws IOException {
        this.id=id;
        var effects=new ArrayList<GhostDomainVisualEffect>();
        for(var module:GhostModuleRegistry.getAll())module.domainDefinition().ifPresent(domain->{
            for(var effect:domain.effects())if(effect instanceof GhostDomainVisualEffect visual)
                effects.add(lite?visual.lightweight():visual);
        });
        layout=new DomainShaderLayout(effects);
        var provider=event.getResourceProvider();
        String template=read(provider,id.withPath("shaders/core/"+id.getPath()+".fsh"));
        String pipeline=read(provider,id.withPath("shaders/include/domain_pipeline.glsl"));
        register(event,id,template,pipeline,layout.fragments());
        if(lite || layout.fragments().size()<2)return;
        for(var entry:layout.variants().entrySet()){
            var variant=id.withSuffix("_variant_"+entry.getKey());
            register(event,variant,template,pipeline,entry.getValue());
            variants.put(entry.getKey(),variant);
        }
    }

    /** 从当前资源包读取模板，支持资源重载和资源包替换。 */
    private static String read(ResourceProvider provider,ResourceLocation path) throws IOException {
        try(var stream=provider.getResourceOrThrow(path).open()){
            return new String(stream.readAllBytes(),StandardCharsets.UTF_8);
        }
    }

    /** 仅虚拟化本程序的片元和描述文件，顶点及所有导入继续走原版资源提供器。 */
    private void register(RegisterShadersEvent event,ResourceLocation program,String template,
                          String pipeline,Set<Fragment> parts) throws IOException {
        var provider=event.getResourceProvider();
        String base="shaders/core/"+id.getPath();
        String target="shaders/core/"+program.getPath();
        var json=id.withPath(base+".json");
        var metadata=JsonParser.parseString(read(provider,json)).getAsJsonObject();
        metadata.addProperty("fragment",program.toString());
        var pack=provider.getResourceOrThrow(json).source();
        var files=Map.of(id.withPath(target+".json"),metadata.toString().getBytes(StandardCharsets.UTF_8),
                id.withPath(target+".fsh"),layout.compose(template,pipeline,parts).getBytes(StandardCharsets.UTF_8));
        ResourceProvider generated=path->{
            var bytes=files.get(path);
            return bytes==null?provider.getResource(path):Optional.of(new Resource(pack,()->new ByteArrayInputStream(bytes)));
        };
        event.registerShader(new ShaderInstance(generated,program,DefaultVertexFormat.POSITION),
                shader->GhostDomainShaderRegistry.register(program,shader));
    }

    /** 以整批实际启用的参数列选择程序；混合空间共享通用程序，不按效果重复绘制。 */
    ShaderInstance select(float[] data,int first,int limit,ShaderInstance fallback){
        if(variants.isEmpty())return fallback;
        var key=variants.get(layout.batchKey(data,first,limit));
        var shader=key==null?null:GhostDomainShaderRegistry.get(key);
        return shader==null?fallback:shader;
    }
}
