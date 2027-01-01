package com.qidate.qisplan2.ghost.module.composition;
import com.qidate.qisplan2.ghost.module.GhostRevival;

import com.qidate.qisplan2.ghost.module.*;
import com.qidate.qisplan2.ghost.module.ability.*;
import com.qidate.qisplan2.ghost.module.ability.flow.*;
import net.minecraft.resources.ResourceLocation;
import java.util.List;

/** 技能目录中的继承入口。定义标识仅用于寻址，执行器会进入原子能力的完整流水线。 */
public final class InheritedGhostAbility implements GhostAbility {
    // 对外的技能描述不能通过 record 自动生成的 child() 反查物理宿主。
    private final GhostCompositionView child;
    private final GhostAbility original;

    InheritedGhostAbility(GhostCompositionView child, GhostAbility original) {
        this.child = child;
        this.original = original;
    }
    public ResourceLocation componentId() { return child.componentId(); }
    public GhostAbility original() { return original; }
    /** 定义 ID 避免不同组成的同名技能互相覆盖，原技能语言键和图标保持不变。 */
    public ResourceLocation getId(){return ResourceLocation.fromNamespaceAndPath("qisplan2","inherited/"+
        child.componentId().getNamespace()+"/"+child.componentId().getPath()+"/"+original.getId().getNamespace()+"/"+original.getId().getPath());}
    /** 调用时选择组成的能力声明，所有结算写入主模块。 */
    public GhostAbilityContext resolve(GhostAbilityContext c){return c.forComponent(this);}
    public GhostStrengthEstimate strengthEstimate(){return original.strengthEstimate();}
    public boolean unlocked(GhostRevival revival){return original.unlocked(revival);}
    public boolean needsRecipient(){return original.needsRecipient();}
    public boolean isPublicSkill(){return original.isPublicSkill();}
    public String translationKey(){return original.translationKey();}
    public ResourceLocation iconTexture(){return original.iconTexture();}
    public GhostIntegerInput integerInput(){return original.integerInput();}
    public int integerInputInitial(GhostModuleContext context){var e=child.entry();return e==null?0:original.integerInputInitial(new GhostModuleContext(child,e.id()));}
    public GhostDomainShortcut domainShortcut(){return original.domainShortcut();}
    public boolean canExecute(GhostAbilityContext c){var resolved=resolve(c);return resolved!=null&&resolved.isModuleAvailable()&&original.canExecute(resolved);}
    public List<GhostMedium> media(GhostAbilityContext c){return List.of(GhostMedium.of(getId(),ignored->{var resolved=resolve(c);return resolved!=null&&original.media(resolved).stream().allMatch(m->m.allows(resolved));}));}
    /** 三段均保留原声明；实际执行在执行器中先解析入口，使媒介与结果按原能力声明执行。 */
    public GhostAbilityBehavior<GhostAbilityContext> behavior(){return new GhostAbilityBehavior<>(){
        public boolean occupiesBody(){return original.behavior().occupiesBody();}
        public Step advance(GhostAbilityContext c,GhostAbilityFlow.Progress p){var r=resolve(c);return r==null?Step.CANCELLED:original.behavior().advance(r,p);}
        public void interrupted(GhostAbilityContext c,GhostAbilityFlow.Progress p){var r=resolve(c);if(r!=null)original.behavior().interrupted(r,p);}
        public void maintain(GhostAbilityContext c,GhostAbilityFlow.Progress p){var r=resolve(c);if(r!=null)original.behavior().maintain(r,p);}
        public void finish(GhostAbilityContext c,boolean complete){var r=resolve(c);if(r!=null)original.behavior().finish(r,complete);}
    };}
    public List<GhostEffectTarget> targets(GhostAbilityContext c){var r=resolve(c);return r==null?List.of():original.targets(r);}
    public boolean result(GhostAbilityContext c,GhostEffectTarget target,double intensity){var r=resolve(c);return r!=null&&original.result(r,target,intensity);}
    public boolean domainBound(){return original.domainBound();}
    public double resultIntensity(GhostAbilityContext c){var r=resolve(c);return r==null?0:original.resultIntensity(r);}
}
