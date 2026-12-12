package com.qidate.qisplan2.ghost.module.implementation.umbrella;

import java.util.Set;
import com.qidate.qisplan2.death.ModDamageTypes;
import com.qidate.qisplan2.ghost.domain.shape.CylinderDomainShape;
import com.qidate.qisplan2.ghost.module.*;
import com.qidate.qisplan2.ghost.module.ability.*;
import com.qidate.qisplan2.ghost.module.data.GhostModuleInitialData;
import com.qidate.qisplan2.ghost.module.domain.GhostDomainDefinition;
import com.qidate.qisplan2.ghost.module.domain.GhostDomainAtmosphere;
import com.qidate.qisplan2.ghost.module.event.*;
import com.qidate.qisplan2.ghost.module.influence.GhostInfluenceType;
import net.minecraft.resources.ResourceLocation;
import java.util.List;
import java.util.ArrayList;
import com.qidate.qisplan2.ghost.module.domain.GhostDomainPanel;
import com.qidate.qisplan2.ghost.module.domain.GhostDomainPresets;
import java.util.Optional;
import static com.qidate.qisplan2.ghost.module.implementation.umbrella.GhostUmbrellaModule.ID;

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
                List.of(new GhostDomainAtmosphere(.12F, .12F, .12F, .45F, .10F, .85F, 0, 0, 0), GhostRainEffect.INSTANCE));
}
