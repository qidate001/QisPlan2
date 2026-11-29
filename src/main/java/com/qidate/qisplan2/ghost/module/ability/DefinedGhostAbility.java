package com.qidate.qisplan2.ghost.module.ability;

import java.util.function.Predicate;
import java.util.List;
import com.qidate.qisplan2.ghost.module.GhostMedium;
import net.minecraft.resources.ResourceLocation;

/** 通用能力定义容器；条件与效果由模块传入，本类不认识任何具体厉鬼或技能种类。 */
public record DefinedGhostAbility(ResourceLocation getId, ResourceLocation iconTexture,
        Predicate<GhostAbilityContext> requirement, Predicate<GhostAbilityContext> effect,
        GhostDomainShortcut domainShortcut, List<GhostMedium> media) implements GhostAbility {
    /** 定义不可变，每个能力保存自己的媒介集合。 */
    public DefinedGhostAbility { media=List.copyOf(media); }
    /** 无额外媒介的快捷能力依然保留自己的执行条件。 */
    public DefinedGhostAbility(ResourceLocation id,ResourceLocation icon,Predicate<GhostAbilityContext> requirement,
            Predicate<GhostAbilityContext> effect,GhostDomainShortcut shortcut) {
        this(id,icon,requirement,effect,shortcut,List.of());
    }
    /** 显式为本能力赋予媒介，不影响同模块的其他能力。 */
    public DefinedGhostAbility withMedia(List<GhostMedium> media) {
        return new DefinedGhostAbility(getId,iconTexture,requirement,effect,domainShortcut,media);
    }
    /** 所有执行入口读取同一份能力媒介。 */
    @Override public List<GhostMedium> media(GhostAbilityContext context) { return media; }
    /** 普通能力无需声明快捷操作，原有四参数构造保持兼容。 */
    public DefinedGhostAbility(ResourceLocation id, ResourceLocation icon,
            Predicate<GhostAbilityContext> requirement, Predicate<GhostAbilityContext> effect) {
        this(id, icon, requirement, effect, null);
    }
    /** 模块给出的条件就是本技能自身的执行前提。 */
    public boolean canExecute(GhostAbilityContext context) { return requirement.test(context); }
    /** 兼容无需返回效果结果的调用方。 */
    public void execute(GhostAbilityContext context) { executeWithResult(context); }
    /** 直接调用模块定义的效果，不再交给动作枚举分发。 */
    public boolean executeWithResult(GhostAbilityContext context) { return effect.test(context); }
}
