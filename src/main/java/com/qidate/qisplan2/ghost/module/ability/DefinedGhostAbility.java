package com.qidate.qisplan2.ghost.module.ability;
import com.qidate.qisplan2.ghost.module.GhostRevival;

import java.util.function.Predicate;
import java.util.List;
import java.util.Objects;
import com.qidate.qisplan2.ghost.module.GhostMedium;
import com.qidate.qisplan2.ghost.module.ability.flow.*;
import net.minecraft.resources.ResourceLocation;

/** 声明式能力必须提供完整三段；没有只接收旧效果回调的构造器。 */
public record DefinedGhostAbility(ResourceLocation getId,ResourceLocation iconTexture,
        Predicate<GhostAbilityContext> requirement,GhostAbilityFlow<GhostAbilityContext> flow,
        GhostDomainShortcut domainShortcut,List<GhostMedium> media,GhostStrengthEstimate strengthEstimate,
        Predicate<GhostRevival> unlock, boolean domainBound, boolean needsRecipient) implements GhostAbility {
    public DefinedGhostAbility(ResourceLocation id, ResourceLocation icon, Predicate<GhostAbilityContext> requirement,
            GhostAbilityFlow<GhostAbilityContext> flow, GhostDomainShortcut shortcut, List<GhostMedium> media,
            GhostStrengthEstimate estimate, Predicate<GhostRevival> unlock, boolean domainBound) {
        this(id,icon,requirement,flow,shortcut,media,estimate,unlock,domainBound,false);
    }
    /** 认证等交互能力显式请求接收对象。 */
    public DefinedGhostAbility withRecipient() {
        return new DefinedGhostAbility(getId,iconTexture,requirement,flow,domainShortcut,media,strengthEstimate,unlock,domainBound,true);
    }
    public DefinedGhostAbility(ResourceLocation id, ResourceLocation icon, Predicate<GhostAbilityContext> requirement,
            GhostAbilityFlow<GhostAbilityContext> flow, GhostDomainShortcut shortcut, List<GhostMedium> media,
            GhostStrengthEstimate estimate, Predicate<GhostRevival> unlock) {
        this(id, icon, requirement, flow, shortcut, media, estimate, unlock, false);
    }
    /** 保留行为、选取和结果，由框架替换强度来源并检查鬼域生命周期。 */
    public DefinedGhostAbility boundToDomain() {
        return new DefinedGhostAbility(getId,iconTexture,requirement,flow,domainShortcut,media,strengthEstimate,unlock,true,needsRecipient);
    }
    @Override public GhostAbilityFlow<GhostAbilityContext> flow() {
        return domainBound ? GhostAbility.super.flow() : flow;
    }
    public DefinedGhostAbility(ResourceLocation id, ResourceLocation icon, Predicate<GhostAbilityContext> requirement,
            GhostAbilityFlow<GhostAbilityContext> flow, GhostDomainShortcut shortcut, List<GhostMedium> media, GhostStrengthEstimate estimate) {
        this(id, icon, requirement, flow, shortcut, media, estimate, revival -> !revival.dormant());
    }
    public DefinedGhostAbility withUnlock(Predicate<GhostRevival> condition) {
        return new DefinedGhostAbility(getId,iconTexture,requirement,flow,domainShortcut,media,strengthEstimate,condition,domainBound,needsRecipient);
    }
    @Override public boolean unlocked(GhostRevival revival) { return unlock.test(revival); }

    public DefinedGhostAbility(ResourceLocation id,ResourceLocation icon,Predicate<GhostAbilityContext> requirement,
            GhostAbilityFlow<GhostAbilityContext> flow,GhostDomainShortcut shortcut,List<GhostMedium> media){
        this(id,icon,requirement,flow,shortcut,media,null);
    }
    public DefinedGhostAbility withStrengthEstimate(GhostStrengthEstimate estimate) {
        return new DefinedGhostAbility(getId,iconTexture,requirement,flow,domainShortcut,media,estimate,unlock,domainBound,needsRecipient);
    }
    public DefinedGhostAbility { media=List.copyOf(media);Objects.requireNonNull(flow); }
    /** 没有快捷键分类的完整三段能力。 */
    public DefinedGhostAbility(ResourceLocation id,ResourceLocation icon,Predicate<GhostAbilityContext> requirement,
            GhostAbilityFlow<GhostAbilityContext> flow){this(id,icon,requirement,flow,null,List.of());}
    /** 快捷分类不会额外创建一套技能。 */
    public DefinedGhostAbility(ResourceLocation id,ResourceLocation icon,Predicate<GhostAbilityContext> requirement,
            GhostAbilityFlow<GhostAbilityContext> flow,GhostDomainShortcut shortcut){this(id,icon,requirement,flow,shortcut,List.of());}
    /** 媒介归本能力独有。 */
    public DefinedGhostAbility withMedia(List<GhostMedium> media){return new DefinedGhostAbility(getId,iconTexture,requirement,flow,domainShortcut,media,strengthEstimate,unlock,domainBound,needsRecipient);}
    @Override public List<GhostMedium> media(GhostAbilityContext context){return media;}
    @Override public boolean canExecute(GhostAbilityContext context){return requirement.test(context);}
    @Override public GhostAbilityBehavior<GhostAbilityContext> behavior(){return flow.behavior();}
    @Override public List<GhostEffectTarget> targets(GhostAbilityContext context){return flow.targets().apply(context);}
    @Override public boolean result(GhostAbilityContext context,GhostEffectTarget target,double intensity){return flow.result().apply(context,target,intensity);}
}
