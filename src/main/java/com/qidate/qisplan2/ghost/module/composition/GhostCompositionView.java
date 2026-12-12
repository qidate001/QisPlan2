package com.qidate.qisplan2.ghost.module.composition;

import com.qidate.qisplan2.ghost.module.*;
import com.qidate.qisplan2.ghost.module.data.GhostModuleData;
import com.qidate.qisplan2.ghost.module.suppression.GhostSuppressionState;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import java.util.List;

/**
 * 同一个主实例执行另一份声明时的短期接口视图；不是子宿主或子实例。
 * componentId 仅选择规则/能力定义，所有状态读写和移除都转给主实例。
 * 此类没有序列化器，不拥有任何保存数据，也不推进通用生命周期。
 */
public record GhostCompositionView(GhostModuleHost parent,ResourceLocation rootId,ResourceLocation componentId)
        implements GhostModuleDataModifier,GhostModuleCustomDataModifier {
    /** 禁止构造视图树，所有组成直接面向真实主模块。 */
    public GhostCompositionView {
        if(parent instanceof GhostCompositionView || rootId.equals(componentId))throw new IllegalArgumentException("Composition views must be flat");
    }
    /** 物理宿主仅供中间层解析，模块定义不能取回。 */
    public static GhostModuleHost physical(GhostModuleHost host){return host instanceof GhostCompositionView view?view.parent():host;}
    /** 需要存在、复苏上限等主定义属性时，回到唯一的状态上下文。 */
    public static GhostModuleContext stateContext(GhostModuleContext context) {
        return context.host() instanceof GhostCompositionView view
                ? new GhostModuleContext(view.parent(),view.rootId()):context;
    }
    /** 组成是否仍属于当前主实例；不让旧视图重建已移除的主实例。 */
    @Override public boolean hasModule(ResourceLocation id) {
        var root=GhostModuleComponents.root(parent,rootId);
        return componentId.equals(id)&&GhostModuleComponents.project(root,componentId)!=null;
    }
    /** 仅替换声明 ID 的只读快照，属性及业务数据全部来自主模块。 */
    public GhostModuleData.Entry entry() {
        var root=GhostModuleComponents.root(parent,rootId);
        return GhostModuleComponents.project(root,componentId);
    }
    /** 框架按该声明分发规则，不能把此列表安装进真实宿主。 */
    @Override public List<GhostModuleData.Entry> getModules(){var e=entry();return e==null?List.of():List.of(e);}
    /** 不占用新的承载部位。 */
    @Override public boolean carriesModule(ResourceLocation id){return hasModule(id)&&parent.carriesModule(rootId);}
    /** 规则及控制权完全采用主宿主。 */
    @Override public boolean controlsIntrinsicModules(){return parent.controlsIntrinsicModules();}
    @Override public boolean allowsAutomaticAbilities(){return parent.allowsAutomaticAbilities();}
    @Override public boolean allowsRules(){return parent.allowsRules();}
    @Override public boolean allowsAbilityRevivalStimulation(){return parent.allowsAbilityRevivalStimulation();}
    /** 只存在主实例的一份压制许可，组成不会被单独压制或豁免。 */
    @Override public GhostSuppressionState suppression(ResourceLocation id){return hasModule(id)?parent.suppression(rootId):GhostSuppressionState.EXTERNAL_COMPLETE;}
    /** 视图不能安装实例。 */
    @Override public boolean addModule(ResourceLocation id,double value){return false;}
    /** 存在耗尽或规则移除作用于整个厉鬼，不能只移除一种组成。 */
    @Override public boolean removeModule(ResourceLocation id){return hasModule(id)&&parent instanceof GhostModuleDataModifier state&&state.removeModule(rootId);}
    /** 以下数值写入都路由到主模块。 */
    @Override public boolean setIntensity(ResourceLocation id,double value){return hasModule(id)&&parent instanceof GhostModuleDataModifier state&&state.setIntensity(rootId,value);}
    @Override public boolean setRevival(ResourceLocation id,double value){return hasModule(id)&&parent instanceof GhostModuleDataModifier state&&state.setRevival(rootId,value);}
    @Override public boolean setSleeping(ResourceLocation id,boolean value){return hasModule(id)&&parent instanceof GhostModuleDataModifier state&&state.setSleeping(rootId,value);}
    @Override public boolean setDeadlocked(ResourceLocation id,boolean value){return hasModule(id)&&parent instanceof GhostModuleDataModifier state&&state.setDeadlocked(rootId,value);}
    /** 唯一的业务数据存储，不保存组成私有 NBT。 */
    @Override public CompoundTag getModuleCustomData(ResourceLocation id) {
        return hasModule(id)&&parent instanceof GhostModuleCustomDataModifier data?data.getModuleCustomData(rootId):new CompoundTag();
    }
    /** 由主数据适配器负责落盘、同步与不可变边界。 */
    @Override public boolean setModuleCustomData(ResourceLocation id,CompoundTag value) {
        return hasModule(id)&&parent instanceof GhostModuleCustomDataModifier data&&data.setModuleCustomData(rootId,value);
    }
}
