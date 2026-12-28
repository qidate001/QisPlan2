package com.qidate.qisplan2.ghost.module.ability;
import com.qidate.qisplan2.ghost.module.GhostModuleCustomDataModifier;

/**
 * 灵异能力的复苏刺激声明。
 *
 * 描述能力调用对所属厉鬼模块复苏值产生的影响，
 * 不负责直接修改模块实例状态。
 */
public record GhostAbilityStimulation(
        double revivalAmount,
        Timing timing,
        boolean trackUse
) {
    public GhostAbilityStimulation(double amount, Timing timing) {
        this(amount, timing, false);
    }

    // 沿用旧存档字段。该时间现在记录所有入口的上次使用，每个带连用代价的模块各自计时。
    private static final String LAST_USE = "lastDirectUse";
    private static final GhostAbilityStimulation STANDARD = new GhostAbilityStimulation(standardAmount(false), Timing.ON_EFFECT_SUCCESS);
    private static final GhostAbilityStimulation PER_TICK = new GhostAbilityStimulation(standardAmount(true), Timing.ON_EFFECT_SUCCESS);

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

    /** 连用只看上次接受时间。查询代价、预判与准备延迟任务都不能提前刷新计时。 */
    public static GhostAbilityStimulation repeated(GhostAbilityContext context, int interval,
                                                    double first, double repeat, double extra) {
        return repeated(context, interval, first, repeat, extra, Timing.ON_ACCEPTED);
    }

    /** 长前摇可在效果成功时才兑现代价，连用间隔仍按两次启动时间计算。 */
    public static GhostAbilityStimulation repeated(GhostAbilityContext context, int interval,
                                                    double first, double repeat, double extra, Timing timing) {
        var module = context.getModuleContext();
        var data = module.getData().customDataKeys(LAST_USE);
        long now = module.world().gameTime();
        long last = data.getLong(LAST_USE);
        boolean recent = data.contains(LAST_USE) && now >= last && now - last < interval;
        return new GhostAbilityStimulation((recent ? repeat : first) + extra, timing, true);
    }

    /** 到达结算时机才记录启动时刻，不可写宿主仍能执行能力。 */
    void recordUse(GhostAbilityContext context, long startedAt) {
        if (!trackUse || !(context.host() instanceof GhostModuleCustomDataModifier)) return;
        var module = context.getModuleContext();
        var data = module.getCustomData();
        data.putLong(LAST_USE, startedAt);
        module.setCustomData(data);
    }

    /** 一次释放和持续维持分别声明。由每刻事件触发的一次性释放仍按整次结算。 */
    public static GhostAbilityStimulation standard() { return STANDARD; }
    public static GhostAbilityStimulation perTick() { return PER_TICK; }

    public static double standardAmount(boolean ticking) {
        return ticking ? 0.0005 : 0.01;
    }
}
