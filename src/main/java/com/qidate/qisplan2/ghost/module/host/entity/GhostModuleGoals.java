package com.qidate.qisplan2.ghost.module.host.entity;
import com.qidate.qisplan2.ghost.module.composition.GhostModuleComposition;
import com.qidate.qisplan2.ghost.module.GhostModuleRegistry;
import net.minecraft.resources.ResourceLocation;
import java.util.ArrayList;

import com.qidate.qisplan2.ghost.module.GhostModuleHost;
import com.qidate.qisplan2.ghost.module.GhostModule;
import com.qidate.qisplan2.ghost.module.GhostRuleRuntime;
import com.qidate.qisplan2.ghost.module.host.ModuleGhostDomains;
import com.qidate.qisplan2.ghost.module.GhostRuleTask;

import java.util.List;

/** 从模块规则声明创建当前实例的持续任务；不包含具体厉鬼的行为分发表。 */
public final class GhostModuleGoals {
    /**
     * 禁止外部实例化此工具类；功能统一通过静态入口调用。
     */
    private GhostModuleGoals() {}

    /**
     * 调用模块规则声明的任务工厂，不再维护独立的 behavior 入口。
     * 未声明实体行为时返回空列表，调度与强度竞争由实体宿主负责。
     */
    public static List<GhostRuleTask> goals(GhostModule module, GhostModuleHost host) {
        return module.getRules().stream()
                .flatMap(rule -> rule.createTasks(GhostRuleRuntime.services(host,module.getId(),rule.getId())).stream().map(task -> task.bind(rule)))
                .toList();
    }

    /** 每个持续任务保留逻辑来源，身体资源仍交给同一实体调度。 */
    public record Binding(GhostModuleHost host,ResourceLocation module,int order,GhostRuleTask task) {}
    /** 按平铺组成展开自主规则；具体规则不读取融合结构。 */
    public static List<Binding> bindings(GhostModule module,GhostModuleHost host){
        var result=new ArrayList<Binding>();
        var own=goals(module,host);
        for(int i=0;i<own.size();i++)result.add(new Binding(host,module.getId(),i,own.get(i)));
        for(var child:GhostModuleComposition.components(host,module.getId())){
            var entry=child.entry();var type=entry==null?null:GhostModuleRegistry.get(entry.id());
            if(type!=null){var tasks=goals(type,child);for(int i=0;i<tasks.size();i++)result.add(new Binding(child,entry.id(),i,tasks.get(i)));}
        }
        return List.copyOf(result);
    }
    /** 仅结构变化重建任务；复苏、规则状态与普通 customData 更新不会重置寻路。 */
    public static List<String> structure(GhostModule module,GhostModuleHost host){
        return GhostModuleComposition.components(host,module.getId()).stream().map(c->c.componentId().toString()).toList();
    }
    /**
     * 释放该模块在实体上的运行时外部资源。
     * 模块卸载或实体离开世界时调用，不删除模块的持久成长数据。
     */
    public static void detach(GhostModule module, GhostModuleHost host) {
        ModuleGhostDomains.closeRuntime(host, module.getId());
    }
}
