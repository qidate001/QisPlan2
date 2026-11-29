package com.qidate.qisplan2.ghost.module.process;

import com.qidate.qisplan2.ghost.module.GhostModuleContext;
import java.util.Set;
import java.util.UUID;

/** 厉鬼声明自己参与哪些过程以及保护谁，运行时建立目标与阶段索引。 */
public interface GhostProcessInterceptor {
    Set<GhostProcess.Stage> stages();
    UUID target(GhostModuleContext context);
    void intercept(GhostModuleContext context, GhostProcess process);
}
