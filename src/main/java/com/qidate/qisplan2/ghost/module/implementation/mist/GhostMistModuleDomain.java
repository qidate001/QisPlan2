package com.qidate.qisplan2.ghost.module.implementation.mist;

import com.qidate.qisplan2.ghost.module.component.GhostSuppressionAura;
import com.qidate.qisplan2.ghost.module.domain.GhostDomainDefinition;
import com.qidate.qisplan2.ghost.module.domain.GhostDomainAtmosphere;
import com.qidate.qisplan2.ghost.domain.shape.SphereDomainShape;
import com.qidate.qisplan2.ghost.module.domain.GhostDomainGrowth;
import java.util.List;

/** GhostMist 的鬼域组件：声明形态、规则能力和框架几何；只随完整模块注册。 */
public final class GhostMistModuleDomain {
    private GhostMistModuleDomain() {}
    /** 定义不可变，可被所有宿主实例共享；实例状态仍放在模块数据中。 */
    public static final GhostDomainDefinition DEFINITION = new GhostDomainDefinition(80, 1, true, SphereDomainShape::new,
                true, false, 20, true, true,
                List.of(new GhostDomainAtmosphere(.78F, .80F, .80F, 0, 0, 0, .045F, 1, 12)))
                    .withGrowth(GhostDomainGrowth.STANDARD)
                    .withSuppression(new GhostSuppressionAura(1,1));
}
