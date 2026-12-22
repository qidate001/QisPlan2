package com.qidate.qisplan2.ghost.module.component;

/** 鬼域与诅咒共享的规则状态接口；状态归组件实例所有，不归程序定义所有。 */
public interface GhostComponentContext {
    /** 无物理身体的组件默认按实例占用；实际宿主适配器可提供共享身体身份。 */
    default Object actionOwner(){return this;}
    /** 调度范围由运行时注入，不由模块识别世界或宿主。 */
    default Object actionScope(){return this;}
    /** 延续前重新验证实例仍存在。 */
    default boolean actionAvailable(){return true;}

    /** 来源仍存在但受压制时，只暂停当前行为。 */
    default boolean actionSuppressed(){return false;}

    /** 获取当前组件实例的规则存储端口。 */
    GhostComponentState ruleState();

    /** 有持续来源的组件将成功的调用结算到所属模块。 */
    default void abilitySucceeded() {}
}
