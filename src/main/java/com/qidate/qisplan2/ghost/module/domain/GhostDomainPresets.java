package com.qidate.qisplan2.ghost.module.domain;

import com.qidate.qisplan2.ghost.module.ability.flow.*;

import com.qidate.qisplan2.ghost.module.ability.*;
import net.minecraft.resources.ResourceLocation;
import java.util.List;
import java.util.ArrayList;
import java.util.Map;

/** 模块可选的自动化预设；框架不会隐式把这些能力塞入每一个模块。 */
public final class GhostDomainPresets {
    private GhostDomainPresets() {}
    /** 为当前模块生成稳定的分层能力 ID。 */
    public static ResourceLocation layerId(ResourceLocation module,int layer) { return module.withPath(module.getPath()+"/automation_layer_"+layer); }
    /** 返回送入各层的下拉目录，能力需要由模块同时加入 getIntrinsicAbilities。 */
    public static List<GhostDomainPanel.Automation> layers(ResourceLocation module,int count) {
        List<GhostDomainPanel.Automation> result=new ArrayList<>();
        for(int layer=1;layer<=count;layer++) result.add(new GhostDomainPanel.Automation(layerId(module,layer),"screen.qisplan2.domain.layer_"+layer));
        return List.copyOf(result);
    }
    /** 按需复用的私有能力；目标由服务器自动化适配器提供，始终经过统一能力执行器。 */
    public static List<GhostAbility> layerAbilities(ResourceLocation module,int count) {
        List<GhostAbility> result=new ArrayList<>();
        for(int layer=1;layer<=count;layer++) {
            final int value=layer;
            result.add(new GhostAbility(){
            /** 本能力无持续前摇，显式声明瞬时行为。 */
            @Override public GhostAbilityBehavior<GhostAbilityContext> behavior(){return GhostAbilityBehavior.instant();}

            /** 当前能力的作用范围由此阶段声明。 */
            @Override public List<GhostEffectTarget> targets(GhostAbilityContext context){
return GhostAbilityTargets.one(context.getModuleContext().world().effectTarget(context.parameters() instanceof GhostTargetParameters parameters ? parameters.target() : null));
            }

                /** 稳定能力身份。 */
                public ResourceLocation getId(){return layerId(module,value);}
                /** 自动化不是轮盘中的直接技能。 */
                public boolean isPublicSkill(){return false;}
                /** 仅接受可信目标，目标必须仍在本鬼域有效覆盖内，层数必须真实存在。 */
                public boolean canExecute(GhostAbilityContext c){return c.parameters() instanceof GhostTargetParameters p
                        && c.getModuleContext().world().domain().contains(p.target())
                        && c.getModuleContext().world().domain().layer()>=value;}
                /** 通过通用出口设置目标层数。 */

                /** 实际层数不变时不写入数据，避免持续刷新网络状态。 */
                public boolean result(GhostAbilityContext c, GhostEffectTarget resolvedTarget, double resolvedIntensity){
return resolvedTarget.setDomainLayer(value);
            }
            });
        }
        return List.copyOf(result);
    }
    /** 只声明模块自身的开关，公共按钮由实际可用的鬼域技能生成。 */
    public static GhostDomainPanel toggle(ResourceLocation toggle) {
        return new GhostDomainPanel(List.of(), List.of(), List.of(), Map.of("toggle", toggle));
    }
}
