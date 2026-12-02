package com.qidate.qisplan2.ghost.module.ability.flow;

import java.util.List;

/** 目标声明的空值处理，不重新查询世界，不执行结果。 */
public final class GhostAbilityTargets {
    private GhostAbilityTargets(){}
    public static List<GhostEffectTarget> one(GhostEffectTarget target){return target==null?List.of():List.of(target);}
}
