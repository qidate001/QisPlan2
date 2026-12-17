package com.qidate.qisplan2.ghost.module.domain;

import net.minecraft.core.particles.ParticleOptions;

/** 对承载厉鬼的目标附加外观。目标筛选、分层与发送预算属于宿主层，模块只提供表现。 */
public interface GhostDomainTargetEffect extends GhostDomainEffect {
    /** 零强度等情况可直接关闭附着，不消耗粒子预算。 */
    default boolean active(){return true;}

    /** 将融合色与同步编号转换成粒子参数，不向模块暴露真实宿主。 */
    ParticleOptions particle(GhostDomainPalette.Color color,int trackingId);
}
