package com.qidate.qisplan2.ghost.module.domain;

/** 仅参与空间调色。颜色不隐含染色、体积雾或发光。 */
public record GhostDomainAtmosphere(float red,float green,float blue) implements GhostDomainEffect {
    public GhostDomainAtmosphere {
        GhostDomainVisualEffect.validate(red,green,blue);
        if(red>1 || green>1 || blue>1)throw new IllegalArgumentException("Invalid domain color");
    }
}
