package com.qidate.qisplan2.ghost.module.ability;

import com.qidate.qisplan2.ghost.module.GhostModule;
import com.qidate.qisplan2.ghost.module.GhostMedium;
import com.qidate.qisplan2.ghost.module.GhostModuleHost;
import com.qidate.qisplan2.ghost.module.GhostRevival;
import com.qidate.qisplan2.ghost.module.composition.GhostModuleComposition;
import com.qidate.qisplan2.ghost.module.composition.InheritedGhostAbility;
import net.minecraft.resources.ResourceLocation;
import java.util.List;

/** 统一读取模块声明的能力与媒介，不再偷偷追加玩家专用能力。 */
public final class GhostAbilityDefinitions {
    /** 工具类不实例化。 */
    private GhostAbilityDefinitions() {}

    /** 所有调用渠道使用模块声明的真实能力列表。 */
    public static List<GhostAbility> abilities(GhostModule module) { return List.copyOf(module.getAbilities()); }

    /** 实例目录包含稳定寻址的继承能力，模块声明本身仍保持不可变。 */
    public static List<GhostAbility> abilities(GhostModuleHost host, GhostModule module) {
        return GhostModuleComposition.abilities(host,module);
    }

    /** 轮盘、面板和执行器使用同一判定。继承能力只看原声明方的门槛。 */
    public static boolean unlocked(GhostModuleHost host, ResourceLocation id, GhostAbility ability, GhostRevival revival) {
        var owner = ability instanceof InheritedGhostAbility inherited ? inherited.child().componentId() : id;
        return revival.allows(host, owner) && ability.unlocked(revival);
    }

    /** 媒介只属于本次调用的能力；模块不再提供顶级媒介或隐式继承。 */
    public static List<GhostMedium> media(GhostModule module, GhostAbilityContext context) {
        return List.copyOf(context.getAbility().media(context));
    }
}
