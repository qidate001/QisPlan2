package com.qidate.qisplan2.ghost.module.ability;
import com.qidate.qisplan2.ghost.module.GhostRevival;

import java.util.UUID;
import com.qidate.qisplan2.ghost.module.influence.GhostInfluenceExecution;
import com.qidate.qisplan2.ghost.module.GhostModule;
import com.qidate.qisplan2.ghost.module.GhostModuleCombatState;
import com.qidate.qisplan2.ghost.module.GhostModuleContext;
import com.qidate.qisplan2.ghost.module.GhostModuleHost;
import com.qidate.qisplan2.ghost.module.GhostModuleRegistry;
import com.qidate.qisplan2.ghost.module.event.GhostEvent;
import net.minecraft.resources.ResourceLocation;

import com.qidate.qisplan2.ghost.module.suppression.GhostSuppressionState;
import java.util.Objects;

/**
 * 单次能力调用的上下文。
 *
 * 描述本次能力调用对应的模块、能力、调用来源和事件。
 *
 * 上下文同时提供显式的复苏刺激检查点接口。
 * 检查点本身不直接修改模块数据，而是将结算请求交给
 * 当前执行器创建的执行会话处理。
 *
 * 未绑定执行会话的上下文，其检查点调用不会产生效果。
 */
public final class GhostAbilityContext {
    private final GhostModuleHost host;
    private final ResourceLocation moduleId;
    private final ResourceLocation abilityId;
    private final Source source;
    private final GhostEvent event;
    private final Runnable stimulationCheckpoint;
    private final GhostAbilityParameters parameters;

    GhostModuleHost host() { return host; }
    public ResourceLocation moduleId() { return moduleId; }
    public ResourceLocation abilityId() { return abilityId; }
    // 调用凭据只供执行器使用。组成转发时原样继承，模块拿不到来源枚举。
    Source source() { return source; }

    public GhostAbilityContext forComponent(com.qidate.qisplan2.ghost.module.composition.InheritedGhostAbility inherited) {
        if (!abilityId.equals(inherited.getId()) || host instanceof com.qidate.qisplan2.ghost.module.composition.GhostCompositionView) return null;
        var child = new com.qidate.qisplan2.ghost.module.composition.GhostCompositionView(host,moduleId,inherited.componentId());
        if (!child.hasModule(inherited.componentId())) return null;
        var entry = child.entry();
        return entry == null ? null : new GhostAbilityContext(child, entry.id(), inherited.original().getId(),
                source, event, () -> {}, parameters);
    }
    public GhostEvent event() { return event; }
    public GhostAbilityParameters parameters() { return parameters; }

    /** 读取指定目标本次效果的最终强度；未处于裁决回调时使用调用方提供的原始值。 */
    public double resolvedIntensity(UUID target, double original) {
        var attack = GhostInfluenceExecution.resolvedAttack(target);
        return attack == null ? original : attack.remainingIntensity();
    }

    /**
     * 能力调用来源。
     */
    public enum Source {

        /** 由厉鬼规则触发。*/
        RULE,

        /** 由实体行为直接调用，不要求存在语义事件。 */
        BEHAVIOR,

        /** 已由公开技能启动的可信持续流程，可调用私有能力；网络不能指定此来源。 */
        CONTINUATION,

        /** 由驭鬼者直接点选或热键调用，只允许公开技能。 */
        POSSESSION
    }

    /**
     * 保留原有五参数构造方式。
     *
     * 通过此构造方式创建的上下文不绑定复苏刺激检查点。
     * 只有执行器创建的执行上下文才能请求检查点结算。
     */
    public GhostAbilityContext(
            GhostModuleHost host,
            ResourceLocation moduleId,
            ResourceLocation abilityId,
            Source source,
            GhostEvent event
    ) {
        this(
                host,
                moduleId,
                abilityId,
                source,
                event,
                () -> {
                    // 未绑定执行会话时，不执行任何结算。
                }
        );
    }

    /** 兼容无显式能力参数的既有调用。 */
    public GhostAbilityContext(GhostModuleHost host, ResourceLocation moduleId,
            ResourceLocation abilityId, Source source, GhostEvent event, Runnable checkpoint) {
        this(host, moduleId, abilityId, source, event, checkpoint, null);
    }

    public GhostAbilityContext(GhostModuleHost host,
            ResourceLocation moduleId,
            ResourceLocation abilityId,
            Source source,
            GhostEvent event,
            Runnable stimulationCheckpoint,
            GhostAbilityParameters parameters) {
        this.host = host;
        this.moduleId = moduleId;
        this.abilityId = abilityId;
        this.source = source;
        this.event = event;
        this.stimulationCheckpoint = stimulationCheckpoint;
        Objects.requireNonNull(host, "host");
        Objects.requireNonNull(moduleId, "moduleId");
        Objects.requireNonNull(abilityId, "abilityId");
        Objects.requireNonNull(source, "source");
        Objects.requireNonNull(
                stimulationCheckpoint,
                "stimulationCheckpoint"
        );

        if (!host.hasModule(moduleId)) {
            throw new IllegalArgumentException(
                    "Host does not contain module: " + moduleId
            );
        }

        GhostModule module = GhostModuleRegistry.get(moduleId);

        if (module == null) {
            throw new IllegalArgumentException(
                    "Unknown ghost module: " + moduleId
            );
        }

        var definition = GhostAbilityDefinitions.abilities(host,module).stream()
                .filter(ability -> ability.getId().equals(abilityId)).findFirst().orElse(null);

        if (definition == null) {
            throw new IllegalArgumentException(
                    "Module does not define ability: "
                            + moduleId + "/" + abilityId
            );
        }
        // 输入桥知道请求者，能力只取得声明过的交互对象和数值。无参技能连空包装也不保留。
        if (parameters instanceof GhostInvocationParameters input && !definition.needsRecipient()) {
            this.parameters = input.number() == null ? null : new GhostInvocationParameters(null, input.number());
        } else {
            this.parameters = parameters;
        }
    }

    /** 给单次执行绑定输入，复用原调用凭据，不把绑定结果写回预览或延迟请求。 */
    GhostAbilityContext withParameters(GhostAbilityParameters bound) {
        return parameters == bound ? this : new GhostAbilityContext(host, moduleId, abilityId, source, event,
                stimulationCheckpoint, bound);
    }

    /** 取消时来源可能已经死亡、脱离或被移除。只有仍存在的模块才能执行依赖模块的收尾。 */
    public void ifModulePresent(java.util.function.Consumer<GhostModuleContext> cleanup) {
        if (host.hasModule(moduleId)) cleanup.accept(getModuleContext());
    }

    /**
     * 获取当前模块的上下文。
     */
    public GhostModuleContext getModuleContext() {
        return new GhostModuleContext(host, moduleId, source == Source.RULE || source == Source.BEHAVIOR);
    }

    /**
     * 当前模块是否允许本次来源的调用。
     *
     * 上下文创建后，模块仍可能被移除，
     * 因此不能仅凭上下文创建成功就认定模块一直有效。
     * 自动规则和行为还要求模块未死机；玩家主动调用不受规则死机限制。
     */
    /** 运行中的行为与新调用共用技能压制线。 */
    public boolean isActionSuppressed() {
        boolean controlled=host.controlsIntrinsicModules()
                && (source==Source.POSSESSION || source==Source.CONTINUATION);
        return !permitted(host.suppression(moduleId), controlled);
    }

    private boolean permitted(GhostSuppressionState state, boolean controlled) {
        if (state.canUseAbility(controlled)) return true;
        var module = GhostModuleRegistry.get(moduleId);
        if (module == null || !host.hasModule(moduleId)) return false;
        for (var ability : GhostAbilityDefinitions.abilities(host, module)) {
            if (ability.getId().equals(abilityId))
                return state.canUseAbility(controlled, GhostStrengthEstimate.forAbility(host, moduleId, ability));
        }
        return false;
    }

    GhostAbility findAbility() {
        var type = GhostModuleRegistry.get(moduleId);
        if (type == null || !host.hasModule(moduleId)) return null;
        for (var ability : GhostAbilityDefinitions.abilities(host,type))
            if (ability.getId().equals(abilityId)) return ability;
        return null;
    }

    boolean unlocked(GhostAbility ability) {
        if (ability == null) return false;
        var revival = GhostRevival.of(host, moduleId);
        return GhostAbilityDefinitions.unlocked(host, moduleId, ability, revival);
    }

    public boolean isModuleAvailable() { return isModuleAvailable(findAbility()); }

    boolean isModuleAvailable(GhostAbility ability) {
        if (!unlocked(ability)) return false;
        // 死机禁用自动规则和行为，但不禁止驭鬼者主动调用；媒介仍由执行器检查。
        boolean controlled = host.controlsIntrinsicModules()
                && (source == Source.POSSESSION || source == Source.CONTINUATION);
        var suppression = host.suppression(moduleId);
        if (!permitted(suppression, controlled)
                || (source == Source.RULE && !suppression.canRunRules())
                || (source == Source.BEHAVIOR && !suppression.canAct())) return false;
        return host.carriesModule(moduleId) && host.getModules().stream().anyMatch(entry -> entry.id().equals(moduleId)
                && ((source == Source.POSSESSION || source == Source.CONTINUATION) || GhostModuleCombatState.available(entry)));
    }

    /**
     * 获取当前能力定义。
     */
    public GhostAbility getAbility() {
        GhostModule module = Objects.requireNonNull(
                GhostModuleRegistry.get(moduleId),
                "Unknown ghost module: " + moduleId
        );

        return GhostAbilityDefinitions.abilities(host,module).stream()
                .filter(ability -> ability.getId().equals(abilityId))
                .findFirst()
                .orElseThrow(() -> new IllegalStateException(
                        "Ability definition disappeared: "
                                + moduleId + "/" + abilityId
                ));
    }

    /**
     * 请求结算本次能力声明的复苏刺激。
     *
     * 仅对绑定了有效执行会话的上下文有效。
     * 是否允许结算、是否已经结算以及实际增加多少复苏值，
     * 均由执行器负责决定。
     *
     * 对于 MANUAL_CHECKPOINT 能力，同一次调用可以到达多个
     * 检查点，但执行器只会接受第一次有效的结算请求。
     */
    public void checkpointStimulation() {
        stimulationCheckpoint.run();
    }

    /**
     * 创建绑定指定检查点处理器的执行上下文。
     *
     * 保留本次调用原有的宿主、模块、能力、来源和事件。
     * 不修改原上下文，也不共享其他调用的检查点状态。
     *
     * @param checkpoint 本次执行会话的检查点处理器
     * @return 新的执行上下文
     */
    GhostAbilityContext withStimulationCheckpoint(Runnable checkpoint) {
        return new GhostAbilityContext(
                host,
                moduleId,
                abilityId,
                source,
                event,
                checkpoint,
                parameters
        );
    }
}
