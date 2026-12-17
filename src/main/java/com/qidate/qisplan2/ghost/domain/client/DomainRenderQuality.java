package com.qidate.qisplan2.ghost.domain.client;

import com.qidate.qisplan2.core.QisConfig;

/** 画质只决定选用哪组声明，降级策略由具体效果提供。 */
public final class DomainRenderQuality {
    private DomainRenderQuality() {}

    /** 保留诊断用的安全模式，只有显式指定时才禁用整个大气后处理。 */
    private static final boolean SAFE = "safe".equalsIgnoreCase(System.getProperty("qisplan2.domainFlames"));
    public static boolean atmosphere() { return !SAFE; }

    /** 配置保存后下一帧重新选择已加载的程序，无需重新进入世界。 */
    public static boolean full() {
        return !SAFE && !QisConfig.CLIENT.LIGHTWEIGHT_DOMAIN_RENDERING.get();
    }

}
