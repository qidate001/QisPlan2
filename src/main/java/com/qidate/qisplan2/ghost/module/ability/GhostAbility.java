package com.qidate.qisplan2.ghost.module.ability;
import com.qidate.qisplan2.ghost.module.GhostRevival;

import com.qidate.qisplan2.ghost.module.event.ModuleTickEvent;
import com.qidate.qisplan2.ghost.module.GhostMedium;
import com.qidate.qisplan2.ghost.module.GhostModuleContext;
import java.util.List;
import com.qidate.qisplan2.ghost.module.ability.flow.*;

import net.minecraft.resources.ResourceLocation;

/**
 * 灵异能力定义。
 *
 * 能力属于 GhostModule。
 *
 * 能力描述厉鬼能够产生的具体灵异效果，
 * 不依赖某个特定的 GhostEvent 才能执行。
 */
public interface GhostAbility {
    /** 独立声明复苏门槛。休眠期由运行时强制拦截。 */
    default boolean unlocked(GhostRevival revival) { return !revival.dormant(); }

    /** 可选的抗压上限，只影响该技能的发动与维持，不提高结果强度。 */
    default GhostStrengthEstimate strengthEstimate() { return null; }

    /** 需要前摇的能力可在启动时固定本次输入。媒介有效性仍由执行器逐刻复核。 */
    default GhostAbilityParameters executionParameters(GhostAbilityContext context) { return context.parameters(); }

    /** 所有能力必须显式声明行为，包括瞬时或空行为。 */
    GhostAbilityBehavior<GhostAbilityContext> behavior();
    /** 行为完成后获取目标。无外部目标的管理操作显式返回 LOCAL。 */
    List<GhostEffectTarget> targets(GhostAbilityContext context);
    /** 对已分配的目标执行结果，不再重新选择受影响对象。 */
    boolean result(GhostAbilityContext context,GhostEffectTarget target, double intensity);
    /** 依附鬼域的能力仅在开域时生效，强度取当前共享鬼域而非本模块。 */
    default boolean domainBound(){return false;}
    /** 本次目标分配使用的灵异强度。 */
    default double resultIntensity(GhostAbilityContext context){
        var module=context.getModuleContext();
        return domainBound()?module.world().domain().activeStrength():module.effectiveIntensity();
    }
    /** 三段统一组装；此处没有旧能力执行接口或隐式补充目标。 */
    default GhostAbilityFlow<GhostAbilityContext> flow(){return new GhostAbilityFlow<>(behavior(), this::targets, this::result, this::resultIntensity);}

    /** 普通调用消耗一点；按 tick 延续的持续能力折算为每秒一点，可自行覆写。 */
    default double powerCost(GhostAbilityContext context) { return context.event() instanceof ModuleTickEvent ? 0.05 : 1; }

    /** 可选整数输入，未声明时不打开输入面板。 */
    default GhostIntegerInput integerInput() { return null; }

    /** 编辑初值由模块结合自己的实例数据提供；客户端不按具体模块 ID 分支。 */
    default int integerInputInitial(GhostModuleContext context) {
        var input = integerInput();
        return input == null ? 0 : input.initial();
    }

    /** 私有能力只允许规则、行为和已启动能力的内部延续调用，不作为玩家技能。 */
    default boolean isPublicSkill() { return true; }

    /** 仅阅读、题字等确实需要交互对象的能力声明。普通调用不携带操作者。 */
    default boolean needsRecipient() { return false; }

    /** 主动调用需要参加的灵异裁决；纯移动、声音、开关等不声明。规则仍使用其事件共享会话。 */
    default GhostAbilityInfluence activeInfluence(GhostAbilityContext context) { return null; }

    /** 可选通用快捷操作；未声明的能力仍可由轮盘及其他接口调用。 */
    default GhostDomainShortcut domainShortcut() { return null; }

    /** 名称由能力 ID 推导语言键，显示层不再把整个厉鬼名称当成唯一技能名称。 */
    default String translationKey() {
        return "ability." + getId().getNamespace() + "." + getId().getPath().replace('/', '.');
    }

    /** 能力可以声明独立图标；未指定时使用通用图标，保证新能力可直接进入界面。 */
    default ResourceLocation iconTexture() {
        return ResourceLocation.fromNamespaceAndPath("minecraft", "textures/item/nether_star.png");
    }

    /** 能力自己的硬性媒介，统一执行器在每次调用和延迟执行前重新检查。 */
    default List<GhostMedium> media(GhostAbilityContext context) { return List.of(); }

/**
     * 获取能力在所属模块中的唯一标识。
     */
    ResourceLocation getId();

    /**
     * 检查本次能力调用是否满足执行条件。
     *
     * 这里只进行判断，不应产生游戏效果。
     */
    boolean canExecute(GhostAbilityContext context);

    /**
     * 获取本次能力调用的复苏刺激声明。
     *
     * 默认在效果成功后结算基础复苏刺激。
     * 返回的声明只描述刺激数值与结算时机，
     * 不会直接修改模块实例的复苏值。
     */
    default GhostAbilityStimulation getStimulation(
            GhostAbilityContext context
    ) {
        return GhostAbilityStimulation.standard();
    }
}