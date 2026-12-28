package com.qidate.qisplan2.ghost.module.ability;
import com.qidate.qisplan2.ghost.module.event.ModuleTickEvent;

/**
 * 灵异能力的复苏刺激声明。
 *
 * 描述能力调用对所属厉鬼模块复苏值产生的影响，
 * 不负责直接修改模块实例状态。
 */
public record GhostAbilityStimulation(
        double revivalAmount,
        Timing timing
) {

    /**
     * 复苏刺激的结算时机。
     */
    public enum Timing {

        /**
         * 能力通过执行条件检查并被接受时结算。
         */
        ON_ACCEPTED,

        /**
         * 能力效果明确成功后结算。
         */
        ON_EFFECT_SUCCESS,

        /**
         * 能力运行到约定的特定阶段后结算。
         */
        MANUAL_CHECKPOINT
    }

    public GhostAbilityStimulation {
        if (!Double.isFinite(revivalAmount)
                || revivalAmount < 0.0D) {
            throw new IllegalArgumentException(
                    "Revival stimulation must be finite and non-negative"
            );
        }

        if (timing == null) {
            throw new NullPointerException("timing");
        }
    }

    /** 额外点选代价。短时间连用和受影响目标数等附加量均在执行器接受时结算。 */
    public record Activation(double base, double repeated, int interval,
                             java.util.function.ToDoubleFunction<GhostAbilityContext> extra) {
        public Activation(double base) { this(base, base, 0, c -> 0); }

        GhostAbilityStimulation accepted(GhostAbilityContext context) {
            double amount = base + extra.applyAsDouble(context);
            if (interval > 0) {
                var module = context.getModuleContext();
                var state = module.getCustomData();
                long now = module.world().gameTime();
                long last = state.getLong("lastDirectUse");
                if (state.contains("lastDirectUse") && now >= last && now - last < interval)
                    amount += repeated - base;
                state.putLong("lastDirectUse", now);
                module.setCustomData(state);
            }
            return new GhostAbilityStimulation(amount, Timing.ON_ACCEPTED);
        }
    }

    /** 每次成功调用的基础代价，持续一秒的逐刻行为合计一次。 */
    public static GhostAbilityStimulation standard(GhostAbilityContext context) {
        boolean ticking = context != null && (context.event() instanceof ModuleTickEvent
                || context.source() == GhostAbilityContext.Source.CONTINUATION && context.event() == null);
        return new GhostAbilityStimulation(standardAmount(ticking), Timing.ON_EFFECT_SUCCESS);
    }

    public static double standardAmount(boolean ticking) {
        return ticking ? 0.0005 : 0.01;
    }
}
