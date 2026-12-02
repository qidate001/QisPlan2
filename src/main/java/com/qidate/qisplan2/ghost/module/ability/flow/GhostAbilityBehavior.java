package com.qidate.qisplan2.ghost.module.ability.flow;

/** 能力的行为声明。定义无实例状态，进度和干扰状态保存在 Session 中。 */
public interface GhostAbilityBehavior<C> {
    enum Step { RUNNING, READY, INTERRUPTED, CANCELLED }
    /** 本行为是否排他占用实际宿主身体。 */
    default boolean occupiesBody() { return false; }
    /** 正常执行入口；READY 表示可以获取目标并提交结果。 */
    Step advance(C context, GhostAbilityFlow.Progress progress);
    /** 被干扰期间的表现；不能在这里执行结果或重付代价。 */
    default void interrupted(C context, GhostAbilityFlow.Progress progress) {}
    /** 活跃期间每步维持占用姿态；包括被干扰而无法推进的步骤。 */
    default void maintain(C context, GhostAbilityFlow.Progress progress) {}
    /** 无论成功、取消或异常都调用，释放行为自身申请的资源。 */
    default void finish(C context, boolean completed) {}
    /** 不需要前摇的能力也明确经过行为阶段。 */
    static <C> GhostAbilityBehavior<C> instant() { return (context, progress) -> Step.READY; }
}
