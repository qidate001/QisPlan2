package com.qidate.qisplan2.ghost.module.implementation.eye;

import com.qidate.qisplan2.ghost.module.form.GhostForm;
import com.qidate.qisplan2.ghost.module.form.GhostExistence;
import com.qidate.qisplan2.ghost.module.component.GhostSuppressionAura;
import com.qidate.qisplan2.ghost.module.ability.DefinedGhostAbility;
import com.qidate.qisplan2.ghost.module.ability.GhostDomainShortcut;
import com.qidate.qisplan2.ghost.bearing.SpiritualPart;
import com.qidate.qisplan2.ghost.corrosion.GhostCorrosion;
import com.qidate.qisplan2.ghost.module.GhostModule;
import com.qidate.qisplan2.ghost.module.data.GhostModuleInitialData;
import com.qidate.qisplan2.ghost.possession.classification.GhostClassification;
import com.qidate.qisplan2.ghost.possession.classification.GhostTag;
import java.util.Optional;
import java.util.List;
import java.util.ArrayList;
import com.qidate.qisplan2.ghost.module.domain.GhostDomainPanel;
import com.qidate.qisplan2.ghost.module.domain.GhostDomainPresets;
import com.qidate.qisplan2.ghost.module.domain.GhostDomainDefinition;
import com.qidate.qisplan2.ghost.module.domain.GhostDomainAtmosphere;
import com.qidate.qisplan2.ghost.domain.shape.SphereDomainShape;
import com.qidate.qisplan2.ghost.module.GhostMedium;
import com.qidate.qisplan2.ghost.module.ability.GhostAbility;
import com.qidate.qisplan2.ghost.module.ability.GhostAbilityContext;
import net.minecraft.resources.ResourceLocation;
import static com.qidate.qisplan2.ghost.module.implementation.eye.GhostEyeModule.ID;

/** GhostEye 的鬼域组件：声明形态、规则能力和框架几何；只随完整模块注册。 */
public final class GhostEyeModuleDomain {
    private GhostEyeModuleDomain() {}
    /** 定义不可变，可被所有宿主实例共享；实例状态仍放在模块数据中。 */
    public static final GhostDomainDefinition DEFINITION = new GhostDomainDefinition(80, 1, true, SphereDomainShape::new,
                true, true, 20, true, true, List.of(new GhostDomainAtmosphere(1, 0, 0, .25F, .10F, .65F, 0, 0, 0))).withLayering(true).withSuppression(new GhostSuppressionAura(5,1));
}
