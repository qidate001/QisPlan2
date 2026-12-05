package com.qidate.qisplan2.ghost.module.composition;

import com.qidate.qisplan2.ghost.module.*;
import com.qidate.qisplan2.ghost.module.ability.*;
import com.qidate.qisplan2.ghost.module.data.GhostModuleData;
import net.minecraft.resources.ResourceLocation;
import java.util.*;

/** 将持久树编译为能力入口；不复制定义、不注册新厉鬼、不合并任何规则。 */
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
    /** 父模块目录保留自身能力，并追加每个子实例的原始能力；私有标志不被提升。 */
    public static List<GhostAbility> abilities(GhostModuleHost host,GhostModule module){
        var result=new ArrayList<>(module.getAbilities());
        // 子上下文只能看到自身原始能力，不能重复展开整个根树。
        if(!(host instanceof GhostChildModuleHost))for(var child:children(host,module.getId())){
            var entry=child.entry();var definition=entry==null?null:GhostModuleRegistry.get(entry.id());
            if(definition!=null)for(var ability:definition.getAbilities())result.add(new InheritedGhostAbility(child,ability));
        }return List.copyOf(result);
    }
    /** 只推进通用状态；不调用子规则、Goal、自动开域或模块专属 tick。 */
    public static void tickStates(GhostModuleHost host){
        for(var root:List.copyOf(host.getModules()))for(var child:children(host,root.id()))GhostModuleCombatState.tick(child);
    }
}
