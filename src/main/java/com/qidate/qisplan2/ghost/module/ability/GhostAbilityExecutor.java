package com.qidate.qisplan2.ghost.module.ability;

import com.qidate.qisplan2.ghost.domain.GhostDomainInfluenceScope;
import com.qidate.qisplan2.ghost.module.*;
import java.util.List;

import com.qidate.qisplan2.ghost.module.composition.InheritedGhostAbility;
import com.qidate.qisplan2.ghost.module.form.GhostPower;
import java.util.Objects;
import com.qidate.qisplan2.ghost.module.ability.flow.GhostAbilityActions;
import com.qidate.qisplan2.ghost.module.host.GhostAbilityHostAccess;
import com.qidate.qisplan2.ghost.module.host.GhostBalanceUse;

/**
 * 统一的厉鬼能力执行器。
 *
 * 负责检查模块有效性、媒介限制和能力执行条件，
 * 并统一处理能力产生的复苏刺激。
 */
public final class GhostAbilityExecutor {

    /**
     * 禁止外部实例化此工具类；功能统一通过静态入口调用。
     */
    private GhostAbilityExecutor() {}

    /**
     * 尝试执行能力。
     *
     * @return true 表示能力的执行方法已被调用；
     *         false 表示能力未执行。
     */
    public static boolean tryExecute(GhostAbilityContext context) {
        return execute(context, false);
    }

    /**
     * 玩家交互需要实际效果结果，以决定是否消费本次交互。
     * 与规则调用共用完整校验和刺激结算，仅返回语义不同。
     */
    public static boolean tryExecuteWithResult(GhostAbilityContext context) {
        return execute(context, true);
    }

    /**
     * 执行统一能力流水线：检查模块、媒介和能力条件，按时机结算刺激并执行效果。
     * returnEffectResult 决定返回实际效果结果，还是返回调用是否被接受。
     */
    private static boolean execute(GhostAbilityContext context, boolean returnEffectResult) {
        return GhostBalanceUse.preview(context.host(),context.moduleId(),
                () -> execute(context, returnEffectResult, false));
    }

    /** 裁决获准后通过私有标记重入校验，不再次提交同一影响，也不让调用方绕过裁决。 */
    private static boolean execute(GhostAbilityContext request, boolean returnEffectResult, boolean adjudicated) {
        Objects.requireNonNull(request, "request");


        // 同一次同步校验只解析一次能力目录。跨 tick 的行为仍重新读取实例声明。
        var ability = request.findAbility();
        if (!request.isModuleAvailable(ability)) {
            return false;
        }

        // 继承入口只负责寻址；原能力独立支付代价、检查媒介并使用自己的状态。
        if (ability instanceof InheritedGhostAbility inherited){
            var child = inherited.resolve(request);
            return child!=null&&execute(child,returnEffectResult);
        }

        var context = request.withParameters(ability.executionParameters(request));
        GhostModule module = GhostModuleRegistry.get(context.moduleId());

        if (module == null) {
            return false;
        }

        // 检查该模块声明的全部媒介。
        List<GhostMedium> media = List.copyOf(ability.media(context));

        for (GhostMedium medium : media) {
            if (!context.isModuleAvailable(ability)) {
                return false;
            }

            if (!medium.allows(context)) {
                return false;
            }
        }

        // 获取能力定义并检查执行条件。
        if (!context.isModuleAvailable(ability)) {
            return false;
        }


        if (context.source() == GhostAbilityContext.Source.POSSESSION && !ability.isPublicSkill()) return false;
        if ((ability.domainBound() && !context.getModuleContext().world().domain().exists()) || !ability.canExecute(context)) {
            return false;
        }

        // 检查前置条件判断期间模块是否被移除。
        if (!context.isModuleAvailable(ability)) {
            return false;
        }

        if (ability.flow().behavior().occupiesBody()
                && GhostAbilityActions.occupied(GhostAbilityHostAccess.owner(context.host()))) return false;

        // 主动调用不触发规则，但必须经过能力声明的灵异裁决。
        // 规则已有共享事件会话；不重复裁决。复苏刺激也只在获准后结算一次。
        if (!adjudicated && (context.source() == GhostAbilityContext.Source.POSSESSION || context.source() == GhostAbilityContext.Source.CONTINUATION)) {
            GhostAbilityInfluence influence = ability.activeInfluence(context);
            if (influence != null) return influence.execute(context,
                    () -> execute(context, returnEffectResult, true));
        }

        double powerCost=ability.powerCost(context);
        if (!GhostPower.canSpend(context.getModuleContext(),powerCost)) return false;

        // 入口只影响调用权限和裁决。相同能力的代价、结算时机与连用窗口始终相同。
        var declared = Objects.requireNonNull(ability.getStimulation(context), "Ability stimulation");
        var stimulation = declared.revivalAmount() > 0 ? declared : GhostAbilityStimulation.standard();
        var timing = stimulation.timing();
        long startedAt = stimulation.trackUse() ? context.getModuleContext().world().gameTime() : 0;

        // ON_ACCEPTED：能力被接受执行后结算。
        // 在调用能力效果前结算，避免效果执行失败或提前返回
        // 导致已经接受执行的能力无法产生刺激。
        if (timing
                == GhostAbilityStimulation.Timing.ON_ACCEPTED) {
            stimulation.recordUse(context, startedAt);
            applyStimulation(context, stimulation);
        }

        // 创建实际执行上下文。
        GhostAbilityContext executionContext = context;

        if (timing == GhostAbilityStimulation.Timing.MANUAL_CHECKPOINT) {
            executionContext = context.withStimulationCheckpoint(createManualCheckpoint(context, stimulation));
        }

        // 行为可以跨 tick：结算绑定本次会话，受干扰时不重复扣款或重新施加刺激。
        var runningContext=executionContext;
        var flow=ability.flow();
        var use = new GhostBalanceUse(context.host(),context.moduleId());
        boolean accepted = GhostAbilityActions.start(GhostAbilityHostAccess.scope(context.host()),
                GhostAbilityHostAccess.owner(context.host()),flow,runningContext,
                () -> context.host().carriesModule(context.moduleId()) && GhostAbilityHostAccess.alive(context.host())
                        && (!ability.domainBound() || context.getModuleContext().world().domain().exists())
                        && (context.isActionSuppressed() ? context.unlocked(context.findAbility()) : (context.isModuleAvailable()
                        && GhostAbilityDefinitions.media(module,context).stream().allMatch(m->m.allows(context))
                        && GhostPower.canSpend(context.getModuleContext(),powerCost))),
                () -> context.isModuleAvailable() && GhostAbilityHostAccess.alive(context.host())
                        && (!ability.domainBound() || context.getModuleContext().world().domain().exists()),
                context::isActionSuppressed,
                success -> {
                    use.finish(success);
                    if (success && timing == GhostAbilityStimulation.Timing.ON_EFFECT_SUCCESS
                            && context.host().hasModule(context.moduleId())) {
                        stimulation.recordUse(context, startedAt);
                        applyStimulation(context,stimulation);
                    }
                    if (success && context.host().hasModule(context.moduleId())) GhostPower.spend(context.getModuleContext(),powerCost);
                }, returnEffectResult);
        if (accepted) use.started();
        return accepted;
    }

    /**
     * 尝试结算一次能力带来的复苏刺激。
     *
     * 只有同时满足以下条件，才允许修改复苏值：
     * 1. 模块仍然可用。
     * 2. 宿主允许能力刺激修改复苏值。
     * 3. 模块自身的复苏策略允许本次刺激结算。
     * 4. 刺激值大于零时，宿主能够成功执行复苏值修改。
     *
     * 本方法只负责复苏刺激结算，不负责执行能力效果，
     * 也不负责改变模块的沉睡状态或死机状态。
     */
    private static boolean applyStimulation(GhostAbilityContext context, GhostAbilityStimulation stimulation) {
        // 成功后媒介或状态可能已经改变，结算只要求来源实例仍存在。
        if (!context.host().hasModule(context.moduleId())) {
            return false;
        }

        // 不可变宿主不接受能力刺激。
        if (!context.host().allowsAbilityRevivalStimulation() || !(context.host() instanceof GhostModuleDataModifier)) {
            return false;
        }

        // 获取模块定义。
        GhostModule module = GhostModuleRegistry.get(context.moduleId());

        if (module == null) {
            return false;
        }

        // 检查模块自身的复苏策略。
        GhostRevivalPolicy policy = module.getRevivalPolicy();

        if (policy == null || !policy.allowsStimulation(context, stimulation)) {
            return false;
        }

        // 零刺激不需要修改复苏值。
        if (stimulation.revivalAmount() <= 0.0D) {
            return true;
        }

        // 由统一上下文负责修改复苏值。
        return context.getModuleContext().addRevival(
                stimulation.revivalAmount()
        );
    }

    /**
     * 为手动检查点创建一次性结算处理器。
     *
     * 每次能力调用拥有独立的结算标记。
     * 同一次调用即使重复请求检查点，也只会尝试结算一次。
     *
     * 只有模块仍然存在时才提交刺激。
     */
    private static Runnable createManualCheckpoint(GhostAbilityContext context, GhostAbilityStimulation stimulation) {
        boolean[] settled = {false};

        return () -> {
            if (settled[0]) {
                return;
            }

            // 先标记，避免结算过程重入导致重复提交。
            settled[0] = true;

            applyStimulation(context, stimulation);
        };
    }

    /**
     * 检查能力当前是否具备执行资格，并准备一个延迟执行任务。
     *
     * 返回 null：当前不能执行。
     * 返回 Runnable：调用方可以在裁决通过后执行该任务。
     *
     * 延迟任务执行时会再次经过 tryExecute()，
     * 因此不会绕过原有的模块、媒介和能力检查。
     */
    public static Runnable prepareDeferred(GhostAbilityContext context) {
        if (context == null) return null;
        return GhostBalanceUse.preview(context.host(),context.moduleId(),() -> prepare(context));
    }

    private static Runnable prepare(GhostAbilityContext context) {
        if (!context.isModuleAvailable()) {
            return null;
        }

        GhostModule module =
                GhostModuleRegistry.get(context.moduleId());

        if (module == null) {
            return null;
        }

        // 保留现有媒介许可检查。
        for (GhostMedium medium : GhostAbilityDefinitions.media(module, context)) {
            if (!medium.allows(context)) {
                return null;
            }
        }

        // 保留现有能力可执行性检查。
        GhostAbility ability = context.getAbility();

        if (ability == null || (context.source() == GhostAbilityContext.Source.POSSESSION && !ability.isPublicSkill()) || !ability.canExecute(context)) {
            return null;
        }

        // 仅准备任务，不在此处执行能力效果。
        return GhostDomainInfluenceScope.capture(() -> tryExecute(context));
    }
}