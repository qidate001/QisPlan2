package com.qidate.qisplan2.ghost.module.implementation.fire;

import com.qidate.qisplan2.ghost.domain.shape.SphereDomainShape;
import com.qidate.qisplan2.ghost.module.component.GhostSuppressionAura;
import com.qidate.qisplan2.ghost.module.domain.GhostDomainAtmosphere;
import com.qidate.qisplan2.ghost.module.domain.GhostDomainDefinition;
import com.qidate.qisplan2.ghost.module.domain.GhostDomainFlames;
import java.util.List;

/** 鬼火的鬼域身体：青绿火幕和常态压制，完全通过声明接入通用运行器。 */
public final class GhostFireModuleDomain {
    private GhostFireModuleDomain() {}
    /**
     * 默认三级且不分层，不采用强度成长；复苏后自动展开。
     * 零染色、零雾密度使天空保留细节，仅火舌发光；颜色仍参与融合。
     * 灼烧是灵异压制，采用有效强度，不造成原版火焰伤害或点燃地形。
     */
    public static final GhostDomainDefinition DEFINITION = new GhostDomainDefinition(
            48,3,true,SphereDomainShape::new,true,false,0,true,true,
            List.of(new GhostDomainAtmosphere(.25F,1F,.65F,0,0,0,0,0,8),
                    new GhostDomainFlames(1F,.22F,1F)))
            .withSuppression(new GhostSuppressionAura(1,1));
}
