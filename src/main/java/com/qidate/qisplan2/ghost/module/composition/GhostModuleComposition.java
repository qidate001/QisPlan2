package com.qidate.qisplan2.ghost.module.composition;
import com.qidate.qisplan2.ghost.module.domain.GhostDomainPanel;

import com.qidate.qisplan2.ghost.module.*;
import com.qidate.qisplan2.ghost.module.ability.*;
import com.qidate.qisplan2.ghost.module.data.GhostModuleData;
import net.minecraft.resources.ResourceLocation;
import java.util.*;
import com.qidate.qisplan2.ghost.module.domain.GhostDomainDefinition;

/** 按结构展开完整厉鬼：规则、能力与形态保留来源，鬼域组件共享空间。 */
public final class GhostModuleComposition {
    private GhostModuleComposition(){}
    /** 有界遍历所有子实例，顺序随存档确定，增加子模块不会改变旧技能身份。 */
    public static List<GhostChildModuleHost> children(GhostModuleHost host,ResourceLocation root){
        var entry=GhostModuleChildren.root(host,root);if(entry==null||!GhostModuleChildren.valid(entry))return List.of();
        var result=new ArrayList<GhostChildModuleHost>();collect(host,root,entry,List.of(),result);return List.copyOf(result);
    }
    private static void collect(GhostModuleHost host,ResourceLocation root,GhostModuleData.Entry entry,List<UUID> prefix,List<GhostChildModuleHost> result){
        for(var child:GhostModuleChildren.read(entry)){
            var path=new ArrayList<>(prefix);path.add(child.instance());
            result.add(new GhostChildModuleHost(host,root,path));collect(host,root,child.entry(),path,result);
        }
    }
    /** 返回原宿主及子实例视图；视图自身不再次展开，避免重复运行。 */
    public static List<GhostModuleHost> hosts(GhostModuleHost host){
        var result=new ArrayList<GhostModuleHost>();result.add(host);
        if(!(host instanceof GhostChildModuleHost))for(var entry:host.getModules())result.addAll(children(host,entry.id()));
        return List.copyOf(result);
    }
    /** 选择共享空间的几何声明；父优先，否则按持久树顺序选择首个鬼域。 */
    public static Optional<GhostDomainDefinition> domain(GhostModuleHost host,ResourceLocation id){
        if(host instanceof GhostChildModuleHost child)return domain(child.parent(),child.rootId());
        var definitions=new ArrayList<GhostDomainDefinition>();
        var module=GhostModuleRegistry.get(id);
        if(module!=null)module.domainDefinition().ifPresent(definitions::add);
        for(var child:children(host,id)){
            var entry=child.entry();var type=entry==null?null:GhostModuleRegistry.get(entry.id());
            if(type!=null)type.domainDefinition().ifPresent(definitions::add);
        }
        if(definitions.isEmpty())return Optional.empty();
        var base=definitions.getFirst();
        if(definitions.size()==1)return Optional.of(base);
        // 几何、默认等级与成长策略采用首个声明；布尔功能是能力合集，不被父的 false 吞掉。
        return Optional.of(new GhostDomainDefinition(base.radius(),base.initialLayer(),base.automatic(),base.shape(),
                definitions.stream().anyMatch(GhostDomainDefinition::touch),definitions.stream().anyMatch(GhostDomainDefinition::sight),
                base.exposureInterval(),definitions.stream().anyMatch(GhostDomainDefinition::entityVision),
                definitions.stream().anyMatch(GhostDomainDefinition::teleport),base.effects(),
                definitions.stream().anyMatch(GhostDomainDefinition::layered),base.defaultSettings(),base.growth(),
                base.program(),base.suppression(),base.form()));
    }

    /** 面板能力采用相同的路径寻址；通用按钮冲突按父优先，状态谓词仍读取原组件。 */
    public static GhostDomainPanel panel(GhostModuleHost host,GhostModule module){
        var base=module.domainPanel();var controls=new ArrayList<>(base.controls());
        var buttons=new ArrayList<>(base.buttons());var automations=new ArrayList<>(base.automations());
        var common=new LinkedHashMap<>(base.common());
        for(var child:children(host,module.getId())){
            var entry=child.entry();var type=entry==null?null:GhostModuleRegistry.get(entry.id());
            if(type==null||type.domainDefinition().isEmpty())continue;
            var panel=type.domainPanel();var aliases=new HashMap<ResourceLocation,ResourceLocation>();
            for(var ability:type.getAbilities())aliases.put(ability.getId(),new InheritedGhostAbility(child,ability).getId());
            // 自定义控制布局只有一个画布；采用第一个非空布局，能力与自动化仍全部合并。
            if(controls.isEmpty())for(var control:panel.controls())if(aliases.containsKey(control.ability()))controls.add(
                new GhostDomainPanel.Control(control.label(),control.x(),control.y(),control.style(),aliases.get(control.ability()),
                    control.integer(),ignored->child.hasModule(entry.id())&&control.active().test(new GhostModuleContext(child,entry.id()))));
            for(var button:panel.buttons())if(aliases.containsKey(button))buttons.add(aliases.get(button));
            for(var automation:panel.automations())if(aliases.containsKey(automation.ability()))automations.add(new GhostDomainPanel.Automation(aliases.get(automation.ability()),automation.label()));
            panel.common().forEach((key,value)->{if(aliases.containsKey(value))common.putIfAbsent(key,aliases.get(value));});
        }
        return new GhostDomainPanel(controls,buttons,automations,common);
    }
    /** 父模块目录保留自身能力，并追加每个子实例的原始能力；私有标志不被提升。 */
    public static List<GhostAbility> abilities(GhostModuleHost host,GhostModule module){
        var result=new ArrayList<>(module.getAbilities());
        // 子上下文只能看到自身原始能力，不能重复展开整个根树。
        if(!(host instanceof GhostChildModuleHost))for(var child:children(host,module.getId())){
            var entry=child.entry();var definition=entry==null?null:GhostModuleRegistry.get(entry.id());
            if(definition!=null)for(var ability:definition.getAbilities())result.add(new InheritedGhostAbility(child,ability));
        }return List.copyOf(result);
    }
    /** 推进各组成实例的通用状态；规则、持续任务与领域由对应运行入口调度。 */
    public static void tickStates(GhostModuleHost host){
        for(var root:List.copyOf(host.getModules()))for(var child:children(host,root.id()))GhostModuleCombatState.tick(child);
    }
}
