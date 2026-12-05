package com.qidate.qisplan2.ghost.curse;

import com.qidate.qisplan2.ghost.module.component.GhostComponentContext;

import com.qidate.qisplan2.ghost.module.component.GhostComponentState;

import com.qidate.qisplan2.ghost.module.event.GhostEvent;
import com.qidate.qisplan2.ghost.module.influence.GhostAttackContext;
import java.util.UUID;
import net.neoforged.neoforge.server.ServerLifecycleHooks;

/** 持续诅咒能力的语义上下文。无宿主引用，强度和对象来自独立诅咒实例。 */
public record CurseAbilityContext(UUID instance, UUID target, double strength, GhostEvent event,
        GhostAttackContext incoming, Runnable remove, Runnable advance) implements GhostComponentContext {
    /** 诅咒自身是独立的能力执行来源，不借用受诅咒者身体。 */
    @Override public Object actionOwner(){return instance;}
    @Override public Object actionScope(){var server=ServerLifecycleHooks.getCurrentServer();return server==null?instance:server;}
    @Override public boolean actionAvailable(){var server=ServerLifecycleHooks.getCurrentServer();if(server==null)return true;var curse=CurseManager.get(instance);return curse!=null;}
    /** 沉寂不会销毁已开始的行为，诅咒恢复运行后继续。 */
    @Override public boolean actionSuppressed(){var server=ServerLifecycleHooks.getCurrentServer();var curse=CurseManager.get(instance);return server!=null&&curse!=null&&curse.status(server)==Curse.Status.DORMANT;}
    /** 通过实例 ID 获取状态端口；定义不会持有全局共享的可变阶段。 */
    @Override public GhostComponentState ruleState() {
        var curse=CurseManager.get(instance);
        if(curse==null)throw new IllegalStateException("Curse instance no longer exists");
        return curse.ruleState();
    }
}
