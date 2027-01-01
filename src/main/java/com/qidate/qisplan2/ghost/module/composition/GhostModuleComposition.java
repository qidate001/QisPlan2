package com.qidate.qisplan2.ghost.module.composition;
import com.qidate.qisplan2.ghost.module.domain.GhostDomainPanel;
import com.qidate.qisplan2.ghost.module.domain.GhostDomainSkill;

import com.qidate.qisplan2.ghost.module.*;
import com.qidate.qisplan2.ghost.module.ability.*;
import com.qidate.qisplan2.ghost.module.data.GhostModuleData;
import net.minecraft.resources.ResourceLocation;
import java.util.*;
import com.qidate.qisplan2.ghost.module.domain.GhostDomainDefinition;

/** 按结构展开完整厉鬼：规则、能力与形态保留来源，鬼域组件共享空间。 */
public final class GhostModuleComposition {
    private GhostModuleComposition(){}
    /** 平铺遍历声明，不递归、不建立组成实例。 */
    public static List<GhostCompositionView> components(GhostModuleHost host,ResourceLocation root){
        if(host instanceof GhostCompositionView)return List.of();
        var entry=GhostModuleComponents.root(host,root);if(entry==null)return List.of();
        if (!entry.hasCustomKey(GhostModuleComponents.KEY)) return List.of();
        return GhostModuleComponents.read(entry).stream().map(id->new GhostCompositionView(host,root,id)).toList();
    }
    /** 返回原宿主及组成声明视图；视图自身不再次展开，避免重复运行。 */
    public static List<GhostModuleHost> hosts(GhostModuleHost host){
        var result=new ArrayList<GhostModuleHost>();result.add(host);
        if(!(host instanceof GhostCompositionView))for(var entry:host.getModules())result.addAll(components(host,entry.id()));
        return List.copyOf(result);
    }
    /** 主实例仅向定义传递可见快照，只有声明允许衍生的组成才需要查询其业务数据。 */
    public static Optional<GhostDomainDefinition> declaredDomain(GhostModuleData.Entry root,ResourceLocation id){
        var module=GhostModuleRegistry.get(id);
        if(module==null)return Optional.empty();
        if(root==null || module.form().existence().derivatives()==null)return module.domainDefinition();
        return module.domainDefinition(GhostModuleComponents.visible(root.id().equals(id)?root:GhostModuleComponents.project(root,id)));
    }
    /** 选择最高可达等级的鬼域；同级优先分层，仍相同时按定义 ID 固定排序，融合顺序不影响结果。 */
    public static Optional<ResourceLocation> dominantDomain(GhostModuleHost host,ResourceLocation id){
        if(host instanceof GhostCompositionView child)return dominantDomain(child.parent(),child.rootId());
        return dominantDomain(host,GhostModuleComponents.root(host,id),id);
    }

    /** 面板和命令可以直接读取同一份同步快照，无需构造临时宿主。 */
    public static Optional<ResourceLocation> dominantDomain(GhostModuleData.Entry root,ResourceLocation id){
        return dominantDomain(null, root, id);
    }

    public static Optional<ResourceLocation> dominantDomain(GhostModuleHost host, GhostModuleData.Entry root, ResourceLocation id){
        // 单一声明没有主次竞争，无需读取强度、等级或创建候选列表。
        if(root==null||!root.hasCustomKey(GhostModuleComponents.KEY)){
            return declaredDomain(root,id).isPresent()?Optional.of(id):Optional.empty();
        }
        var ids=new ArrayList<ResourceLocation>();ids.add(id);
        ids.addAll(GhostModuleComponents.read(root));
        ResourceLocation best=null;int bestGrade=-1;boolean bestLayered=false;
        // 单次线性比较，不在高频世界接口中构造视图后反复排序、解析声明。
        for(var key:ids){
            var definition=declaredDomain(root,key).orElse(null);
            if(definition==null)continue;
            int grade=Math.min(10,GhostComponentDomains.priority(host,root,key));
            if(best==null || grade>bestGrade || grade==bestGrade &&
                    (definition.layered()&&!bestLayered || definition.layered()==bestLayered && key.toString().compareTo(best.toString())<0)){
                best=key;bestGrade=grade;bestLayered=definition.layered();
            }
        }
        return Optional.ofNullable(best);
    }
    /** 共享空间完全采用获胜鬼域的几何与配置；各组成的规则和表现仍在各自层范围内运行。 */
    public static Optional<GhostDomainDefinition> domain(GhostModuleHost host,ResourceLocation id){
        return dominantDomain(host,id).flatMap(key->GhostModuleRegistry.get(key).domainDefinition());
    }

    /** 能力查询只看到当前组成在共享空间中的有效层，不向模块暴露宿主类型。 */
    public static boolean domainAffectsLayer(GhostModuleHost host,ResourceLocation id,int layer){
        var space=domain(host,id);if(space.isEmpty() || !space.get().layered())return true;
        var module=GhostModuleRegistry.get(id);if(module==null || module.domainDefinition().isEmpty())return true;
        return Math.max(1,layer)<=GhostComponentDomains.coverage(host,id);
    }
    /** 主导鬼域先声明画布和通用按钮，其余组成追加能力；引用统一映射回主实例。 */
    public static GhostDomainPanel panel(GhostModuleHost host,GhostModule module){
        var controls=new ArrayList<GhostDomainPanel.Control>();var buttons=new ArrayList<ResourceLocation>();
        var automations=new ArrayList<GhostDomainPanel.Automation>();var common=new LinkedHashMap<String,ResourceLocation>();
        var views=new LinkedHashMap<ResourceLocation,GhostCompositionView>();
        for(var child:components(host,module.getId()))views.put(child.componentId(),child);
        var dominant=dominantDomain(host,module.getId()).orElse(null);
        var ids=new ArrayList<ResourceLocation>();
        if(dominant!=null)ids.add(dominant);
        if(!ids.contains(module.getId()))ids.add(module.getId());
        for(var id:views.keySet())if(!ids.contains(id))ids.add(id);
        for(var id:ids){
            var type=GhostModuleRegistry.get(id);if(type==null)continue;
            var view=views.get(id);var panel=type.domainPanel();var aliases=new HashMap<ResourceLocation,ResourceLocation>();
            var entry=view==null?GhostModuleComponents.root(host,id):view.entry();
            for(var ability:declaredAbilities(type,entry,dominant)){
                var alias=view==null?ability.getId():new InheritedGhostAbility(view,ability).getId();
                aliases.put(ability.getId(),alias);
                if(ability instanceof GhostDomainSkill skill){
                    if(skill.domainShortcut()==GhostDomainShortcut.TELEPORT)buttons.add(alias);
                    else if(skill.panelKey()!=null)common.put(skill.panelKey(),alias);
                }
            }
            if(controls.isEmpty())for(var control:panel.controls())if(aliases.containsKey(control.ability()))controls.add(
                    new GhostDomainPanel.Control(control.label(),control.x(),control.y(),control.style(),aliases.get(control.ability()),
                            control.integer(),context->control.active().test(view==null?context:new GhostModuleContext(view,id)),
                            context->control.unlocked().test(view==null?context:new GhostModuleContext(view,id))));
            for(var button:panel.buttons())if(aliases.containsKey(button))buttons.add(aliases.get(button));
            for(var automation:panel.automations())if(aliases.containsKey(automation.ability()))automations.add(new GhostDomainPanel.Automation(aliases.get(automation.ability()),automation.label()));
            panel.common().forEach((key,value)->{if(aliases.containsKey(value))common.putIfAbsent(key,aliases.get(value));});
        }
        return new GhostDomainPanel(controls,buttons,automations,common);
    }
    /** 仅主导声明提供通用操作，保留其能力 ID 和执行上下文，其他组成只贡献自身能力。 */
    private static List<GhostAbility> declaredAbilities(GhostModule module, GhostModuleData.Entry entry,
                                                         ResourceLocation dominant) {
        entry = GhostModuleComponents.visible(entry);
        return module.getId().equals(dominant) ? module.getAbilities(entry) : module.getIntrinsicAbilities(entry);
    }

    public static List<GhostAbility> abilities(GhostModuleHost host, GhostModule module) {
        var id = module.getId();
        var entry = module.form().existence().derivatives() == null ? null : GhostModuleComponents.root(host,id);
        var children = components(host,id);
        if (children.isEmpty() && !(host instanceof GhostCompositionView)) return module.getAbilities(GhostModuleComponents.visible(entry));

        var dominant = dominantDomain(host,id).orElse(null);
        var result = new ArrayList<>(declaredAbilities(module,entry,dominant));
        for (var child : children) {
            var component = child.entry();
            var definition = component == null ? null : GhostModuleRegistry.get(component.id());
            if (definition == null) continue;
            for (var ability : declaredAbilities(definition,component,dominant)) {
                result.add(new InheritedGhostAbility(child,ability));
            }
        }
        return List.copyOf(result);
    }
}
