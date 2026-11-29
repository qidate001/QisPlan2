package com.qidate.qisplan2.ghost.module.component;

/** 鬼域与诅咒共享的规则状态接口；状态归组件实例所有，不归程序定义所有。 */
public interface GhostComponentContext {
    /** 获取当前组件实例的规则存储端口。 */
    GhostComponentState ruleState();
}
