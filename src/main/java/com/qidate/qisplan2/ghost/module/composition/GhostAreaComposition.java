package com.qidate.qisplan2.ghost.module.composition;

import com.qidate.qisplan2.ghost.domain.*;
import com.qidate.qisplan2.ghost.module.*;
import com.qidate.qisplan2.ghost.module.ability.*;
import com.qidate.qisplan2.ghost.module.event.*;
import com.qidate.qisplan2.ghost.module.host.ModuleGhostDomains;
import com.qidate.qisplan2.ghost.module.host.GhostAbilityHostAccess;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.*;
import java.util.*;

/** 持续范围的组合桥。范围来自父能力，效果来自子能力；不启动子规则。 */
public final class GhostAreaComposition {
    private GhostAreaComposition(){}
    /** 每次只处理已声明的范围能力，复用鬼域管理器提供的有效目标集合。 */
    public static void tick(GhostModuleHost host,ResourceLocation root,ServerLevel level,GhostDomain domain,Set<Entity> targets){
        for(var child:GhostModuleComposition.children(host,root)){
            var entry=child.entry();var module=entry==null?null:GhostModuleRegistry.get(entry.id());if(module==null)continue;
            for(var ability:module.getAbilities()){
                var binding=ability.areaBinding();if(binding==null||level.getGameTime()%binding.interval()!=0)continue;
                if(!present(host,root)||child.entry()==null)return;
                if(binding.target()==GhostAreaBinding.Target.SOURCE){
                    invoke(child,entry.id(),ability,new ModuleTickEvent());continue;
                }
                for(var entity:List.copyOf(targets)){
                    if(!present(host,root))return;if(!child.hasModule(entry.id()))break;
                    if(!(entity instanceof LivingEntity target)||!target.isAlive())continue;
                    double weight=GhostDomainManager.get(level).influence(domain,target);if(weight<=0)continue;
                    GhostDomainInfluenceScope.run(weight,()->invoke(child,entry.id(),ability,new GhostDomainExposureEvent(domain.getId(),target,entry.intensity())));
                }
            }
        }
    }
    /** 父范围被关闭、压制或来源死亡时立即停止，不能让本轮快照继续袭击。 */
    private static boolean present(GhostModuleHost host,ResourceLocation id){return host.hasModule(id)&&GhostAbilityHostAccess.alive(host)&&ModuleGhostDomains.enabled(host,id);}
    /** 继续父能力已展开的范围，同时保留子能力本身的媒介与裁决。 */
    private static void invoke(GhostChildModuleHost child,ResourceLocation id,GhostAbility ability,GhostEvent event){
        if(!child.hasModule(id))return;
        var entry=child.entry();if(entry.sleeping())return;
        GhostAbilityExecutor.tryExecuteWithResult(new GhostAbilityContext(child,id,ability.getId(),GhostAbilityContext.Source.CONTINUATION,event));
    }
    /** 客户端只需要有效效果声明的 ID，不能接收完整子模块秘密数据。 */
    public static List<GhostAreaEffectRef> effects(GhostModuleHost host,ResourceLocation root){
        var result=new LinkedHashSet<GhostAreaEffectRef>();
        for(var child:GhostModuleComposition.children(host,root)){
            var entry=child.entry();var module=entry==null?null:GhostModuleRegistry.get(entry.id());
            if(module==null||entry.sleeping()||!child.carriesModule(entry.id())||!child.suppression(entry.id()).canUseAbility(child.controlsIntrinsicModules()))continue;
            for(var ability:module.getAbilities())if(ability.areaBinding()!=null&&!ability.areaBinding().effects().isEmpty())result.add(new GhostAreaEffectRef(entry.id(),ability.getId()));
        }return List.copyOf(result);
    }
}
