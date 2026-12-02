package com.qidate.qisplan2.ghost.module.implementation.mist;

import com.qidate.qisplan2.ghost.module.ability.flow.*;
import com.qidate.qisplan2.ghost.module.ability.DefinedGhostAbility;
import com.qidate.qisplan2.ghost.module.component.GhostSuppressionAura;
import com.qidate.qisplan2.ghost.module.environment.GhostWanderTask;

import com.qidate.qisplan2.ghost.module.ability.GhostDomainShortcut;
import com.qidate.qisplan2.ghost.module.ability.GhostAbility;
import com.qidate.qisplan2.ghost.module.*;
import com.qidate.qisplan2.ghost.module.ability.*;
import com.qidate.qisplan2.ghost.module.data.GhostModuleInitialData;
import com.qidate.qisplan2.ghost.module.event.*;
import com.qidate.qisplan2.ghost.module.domain.GhostDomainDefinition;
import com.qidate.qisplan2.ghost.module.domain.GhostDomainShaderEffect;
import com.qidate.qisplan2.ghost.domain.shape.SphereDomainShape;
import com.qidate.qisplan2.death.ModDamageTypes;

import java.util.Set;
import com.qidate.qisplan2.ghost.module.domain.GhostDomainGrowth;
import java.util.Optional;
import java.util.List;
import java.util.ArrayList;
import com.qidate.qisplan2.ghost.module.domain.GhostDomainPanel;
import com.qidate.qisplan2.ghost.module.domain.GhostDomainPresets;

import net.minecraft.resources.ResourceLocation;
import static com.qidate.qisplan2.QisPlan2.MODID;


/** 完整鬼雾模块：声明鬼域身体，游荡参与行为调度；雾气每秒造成原版数值伤害。 */
public final class GhostMistModule implements GhostModule {
    public static final ResourceLocation ID = id("ghost_mist");
    public static final double INITIAL_INTENSITY = 5;
    public static final ResourceLocation DOMAIN = id("ghost_mist/domain");
    public static final ResourceLocation ATTACK = id("ghost_mist/attack");

    /** 鬼域属于本模块的身体；覆盖产生接触，额外感知由声明决定。 */
    @Override public Optional<GhostDomainDefinition> domainDefinition() {
        return Optional.of(GhostMistModuleDomain.DEFINITION);
    }

    /**
     * 构造或返回本定义使用的资源标识，保持注册与调用入口一致。
     */
    private static ResourceLocation id(String path) { return ResourceLocation.fromNamespaceAndPath(MODID, path); }

    /**
     * 获取当前定义的唯一标识。
     * 注册、能力查找和规则分发使用此标识，不代表某个运行时实例。
     */
    @Override public ResourceLocation getId() { return ID; }

    /**
     * 提供新建模块实例的初始强度和复苏值。
     * 仅用于初始化；已存在实例以保存的模块数据为准。
     */
    @Override public GhostModuleInitialData getInitialData() { return new GhostModuleInitialData(INITIAL_INTENSITY, 0); }

    /** 生命周期不依赖 MOVE 控制，也不依赖被死机过滤的规则 Tick。 */

    /** 鬼域控制能力可复用此定义，但由每个能力显式选择。 */
    private static List<GhostMedium> abilityMedia() {
        return List.of(GhostMedium.of(DOMAIN,c -> c.getModuleContext().world().present() && c.getModuleContext().world().canToggleDomain()));
    }


    /**
     * 声明本厉鬼响应的语义事件及对应规则。
     * 规则负责决定何时发起能力或提交影响，不绕过执行器直接完成袭击。
     */
    /** 已经主动展开的鬼域持续执行雾气能力；未受控的复苏状态由规则入口驱动。 */
    @Override public Set<Class<? extends GhostEvent>> abilityEventTypes() { return Set.of(GhostDomainExposureEvent.class); }

    /** 仅接收已声明订阅的持续能力事实。 */
    public void onAbilityEvent(GhostModuleContext context, GhostEvent event) {
        if (event instanceof GhostDomainExposureEvent e && context.getCustomData().getBoolean("domainOpen")
                && context.world().validTarget(e.target()) && context.world().containsInDomain(e.domainId(),e.target()))
            context.continueAbility(ATTACK,e);
    }

    @Override
    public List<GhostRule> getRules() {
        return List.of(GhostRule.autonomous(ResourceLocation.fromNamespaceAndPath(ID.getNamespace(), ID.getPath() + "/activity"),
                context -> {
                    var actor = context.world().actor();
                    return actor == null ? List.of() : List.of(new GhostWanderTask(actor, 0.7D));
                }), new GhostRule() {
                    /**
                     * 获取当前定义的唯一标识。
                     * 注册、能力查找和规则分发使用此标识，不代表某个运行时实例。
                     */
                    @Override public ResourceLocation getId() { return id("ghost_mist/exposure_rule"); }

                    /**
                     * 判断当前语义事件是否属于本规则处理的范围。
                     * 这里只筛选事件种类或语义，不执行能力和世界操作。
                     */
                    @Override public Set<Class<? extends GhostEvent>> eventTypes() { return Set.of(GhostDomainExposureEvent.class); }


                    /**
                     * 检查当前事实和模块上下文是否满足规则触发条件。
                     * 返回 false 时跳过本规则，不提交能力或灵异影响。
                     */
                    @Override public boolean canTrigger(GhostRuleContext c, GhostEvent e) {
                        return e instanceof GhostDomainExposureEvent exposure
                                && c.getModuleContext().world().validTarget(exposure.target())
                                && !c.getModuleContext().getCustomData().getBoolean("domainOpen")
                                && c.getModuleContext().world().containsInDomain(exposure.domainId(), exposure.target());
                    }

                    /**
                     * 处理已满足条件的语义事件，发起对应能力或提交灵异影响。
                     * 需要裁决的效果仅在获准后执行。
                     */
                    @Override public void onTrigger(GhostRuleContext c, GhostEvent event) {
                        var e = (GhostDomainExposureEvent)event;
                        c.getModuleContext().reactAbility(ATTACK, e);
                    }
                }
        );
    }

    /**
     * 返回本厉鬼自身的能力定义。
     * 世界效果由这些能力执行，输入桥和行为适配器只负责发起调用。
     */
    @Override public List<GhostAbility> getIntrinsicAbilities() {
        List<GhostAbility> abilities = new ArrayList<>(List.of(new GhostAbility() {
            /** 本能力无持续前摇，显式声明瞬时行为。 */
            @Override public GhostAbilityBehavior<GhostAbilityContext> behavior(){return GhostAbilityBehavior.instant();}

            /** 当前能力的作用范围由此阶段声明。 */
            @Override public List<GhostEffectTarget> targets(GhostAbilityContext context){return List.of(GhostAbilityFlow.LOCAL);}

            /** 本能力独立声明硬性媒介，所有调用渠道统一检查。 */
            @Override public List<GhostMedium> media(GhostAbilityContext context) { return abilityMedia(); }

            /** 技能图标由所属模块直接声明。 */
            @Override public ResourceLocation iconTexture() { return ResourceLocation.parse("minecraft:textures/item/ender_pearl.png"); }

            /**
             * 获取当前定义的唯一标识。
             * 注册、能力查找和规则分发使用此标识，不代表某个运行时实例。
             */
            @Override public ResourceLocation getId() { return DOMAIN; }

            /**
             * 检查本次能力调用的事件、参数或环境是否可用于执行。
             * 模块可用性与媒介由统一执行器共同校验。
             */
            @Override public boolean canExecute(GhostAbilityContext c) { return c.getModuleContext().world().canToggleDomain(); }

            /**
             * 执行当前能力的效果。
             * 调用方应使用统一执行器，以确保模块状态和媒介已经检查。
             */

            /** 返回开关实际结果，避免接口失败却被报告为成功。 */
            @Override public boolean result(GhostAbilityContext c, GhostEffectTarget resolvedTarget, double resolvedIntensity) {
                return c.getModuleContext().world().toggleDomain();
            }
        }, new GhostAbility() {
            /** 本能力无持续前摇，显式声明瞬时行为。 */
            @Override public GhostAbilityBehavior<GhostAbilityContext> behavior(){return GhostAbilityBehavior.instant();}

            /** 当前能力的作用范围由此阶段声明。 */
            @Override public List<GhostEffectTarget> targets(GhostAbilityContext context){
                return GhostAbilityTargets.one(context.getModuleContext().world().effectTarget(context.event()
                        instanceof GhostDomainExposureEvent event
                            ? event.target() : context.getModuleContext().world().aimedTarget(64)));
            }

            /** 本能力独立声明硬性媒介，所有调用渠道统一检查。 */
            @Override public List<GhostMedium> media(GhostAbilityContext context) { return List.of(GhostMedium.of(ATTACK,c -> {var world=c.getModuleContext().world();if(!world.present())return false;return c.event()==null?world.domain().contains(world.aimedTarget(64)):c.event() instanceof GhostDomainExposureEvent e && world.validTarget(e.target()) && world.containsInDomain(e.domainId(),e.target());})); }

            /** 技能图标由所属模块直接声明。 */
            @Override public ResourceLocation iconTexture() { return ResourceLocation.parse("minecraft:textures/item/ender_pearl.png"); }

            /**
             * 获取当前定义的唯一标识。
             * 注册、能力查找和规则分发使用此标识，不代表某个运行时实例。
             */
            @Override public ResourceLocation getId() { return ATTACK; }


            /**
             * 检查本次能力调用的事件、参数或环境是否可用于执行。
             * 模块可用性与媒介由统一执行器共同校验。
             */
            @Override public boolean canExecute(GhostAbilityContext c) {
                return c.event() instanceof GhostDomainExposureEvent
                        || c.getModuleContext().world().domain().contains(c.getModuleContext().world().aimedTarget(64));
            }

            /**
             * 执行能力并返回实际效果是否成功。
             * 返回值供主动交互及成功后结算使用，不能等同于仅接受了调用。
             */
            @Override public boolean result(GhostAbilityContext c, GhostEffectTarget resolvedTarget, double resolvedIntensity) {
                return resolvedTarget.hurt(ModDamageTypes.GHOST_MIST, (float)(0.1D * resolvedIntensity / Math.max(1.0E-8,c.getModuleContext().effectiveIntensity())));
            }
        },
        new DefinedGhostAbility(ResourceLocation.fromNamespaceAndPath(ID.getNamespace(), ID.getPath() + "/teleport"),
                ResourceLocation.parse("minecraft:textures/item/ender_pearl.png"),
                c -> c.getModuleContext().world().domain().exists(),new GhostAbilityFlow<>(GhostAbilityBehavior.instant(), c -> List.of(GhostAbilityFlow.LOCAL), (c, resolvedTarget, resolvedIntensity) ->  c.getModuleContext().world().domain().teleportToAim(), context -> context.getModuleContext().effectiveIntensity()), GhostDomainShortcut.TELEPORT).withMedia(abilityMedia()),
        new DefinedGhostAbility(ResourceLocation.fromNamespaceAndPath(ID.getNamespace(), ID.getPath() + "/raise_target"),
                ResourceLocation.parse("minecraft:textures/item/feather.png"),
                c -> c.getModuleContext().world().domain().exists(),new GhostAbilityFlow<>(GhostAbilityBehavior.instant(), c -> GhostAbilityTargets.one(c.getModuleContext().world().effectTarget(c.getModuleContext().world().aimedTarget(64))), (c, resolvedTarget, resolvedIntensity) -> resolvedTarget.changeDomainLayer(1), context -> context.getModuleContext().effectiveIntensity()), GhostDomainShortcut.RAISE_TARGET).withMedia(abilityMedia()),
        new DefinedGhostAbility(ResourceLocation.fromNamespaceAndPath(ID.getNamespace(), ID.getPath() + "/lower_target"),
                ResourceLocation.parse("minecraft:textures/item/flint.png"),
                c -> c.getModuleContext().world().domain().exists(),new GhostAbilityFlow<>(GhostAbilityBehavior.instant(), c -> GhostAbilityTargets.one(c.getModuleContext().world().effectTarget(c.getModuleContext().world().aimedTarget(64))), (c, resolvedTarget, resolvedIntensity) -> resolvedTarget.changeDomainLayer(-1), context -> context.getModuleContext().effectiveIntensity()), GhostDomainShortcut.LOWER_TARGET).withMedia(abilityMedia())));

        abilities.addAll(GhostDomainPresets.commonAbilities(ID));
        return List.copyOf(abilities);
    }

    /** 基础强度。*/
    @Override
    public double minimumStrengthRatio() {
        return 0.50D;
    }

    /** 鬼域页面从本模块声明生成，不要求界面认识具体厉鬼。 */
    @Override public GhostDomainPanel domainPanel() { return new GhostDomainPanel(List.of(),List.of(ResourceLocation.parse("qisplan2:ghost_mist/teleport")),List.of(),GhostDomainPresets.common(ID,DOMAIN)); }
}
