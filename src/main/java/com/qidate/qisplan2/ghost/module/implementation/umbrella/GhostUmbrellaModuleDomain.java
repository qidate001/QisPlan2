package com.qidate.qisplan2.ghost.module.implementation.umbrella;

import com.qidate.qisplan2.ghost.domain.shape.CylinderDomainShape;
import com.qidate.qisplan2.ghost.module.domain.DomainTint;
import com.qidate.qisplan2.ghost.module.domain.GhostDomainAtmosphere;
import com.qidate.qisplan2.ghost.module.domain.GhostDomainDefinition;
import com.qidate.qisplan2.ghost.module.domain.GhostDomainEffect;
import java.util.List;

/** GhostUmbrella 的鬼域组件：声明形态、规则能力和框架几何；只随完整模块注册。 */
public final class GhostUmbrellaModuleDomain {
    private GhostUmbrellaModuleDomain() {}
    /** 定义不可变，可被所有宿主实例共享；实例状态仍放在模块数据中。 */
    public static final GhostDomainDefinition DEFINITION = new GhostDomainDefinition(
                50,
                3,
                false,
                CylinderDomainShape::new,
                true,false,
                20,
                false,
                false,
                List.of(new GhostDomainAtmosphere(.12F,.12F,.12F), new DomainTint(.45F,.10F,.85F,0), GhostRainEffect.INSTANCE));

    /** 鬼伞提出的独立鬼雨表现。雨柱和雨声由专属客户端适配器实现，不增加通用框架开关。 */
    public enum GhostRainEffect implements GhostDomainEffect {
        INSTANCE
    }
}
