package com.qidate.qisplan2.ghost.module.implementation.fire;

import com.qidate.qisplan2.ghost.module.GhostModule;
import com.qidate.qisplan2.ghost.module.GhostRule;
import com.qidate.qisplan2.ghost.module.GhostMedium;
import com.qidate.qisplan2.ghost.module.ability.DefinedGhostAbility;
import com.qidate.qisplan2.ghost.module.ability.GhostAbility;
import com.qidate.qisplan2.ghost.module.ability.flow.GhostAbilityBehavior;
import com.qidate.qisplan2.ghost.module.ability.flow.GhostAbilityFlow;
import com.qidate.qisplan2.ghost.module.data.GhostModuleInitialData;
import com.qidate.qisplan2.ghost.module.domain.GhostDomainDefinition;
import com.qidate.qisplan2.ghost.module.domain.GhostDomainPanel;
import com.qidate.qisplan2.ghost.module.environment.GhostWanderTask;
import com.qidate.qisplan2.ghost.module.form.GhostForm;
import net.minecraft.resources.ResourceLocation;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** 完整鬼火：规则、能力与形态只依赖世界端口，不识别自己的宿主类型。 */
public final class GhostFireModule implements GhostModule {
    public static final ResourceLocation ID = ResourceLocation.parse("qisplan2:ghost_fire");
    public static final ResourceLocation DOMAIN = ResourceLocation.parse("qisplan2:ghost_fire/domain");
    private static final ResourceLocation ICON = ResourceLocation.parse("minecraft:textures/item/soul_lantern.png");
    /** 注册身份不代表实例身份。 */
    @Override public ResourceLocation getId() {return ID;}
    /** 初始强度暂定三十；鬼域等级独立于强度，始终至少三级。 */
    @Override public GhostModuleInitialData getInitialData(){return new GhostModuleInitialData(30,0);}
    /** 源头形态拥有无限力量；图标与效果由宿主和客户端解释。 */
    @Override public GhostForm form(){return GhostForm.DEFAULT.withVisual(new GhostForm.Visual(ICON,true,List.of()));}
    /** 未受控时通过通用行为端口游荡；鬼域常态压制由鬼域声明负责。 */
    @Override public List<GhostRule> getRules() {
        return List.of(GhostRule.autonomous(
            ResourceLocation.parse("qisplan2:ghost_fire/activity"),context->{
                var actor=context.world().actor();return actor==null?List.of():List.of(new GhostWanderTask(actor,.7));
            })
        );
    }
    /** 开关采用完整的行为、目标、结果管线，媒介只属于这项能力。 */
    @Override public List<GhostAbility> getIntrinsicAbilities(){return List.of(new DefinedGhostAbility(
            DOMAIN,ICON,c->c.getModuleContext().world().canToggleDomain(),
            new GhostAbilityFlow<>(GhostAbilityBehavior.instant(),c->List.of(GhostAbilityFlow.LOCAL),
                    (c,target,strength)->c.getModuleContext().world().toggleDomain(),
                    c->c.getModuleContext().effectiveIntensity()))
            .withMedia(List.of(GhostMedium.of(DOMAIN,c->c.getModuleContext().world().present()
                    && c.getModuleContext().world().canToggleDomain()))));}
    /** 鬼域不单独注册，与本模块一同存在和融合。 */
    @Override public Optional<GhostDomainDefinition> domainDefinition(){return Optional.of(GhostFireModuleDomain.DEFINITION);}
    /** 不分层的域只提供开关，不声明无效的增减层数按钮。 */
    @Override public GhostDomainPanel domainPanel(){return new GhostDomainPanel(List.of(),List.of(),List.of(),Map.of("toggle", DOMAIN));}
}
