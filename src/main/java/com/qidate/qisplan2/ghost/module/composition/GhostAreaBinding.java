package com.qidate.qisplan2.ghost.module.composition;

import com.qidate.qisplan2.ghost.module.domain.GhostDomainEffect;
import java.util.List;

/** 能力可接受持续范围的声明。只描述输入契约，不识别范围来自哪只厉鬼。 */
public record GhostAreaBinding(int interval,Target target,List<GhostDomainEffect> effects) {
    public enum Target { EACH_OCCUPANT, SOURCE }
    public GhostAreaBinding{if(interval<1)throw new IllegalArgumentException("Interval must be positive");effects=List.copyOf(effects);}
}
