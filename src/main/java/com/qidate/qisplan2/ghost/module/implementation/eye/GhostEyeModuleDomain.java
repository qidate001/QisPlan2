package com.qidate.qisplan2.ghost.module.implementation.eye;

import com.qidate.qisplan2.ghost.module.component.GhostSuppressionAura;
import com.qidate.qisplan2.ghost.module.domain.DomainTint;
import java.util.List;
import com.qidate.qisplan2.ghost.module.domain.GhostDomainDefinition;
import com.qidate.qisplan2.ghost.module.domain.GhostDomainAtmosphere;
import com.qidate.qisplan2.ghost.domain.shape.SphereDomainShape;

/** GhostEye 的鬼域组件：声明形态、规则能力和框架几何；只随完整模块注册。 */
public final class GhostEyeModuleDomain {
    private GhostEyeModuleDomain() {}
    /** 定义不可变，可被所有宿主实例共享；实例状态仍放在模块数据中。 */
    public static final GhostDomainDefinition DEFINITION = new GhostDomainDefinition(80, 1, true, SphereDomainShape::new,
                true, true, 20, true, true, List.of(new GhostDomainAtmosphere(1,0,0), new DomainTint(.25F,.10F,.65F,0))).withLayering(true).withSuppression(new GhostSuppressionAura(5,1));
}
