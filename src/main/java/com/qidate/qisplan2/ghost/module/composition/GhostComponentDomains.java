package com.qidate.qisplan2.ghost.module.composition;

import com.qidate.qisplan2.ghost.module.GhostModuleHost;
import com.qidate.qisplan2.ghost.module.GhostModuleRegistry;
import com.qidate.qisplan2.ghost.module.GhostModuleCustomDataModifier;
import com.qidate.qisplan2.ghost.module.data.GhostModuleData;
import com.qidate.qisplan2.ghost.module.domain.GhostDomainDefinition;
import net.minecraft.resources.ResourceLocation;

/** 组成鬼域的数值出口：当前等级不等于成长上限，也不借用另一组成的强度。 */
public final class GhostComponentDomains {
    private GhostComponentDomains() {}
    /** 临时声明视图定位到唯一持久化主实例。 */
    public static GhostModuleData.Entry root(GhostModuleHost host,ResourceLocation id){
        return host instanceof GhostCompositionView view?GhostModuleComponents.root(view.parent(),view.rootId()):GhostModuleComponents.root(host,id);
    }
    /** 没有自身鬼域的主模块，其通用界面代理当前主导鬼域。 */
    public static ResourceLocation definitionId(GhostModuleHost host,ResourceLocation id){
        var type=GhostModuleRegistry.get(id);
        return type!=null&&GhostModuleComposition.declaredDomain(root(host,id),id).isPresent()?id:GhostModuleComposition.dominantDomain(host,id).orElse(id);
    }
    private static GhostDomainDefinition definition(ResourceLocation id){
        var type=GhostModuleRegistry.get(id);return type==null?null:type.domainDefinition().orElse(null);
    }
    /** 不含组成存档的普通实例直接使用原快照，避免额外业务复制。 */
    private static GhostModuleData.Entry entry(GhostModuleData.Entry root,ResourceLocation id){
        if(root==null)return null;
        return root.id().equals(id)&&GhostModuleComponents.read(root).isEmpty()?root:GhostModuleComponents.project(root,id);
    }
    public static double strength(GhostModuleData.Entry root,ResourceLocation id){var entry=entry(root,id);return entry==null?0:entry.intensity();}
    public static double domainStrength(GhostModuleData.Entry root,ResourceLocation id){
        var entry=entry(root,id);if(entry==null)return 0;
        var data=entry.customDataKeys("domainStrength");double value=data.contains("domainStrength")?data.getDouble("domainStrength"):entry.intensity();
        return Double.isFinite(value)&&value>=0?value:entry.intensity();
    }
    /** 未保存当前等级时使用默认等级；强度只解锁上限，不自动替玩家升级。 */
    public static int grade(GhostModuleData.Entry root,ResourceLocation id){
        var definition=definition(id);if(definition==null)return 1;
        var entry=entry(root,id);var data=entry==null?null:entry.customDataKeys("domainLayer");
        return Math.clamp(data!=null&&data.contains("domainLayer")?data.getInt("domainLayer"):definition.initialLayer(),definition.minGrade(),10);
    }
    public static int grade(GhostModuleHost host,ResourceLocation id){return grade(root(host,id),definitionId(host,id));}
    public static double domainStrength(GhostModuleHost host,ResourceLocation id){return domainStrength(root(host,id),definitionId(host,id));}
    /** 分层域按可达层数争夺主导；非分层域仅按已获得的当前等级比较。 */
    public static int priority(GhostModuleData.Entry root,ResourceLocation id){
        var definition=definition(id);return definition!=null&&definition.layered()?definition.maxGrade(strength(root,id)):grade(root,id);
    }
    public static int maxGrade(GhostModuleHost host,ResourceLocation id){
        var key=definitionId(host,id);var definition=definition(key);return definition==null?0:definition.maxGrade(strength(root(host,id),key));
    }
    /** 非分层组成按当前等级覆盖前 N 层；分层组成保留自身全部可达层。 */
    public static int coverage(GhostModuleHost host,ResourceLocation id){return priority(root(host,id),definitionId(host,id));}
    /** 写入指定组成的当前等级，能力、命令和运行时回写共用这一验证。 */
    public static boolean setGrade(GhostModuleHost host,ResourceLocation id,int value){
        var key=definitionId(host,id);var definition=definition(key);var root=root(host,id);
        if(root==null||definition==null||value<definition.minGrade()||value>maxGrade(host,id))return false;
        var physical=host instanceof GhostCompositionView view?view.parent():host;
        if(!(physical instanceof GhostModuleCustomDataModifier modifier))return false;
        if(GhostModuleComponents.read(root).isEmpty()){
            var data=root.customData();data.putInt("domainLayer",value);return modifier.setModuleCustomData(root.id(),data);
        }
        var data=entry(root,key).customData();data.putInt("domainLayer",value);
        return GhostModuleComponents.setCustom(physical,root.id(),key,data);
    }
}
