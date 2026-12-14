package com.qidate.qisplan2.ghost.module.composition;

import com.qidate.qisplan2.ghost.module.GhostModuleRegistry;
import com.qidate.qisplan2.ghost.module.domain.GhostDomainEffect;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.network.RegistryFriendlyByteBuf;
import java.util.*;

/** 网络仅传有效鬼域组件的定义引用，不传主实例的业务 customData；视觉适配器复用原声明。 */
public record GhostAreaEffectRef(ResourceLocation module,int maxLayer) {
    /** 非分层空间及旧调用不裁剪效果；运行时由服务端明确提供层上限。 */
    public GhostAreaEffectRef(ResourceLocation module){this(module,10);}
    public GhostAreaEffectRef {if(maxLayer<1 || maxLayer>10)throw new IllegalArgumentException("Invalid component layer");}
    /** 现实层接触按最外层处理，进入更深层后退出该组成的作用范围。 */
    public boolean activeAt(int layer){return Math.max(1,layer)<=maxLayer;}
    public List<GhostDomainEffect> effectsAt(int layer){return activeAt(layer)?effects():List.of();}
    /** 服务端和客户端使用同一声明，未知效果引用安全忽略。 */
    public List<GhostDomainEffect> effects(){
        var definition=GhostModuleRegistry.get(module);if(definition==null)return List.of();
        return definition.domainDefinition().map(d->d.effects()).orElse(List.of());
    }
    public static void write(RegistryFriendlyByteBuf buf,List<GhostAreaEffectRef> refs){
        if(refs.size()>256)throw new IllegalArgumentException("Too many area effects");
        buf.writeVarInt(refs.size());for(var ref:refs){buf.writeResourceLocation(ref.module);buf.writeVarInt(ref.maxLayer);}
    }
    public static List<GhostAreaEffectRef> read(RegistryFriendlyByteBuf buf){
        int count=buf.readVarInt();if(count<0||count>256)throw new IllegalArgumentException("Invalid area effect count");
        var result=new ArrayList<GhostAreaEffectRef>();for(int i=0;i<count;i++)result.add(new GhostAreaEffectRef(buf.readResourceLocation(),buf.readVarInt()));return List.copyOf(result);
    }
}
