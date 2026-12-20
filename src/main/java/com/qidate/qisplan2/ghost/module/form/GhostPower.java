package com.qidate.qisplan2.ghost.module.form;

import com.qidate.qisplan2.ghost.module.*;
import com.qidate.qisplan2.ghost.module.composition.GhostCompositionView;
import com.qidate.qisplan2.ghost.module.data.GhostModuleData;
import net.minecraft.resources.ResourceLocation;

/** 灵异力量账本。数据随模块转移；源头不使用数值无穷大，也不自动融合模块。 */
public final class GhostPower {
    public static final String KEY = "spiritualPower";
    private GhostPower() {}
    /** 旧存档缺少字段时采用声明的初值；第一次修改即持久化。 */
    public static double remaining(GhostModuleData.Entry entry) {
        var module=GhostModuleRegistry.get(entry.id());
        if(module==null)return 0;
        var existence=module.form().existence();
        if(existence.isSource(entry))return Double.POSITIVE_INFINITY;
        var data=entry.customDataKeys(KEY);
        double value=data.contains(KEY)?data.getDouble(KEY):existence.powerFor(entry);
        return Double.isFinite(value)?Math.max(0,value):0;
    }
    /** 查询预算不扣款，不产生持续压制查询的额外代价。 */
    public static boolean canSpend(GhostModuleContext context,double amount) {
        if(!Double.isFinite(amount)||amount<0)throw new IllegalArgumentException("Invalid power cost");
        return !(context.host() instanceof GhostModuleCustomDataModifier) || remaining(GhostCompositionView.stateContext(context).getData())+1.0E-8>=amount;
    }
    /** 提交一次已发生的消耗；耗尽时通过宿主统一移除模块。 */
    public static boolean spend(GhostModuleContext context,double amount) {
        if(!canSpend(context,amount))return false;
        if(!(context.host() instanceof GhostModuleCustomDataModifier))return true;
        double left=remaining(GhostCompositionView.stateContext(context).getData());
        if(Double.isInfinite(left)||amount==0)return true;
        if(!(context.host() instanceof GhostModuleDataModifier modifier))return false;
        var data=context.getCustomData();data.putDouble(KEY,Math.max(0,left-amount));
        if(!context.setCustomData(data))return false;
        if(left-amount<=1.0E-8)modifier.removeModule(context.moduleId());
        return true;
    }
    /** 只有显式驾驭流程可补充同种非源头模块，普通安装保持拒绝重复。 */
    public static boolean canAssimilate(GhostModuleHost destination, ResourceLocation id) {
        var module=GhostModuleRegistry.get(id);
        if(module==null)return false;
        var existence=module.form().existence();
        return existence.derivatives()==null && !existence.defaultSource() && destination.carriesModule(id);
    }
    /** 合并只相加剩余力量，保留原实例强度、规则状态和驾驭关系。 */
    public static boolean assimilate(GhostModuleHost destination,GhostModuleData.Entry incoming) {
        if(!canAssimilate(destination,incoming.id())||!(destination instanceof GhostModuleCustomDataModifier modifier))return false;
        var current=destination.getModules().stream().filter(e->e.id().equals(incoming.id())).findFirst().orElseThrow();
        double sum=remaining(current)+remaining(incoming);
        if(!Double.isFinite(sum)||remaining(incoming)<=0)return false;
        var data=current.customData();data.putDouble(KEY,sum);
        return modifier.setModuleCustomData(incoming.id(),data);
    }
}
