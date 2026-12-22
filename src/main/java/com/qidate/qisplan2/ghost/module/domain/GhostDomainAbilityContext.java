package com.qidate.qisplan2.ghost.module.domain;
import com.qidate.qisplan2.ghost.module.event.ModuleTickEvent;

import com.qidate.qisplan2.ghost.module.component.GhostComponentContext;

import com.qidate.qisplan2.ghost.module.component.GhostComponentState;

import com.qidate.qisplan2.ghost.module.environment.GhostWorldAccess;
import com.qidate.qisplan2.ghost.module.event.GhostEvent;
import net.minecraft.world.entity.LivingEntity;
import java.util.UUID;

/** 鬼域内部能力只读取覆盖事实与世界操作端口，无法取得来源的宿主类型。 */
public record GhostDomainAbilityContext(UUID domain, LivingEntity target, int grade,
        double strength, GhostEvent event, GhostWorldAccess world,
        GhostComponentState ruleState)
        implements GhostComponentContext {
    /** 鬼域能力和本体能力共用来源身体的占用。 */
    @Override public Object actionOwner(){return world==null?domain:world.actionOwner();}
    @Override public boolean actionSuppressed(){return world!=null&&world.actionSuppressed();}
    @Override public Object actionScope(){return world==null?domain:world.actionScope();}
    @Override public boolean actionAvailable() {
        return world == null || (world.present() && !world.revivalProgress().dormant() && world.domain().exists());
    }
    @Override public void abilitySucceeded() {
        if (world != null) world.componentAbilitySucceeded(event instanceof ModuleTickEvent);
    }
}
