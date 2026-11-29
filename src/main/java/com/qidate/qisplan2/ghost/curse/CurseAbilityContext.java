package com.qidate.qisplan2.ghost.curse;

import com.qidate.qisplan2.ghost.module.component.GhostComponentContext;

import com.qidate.qisplan2.ghost.module.component.GhostComponentState;

import com.qidate.qisplan2.ghost.module.event.GhostEvent;
import com.qidate.qisplan2.ghost.module.influence.GhostAttackContext;
import java.util.UUID;

/** 持续诅咒能力的语义上下文。无宿主引用，强度和对象来自独立诅咒实例。 */
public record CurseAbilityContext(UUID instance, UUID target, double strength, GhostEvent event,
        GhostAttackContext incoming, Runnable remove, Runnable advance) implements GhostComponentContext {
    /** 通过实例 ID 获取状态端口；定义不会持有全局共享的可变阶段。 */
    @Override public GhostComponentState ruleState() {
        var curse=CurseManager.get(instance);
        if(curse==null)throw new IllegalStateException("Curse instance no longer exists");
        return curse.ruleState();
    }
}
