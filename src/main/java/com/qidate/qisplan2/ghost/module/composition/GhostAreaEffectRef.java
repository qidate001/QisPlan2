package com.qidate.qisplan2.ghost.module.composition;

import com.qidate.qisplan2.ghost.module.GhostModuleRegistry;
import com.qidate.qisplan2.ghost.module.domain.GhostDomainEffect;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.network.RegistryFriendlyByteBuf;
import java.util.*;

/** 网络仅传有效能力声明的引用，不传子模块 customData；视觉适配器复用原声明。 */
public record GhostAreaEffectRef(ResourceLocation module,ResourceLocation ability) {
    /** 服务端和客户端使用同一声明，未知效果引用安全忽略。 */
    public List<GhostDomainEffect> effects(){
        var definition=GhostModuleRegistry.get(module);if(definition==null)return List.of();
        return definition.getAbilities().stream().filter(a->a.getId().equals(ability)&&a.areaBinding()!=null)
            .findFirst().map(a->a.areaBinding().effects()).orElse(List.of());
    }
    public static void write(RegistryFriendlyByteBuf buf,List<GhostAreaEffectRef> refs){
        if(refs.size()>256)throw new IllegalArgumentException("Too many area effects");
        buf.writeVarInt(refs.size());for(var ref:refs){buf.writeResourceLocation(ref.module);buf.writeResourceLocation(ref.ability);}
    }
    public static List<GhostAreaEffectRef> read(RegistryFriendlyByteBuf buf){
        int count=buf.readVarInt();if(count<0||count>256)throw new IllegalArgumentException("Invalid area effect count");
        var result=new ArrayList<GhostAreaEffectRef>();for(int i=0;i<count;i++)result.add(new GhostAreaEffectRef(buf.readResourceLocation(),buf.readResourceLocation()));return List.copyOf(result);
    }
}
