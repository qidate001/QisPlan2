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
        Predicate<GhostRevival> unlock) implements GhostAbility {
    public DefinedGhostAbility(ResourceLocation id, ResourceLocation icon, Predicate<GhostAbilityContext> requirement,
            GhostAbilityFlow<GhostAbilityContext> flow, GhostDomainShortcut shortcut, List<GhostMedium> media, GhostStrengthEstimate estimate) {
        this(id, icon, requirement, flow, shortcut, media, estimate, revival -> !revival.dormant());
    }
    public DefinedGhostAbility withUnlock(Predicate<GhostRevival> condition) {
        return new DefinedGhostAbility(getId,iconTexture,requirement,flow,domainShortcut,media,strengthEstimate,condition);
    }
    @Override public boolean unlocked(GhostRevival revival) { return unlock.test(revival); }

    public DefinedGhostAbility(ResourceLocation id,ResourceLocation icon,Predicate<GhostAbilityContext> requirement,
            GhostAbilityFlow<GhostAbilityContext> flow,GhostDomainShortcut shortcut,List<GhostMedium> media){
        this(id,icon,requirement,flow,shortcut,media,null);
    }
    public DefinedGhostAbility withStrengthEstimate(GhostStrengthEstimate estimate) {
        return new DefinedGhostAbility(getId,iconTexture,requirement,flow,domainShortcut,media,estimate,unlock);
    }
    public DefinedGhostAbility { media=List.copyOf(media);Objects.requireNonNull(flow); }
    /** 没有快捷键分类的完整三段能力。 */
    public DefinedGhostAbility(ResourceLocation id,ResourceLocation icon,Predicate<GhostAbilityContext> requirement,
            GhostAbilityFlow<GhostAbilityContext> flow){this(id,icon,requirement,flow,null,List.of());}
    /** 快捷分类不会额外创建一套技能。 */
    public DefinedGhostAbility(ResourceLocation id,ResourceLocation icon,Predicate<GhostAbilityContext> requirement,
            GhostAbilityFlow<GhostAbilityContext> flow,GhostDomainShortcut shortcut){this(id,icon,requirement,flow,shortcut,List.of());}
    /** 媒介归本能力独有。 */
    public DefinedGhostAbility withMedia(List<GhostMedium> media){return new DefinedGhostAbility(getId,iconTexture,requirement,flow,domainShortcut,media,strengthEstimate,unlock);}
    @Override public List<GhostMedium> media(GhostAbilityContext context){return media;}
    @Override public boolean canExecute(GhostAbilityContext context){return requirement.test(context);}
    @Override public GhostAbilityBehavior<GhostAbilityContext> behavior(){return flow.behavior();}
    @Override public List<GhostEffectTarget> targets(GhostAbilityContext context){return flow.targets().apply(context);}
    @Override public boolean result(GhostAbilityContext context,GhostEffectTarget target,double intensity){return flow.result().apply(context,target,intensity);}
}
