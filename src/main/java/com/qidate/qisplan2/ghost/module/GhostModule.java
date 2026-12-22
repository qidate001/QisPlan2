package com.qidate.qisplan2.ghost.module;
import com.qidate.qisplan2.ghost.module.domain.GhostDomainGrowth;
import com.qidate.qisplan2.ghost.module.domain.GhostDirectory;
import com.qidate.qisplan2.ghost.module.domain.GhostDomainSkill;

import com.qidate.qisplan2.ghost.module.process.GhostProcessInterceptor;
import com.qidate.qisplan2.ghost.curse.CurseType;
import com.qidate.qisplan2.ghost.module.form.GhostForm;

import java.util.Set;
import com.qidate.qisplan2.ghost.module.domain.GhostDomainDefinition;
import com.qidate.qisplan2.ghost.module.domain.GhostDomainPanel;

import com.qidate.qisplan2.ghost.module.influence.GhostAttackResponse;
import com.qidate.qisplan2.ghost.module.event.GhostEvent;
import com.qidate.qisplan2.ghost.module.data.GhostModuleData;

import com.qidate.qisplan2.ghost.bearing.GhostModuleForm;

import com.qidate.qisplan2.ghost.bearing.SpiritualPart;
import com.qidate.qisplan2.ghost.module.environment.GhostEnvironmentalEffect;
import com.qidate.qisplan2.ghost.module.environment.GhostBodyEffects;
import com.qidate.qisplan2.ghost.corrosion.GhostCorrosion;
import com.qidate.qisplan2.ghost.module.ability.GhostAbility;
import com.qidate.qisplan2.ghost.module.ability.GhostStrengthEstimate;
import com.qidate.qisplan2.ghost.module.ability.GhostDomainShortcut;
import com.qidate.qisplan2.ghost.module.ability.GhostAbilityContext;
import com.qidate.qisplan2.ghost.module.data.GhostModuleInitialData;
import com.qidate.qisplan2.ghost.module.sound.GhostSoundDefinition;
import com.qidate.qisplan2.ghost.module.suppression.GhostSuppression;
import com.qidate.qisplan2.ghost.possession.classification.GhostClassification;
import com.qidate.qisplan2.ghost.possession.classification.GhostTag;
import java.util.List;
import java.util.Optional;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/**
 * 灵异模块定义。
 *
 * 模块负责声明自身的身份、初始属性、
 * 自然复苏规则、规则定义以及能力定义。
 *
 * 初始属性只用于创建新的模块实例，
 * 不代表已经存在的实例当前保存的属性。
 *
 * 自然复苏速度与复苏值上限属于模块定义，
 * 不属于模块实例的当前状态。
 */
public interface GhostModule {
    /** 静态声明供注册和资源加载使用，运行时按实例裁剪实际拥有的能力与鬼域。 */
    default List<GhostAbility> getAbilities(GhostModuleData.Entry entry) {
        if (entry == null) return getAbilities();
        return GhostDomainSkill.appendTo(getIntrinsicAbilities(entry), this, domainDefinition(entry).orElse(null));
    }
    /** 模块只声明自身技能，源头与衍生实例可以拥有不同的技能。 */
    default List<GhostAbility> getIntrinsicAbilities(GhostModuleData.Entry entry) { return getIntrinsicAbilities(); }
    default Optional<GhostDomainDefinition> domainDefinition(GhostModuleData.Entry entry){return domainDefinition();}
    /** 允许保留已有轮盘绑定。没有鬼域的实例不会生成这个技能。 */
    default ResourceLocation domainToggleId() { return getId().withSuffix("/domain"); }
    /** 通用鬼域技能也由所属模块逐项选择是否声明预计强度。 */
    default GhostStrengthEstimate domainEstimate(GhostDomainShortcut shortcut) { return null; }
    default int minimumDomainOpenTicks() { return 0; }
    default GhostDirectory directory(){return null;}
    /** 过程介入与语义规则分开声明；框架仅按目标和阶段分发。 */
    default List<GhostProcessInterceptor> processInterceptors() { return List.of(); }

    /** 死机时每秒回落的复苏值，默认十秒可清空满额复苏；使用能力仍照常支付复苏代价。 */
    default double deadlockedRevivalDecayPerSecond() { return getMaxRevival() * 0.1D; }

    /** 本完整厉鬼拥有的诅咒定义；随模块注册，不再独立注册诅咒类型。 */
    default List<CurseType> curses() { return List.of(); }

    /** 完全压制入睡后每 tick 增加的沉睡深度；默认压制两秒积累一秒，独立于入睡门槛。 */
    default double suppressionSleepAccumulationRate() { return 0.5D; }

    /** 身体效果由完整模块统一声明，各宿主共用；没有对应物理属性的宿主忽略投影。 */
    default GhostBodyEffects bodyEffects(GhostModuleContext context) { return GhostBodyEffects.NONE; }

    /** 声明鬼域控制区、快捷能力和自动化目录；默认没有专属控件。 */
    default GhostDomainPanel domainPanel() {
        return GhostDomainPanel.EMPTY;
    }


    /**
     * 获取模块的唯一标识。
     */
    ResourceLocation getId();

    /**
     * 获取模块定义提供的初始属性。
     */
    default GhostModuleInitialData getInitialData() {
        return new GhostModuleInitialData(
                1.0D,
                0.0D
        );
    }

    /**
     * 厉鬼默认独立存在；替换式定义覆写此声明，模块不需要知道宿主是什么。
     */
    default GhostForm form() { return GhostForm.DEFAULT; }


    /**
     * 获取自然复苏速度。
     *
     * 单位：复苏值/秒。
     *
     * 默认每秒恢复上限的 0.02%。
     * 返回 0 表示默认不进行自然复苏。
     *
     * 具体的自然复苏条件由状态运行机制决定。
     */
    default double getNaturalRevivalRate() {
        return getMaxRevival() / 5000;
    }

    /**
     * 获取复苏值上限。
     *
     * 默认上限为 100。
     *
     * 状态运行机制负责校验该定义并限制实例的复苏值。
     */
    default double getMaxRevival() {
        return 100.0D;
    }

    /**
     * 获取此模块定义的规则列表。
     *
     * 默认没有规则，保证现有模块兼容。
     */
    default List<GhostRule> getRules() {
        return List.of();
    }

    /** 包括由鬼域声明提供的通用技能。 */
    default List<GhostAbility> getAbilities() {
        return GhostDomainSkill.appendTo(getIntrinsicAbilities(), this, domainDefinition().orElse(null));
    }

    /** 声明本厉鬼拥有的全部独立技能；规则、行为与轮盘直接调用同一个定义。 */
    default List<GhostAbility> getIntrinsicAbilities() {
        return List.of();
    }



    /** 持续关系的强度与类型由模块声明；框架只在媒介关系变化时重新收集。 */
    default List<GhostSuppression> getSuppressions(GhostModuleContext context) {
        return List.of();
    }

    /** 声明鬼域身体；未声明的模块没有鬼域，不需要额外注册控制器或行为类型。 */
    default Optional<GhostDomainDefinition> domainDefinition() {
        return Optional.empty();
    }

    /** 声音到达目标时声明持续压制；默认没有，声音框架不得硬编码具体厉鬼。 */
    default GhostSuppression soundSuppression(GhostModuleContext context, ResourceLocation soundType) { return null; }

    /** 附着时的独立模型资源，null 表示不额外显示。 */
    default ResourceLocation attachmentModel() { return form().appearances().stream().filter(a->a.anchor().getPath().equals("embedded")).map(GhostForm.Appearance::closedModel).filter(java.util.Objects::nonNull).findFirst().orElse(null); }

    /**
     * 获取该厉鬼模块的复苏刺激结算策略。
     *
     * 复苏策略负责判断一次能力刺激是否允许结算。
     *
     * 它与宿主的可变性限制不同：
     * - 宿主限制决定数据能不能被修改。
     * - 复苏策略决定当前这次刺激能不能结算。
     *
     * 默认允许结算，以保持现有模块的行为不变。
     * 后续接入死机系统后，可以由具体模块提供自己的策略。
     */
    default GhostRevivalPolicy getRevivalPolicy() {
        return GhostRevivalPolicy.allowAll();
    }

    /** 可被点燃是模块性质，点燃操作由输入适配器提供。 */
    default boolean supportsIgnition() { return false; }

    /**
     * 声明能力输出的环境效果类型，供世界系统统一查询。
     */
    default GhostEnvironmentalEffect environmentalEffect() {
        return GhostEnvironmentalEffect.NONE;
    }

    /** 声明本模块参与袭击对抗的方式；默认不参与，不需要裁决器识别具体厉鬼。 */
    default List<GhostAttackResponse> getAttackResponses() {
        return List.of();
    }

    /** 注册时声明持续能力需要的语义事实；空集合表示完全不接收此类回调。 */
    default Set<Class<? extends GhostEvent>> abilityEventTypes() { return Set.of(); }

    /** 是否需要维护已启动的持续能力；默认没有 Tick 订阅。 */
    default boolean ticksAbilities() { return false; }

    /** 已启动能力可接收后续事实；此入口不启动自动规则。 */
    default void onAbilityEvent(GhostModuleContext context, GhostEvent event) {}

    /** 生命周期维护已启动的持续能力；不是自动规则，不能借此启动未授权技能。 */
    default void tickAbilities(GhostModuleContext context) {}

    /** 声音默认随可自主运行的状态播放；受控来源默认不自动播放。 */
    default boolean soundEnabled(GhostModuleData.Entry entry, boolean automatic) {
        return automatic && GhostModuleCombatState.available(entry);
    }

    /**
     * 获取该模块声明的声音能力。
     *
     * 默认没有声音能力，保证现有模块兼容。
     */
    default List<GhostSoundDefinition> getSounds() {
        return List.of();
    }

    /**
     * 这个能力对应的鬼。
     */
    default ResourceLocation id() { return getId(); }

    /**
     * 新获得这只鬼时的初始强度。
     *
     * 只在创建新实例时使用，已有实例的强度由宿主保存的模块数据提供。
     */
    default double initialStrength() {
        return getInitialData().intensity();
    }

    /** 默认实际强度与复苏进度成正比，可按模块重写。 */
    default double actualStrength(double essence, GhostRevival revival) {
        return essence * revival.fraction();
    }

    /** 每秒额外复苏量。一层鬼域与默认自然恢复合计 1200 秒满值。 */
    default double domainRevivalPerSecond(int layers) {
        return getMaxRevival() * (1.0 / 1200 - 1.0 / 5000) * layers;
    }

    /** 休眠期单独倒计时，默认每秒恢复一点。 */
    default double dormantRecoveryPerSecond() { return 1; }

    /** 返回当前可用层数，0 表示尚未解锁开域。 */
    default int unlockedDomainLayers(GhostRevival revival) {
        return revival.dormant() ? 0 : domainDefinition().map(d -> d.layered() ? GhostDomainGrowth.MAX_STACKS : 1).orElse(0);
    }

    /**
     * 玩家看到的鬼名称。
     *
     * 默认使用语言文件。
     */
    default Component displayName() {

        return Component.translatable(
                "module."
                        + id().getNamespace()
                        + "."
                        + id().getPath()
        );
    }

    /**
     * 灵异卡片的大图标。
     *
     * 返回 null 时使用默认占位图标。
     */
    default ResourceLocation iconTexture() {
        return null;
    }

    /**
     * 压制额度的小图标。
     *
     * 返回 null 时使用默认占位图标。
     */
    default ResourceLocation suppressionIconTexture() {
        return null;
    }



    /**
     * 修改驭鬼者的非灵异伤害减免。
     *
     * 默认不修改。
     */
    default double modifyNonSupernaturalDamageReduction(
            double currentReduction
    ) {

        return currentReduction;
    }

    /**
     * 修改驭鬼者的非灵异伤害减免上限。
     *
     * 默认上限为90%。
     */
    default double modifyNonSupernaturalDamageReductionCap(
            double currentCap
    ) {

        return currentCap;
    }

    /**
     * 修改驭鬼带来的生命上限加成。
     */
    default double modifyMaxHealthBonus(
            double currentBonus
    ) {

        return currentBonus;
    }

    /**
     * 这个鬼的灵异分类。
     *
     * <p>
     * 用于描述鬼的本质、存在形态以及具体灵异特征。
     * </p>
     */
    default GhostClassification classification() {

        return GhostClassification.empty();
    }

    /**
     * 这个鬼的灵异能够压制的目标分类。
     *
     * <p>
     * 用于描述这个鬼的灵异规则可以针对哪些类型的存在。
     * </p>
     */
    default GhostClassification suppressionTargets() {

        return GhostClassification.empty();
    }

    /**
     * 判断这个鬼的灵异是否能够压制目标鬼。
     *
     * <p>
     * 只要自身的压制目标 Tag 与目标鬼的分类 Tag
     * 存在至少一个交集，就认为可以进行压制。
     * </p>
     */
    default boolean canSuppress(
            GhostModule target
    ) {

        if (target == null) {
            return false;
        }

        GhostClassification targets =
                suppressionTargets();

        GhostClassification targetClassification =
                target.classification();

        for (GhostTag tag : targets.tags()) {

            if (targetClassification.has(tag)) {
                return true;
            }
        }

        return false;
    }

    /**
     * 可分配压制单位数量。
     *
     * 默认没有压制资源。
     */
    default int suppressionUnits() {
        return 0;
    }

    /**
     * 每单位压制资源对应多少基础灵异强度。
     *
     * 默认100。
     */
    default double suppressionUnitStrength() {
        return 100.0D;
    }

    /**
     * 自身压制目标时的效率。
     *
     * 默认 90%。
     */
    default double suppressionEfficiency(
            GhostModule target
    ) {
        return 0.9D;
    }

    /**
     * 被目标反向限制时的效率。
     *
     * 默认是正向的一半。
     */
    default double reverseSuppressionEfficiency(
            GhostModule target
    ) {
        return suppressionEfficiency(target) * 0.5D;
    }


}
