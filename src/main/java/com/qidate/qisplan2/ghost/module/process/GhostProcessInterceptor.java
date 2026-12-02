package com.qidate.qisplan2.ghost.module.process;

import com.qidate.qisplan2.ghost.module.GhostModuleContext;
import java.util.Set;
import java.util.UUID;
import com.qidate.qisplan2.ghost.module.event.AbilityAffectEvent;

/** 厉鬼声明自己参与哪些过程以及保护谁，运行时建立目标与阶段索引。 */
public interface GhostProcessInterceptor {
    /** 目标被能力影响时的语义入口，独立于旧过程阶段。 */
    default void affect(GhostModuleContext context,AbilityAffectEvent event) {}
    Set<GhostProcess.Stage> stages();
    UUID target(GhostModuleContext context);
    void intercept(GhostModuleContext context, GhostProcess process);
}
