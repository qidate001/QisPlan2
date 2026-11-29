package com.qidate.qisplan2.ghost.module.ability;

import com.qidate.qisplan2.ghost.module.GhostModule;
import com.qidate.qisplan2.ghost.module.GhostMedium;
import java.util.List;

/** 统一读取模块声明的能力与媒介，不再偷偷追加玩家专用能力。 */
public final class GhostAbilityDefinitions {
    /** 工具类不实例化。 */
    private GhostAbilityDefinitions() {}

    /** 所有调用渠道使用模块声明的真实能力列表。 */
    public static List<GhostAbility> abilities(GhostModule module) { return List.copyOf(module.getAbilities()); }

    /** 媒介只属于本次调用的能力；模块不再提供顶级媒介或隐式继承。 */
    public static List<GhostMedium> media(GhostModule module, GhostAbilityContext context) {
        return List.copyOf(context.getAbility().media(context));
    }
}
