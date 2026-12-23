package com.qidate.qisplan2.ghost.module;

import com.qidate.qisplan2.ghost.bearing.SpiritualPart;
import com.qidate.qisplan2.ghost.module.composition.GhostCompositionView;
import com.qidate.qisplan2.ghost.corrosion.CorrosionMatrix;
import net.minecraft.resources.ResourceLocation;
import java.util.ArrayList;
import java.util.List;

/** 所有宿主共用的侵蚀、属性与强度计算。此处不读取任何玩家或实体类型。 */
public final class GhostHostProperties {
    private GhostHostProperties() {}
    /** 只展开真实组成；GLOBAL 不虚构人形部位，万能宿主通过自身部位承载对应影响。 */
    public static CorrosionMatrix corrosion(GhostModuleHost host) {
        var matrix=new CorrosionMatrix();
        for(var entry:host.getModules()) {
            var module=GhostModuleRegistry.get(entry.id());if(module==null||!host.carriesModule(entry.id()))continue;
            module.form().existence().corrosion().entries().forEach((requested,amount)->{
                if(requested.equals(SpiritualPart.GLOBAL)) {
                    matrix.add(SpiritualPart.GLOBAL,entry.id(),requested,amount);
                    host.composition().capacities().keySet().forEach(part->matrix.add(part,entry.id(),requested,amount));
                } else {
                    var actual=host.composition().resolve(requested);
                    if(actual!=null)matrix.add(actual,entry.id(),requested,amount);
                }
            });
        }
        return matrix;
    }
    /** 人形采用全局、皮肤、血肉和骨骼平均值；其他组成以其实际身体部位计算。 */
    public static double bodyCorrosion(GhostModuleHost host) {
        var matrix=corrosion(host);var parts=new ArrayList<SpiritualPart>();parts.add(SpiritualPart.GLOBAL);
        for(var part:List.of(SpiritualPart.SKIN,SpiritualPart.FLESH,SpiritualPart.BONE))
            if(host.composition().capacities().containsKey(part))parts.add(part);
        if(parts.size()==1)parts.addAll(host.composition().capacities().keySet());
        return parts.stream().mapToDouble(matrix::total).average().orElse(0);
    }
    /** 普通伤害减免使用同一公式与模块声明，不因载体是玩家而采用不同规则。 */
    public static double damageReduction(GhostModuleHost host) {
        double reduction=1-Math.pow(.5,bodyCorrosion(host)/20),cap=.9;
        for(var entry:host.getModules()){
            var module=GhostModuleRegistry.get(entry.id());if(module==null||!host.carriesModule(entry.id()))continue;
            reduction=module.modifyNonSupernaturalDamageReduction(reduction);cap=module.modifyNonSupernaturalDamageReductionCap(cap);
        }
        return Math.clamp(reduction,0,Math.clamp(cap,0,1));
    }
    /** 只计算加成；实际是否有生命属性由物理宿主适配器决定。 */
    public static double maxHealthBonus(GhostModuleHost host) {
        double health=40*(1-Math.pow(.5,bodyCorrosion(host)/20));
        for(var entry:host.getModules()){
            var module=GhostModuleRegistry.get(entry.id());if(module!=null&&host.carriesModule(entry.id()))health=module.modifyMaxHealthBonus(health);
        }
        return Math.max(0,health);
    }
    /** 统一从模块复苏单位换算发挥比例，不经过旧驭鬼 DTO，也不按宿主身份分支。 */
    public static double effectiveStrength(GhostModuleHost host,ResourceLocation id) {
        if(host instanceof GhostCompositionView view)
            return view.hasModule(id)?effectiveStrength(view.parent(),view.rootId()):0;
        var module=GhostModuleRegistry.get(id);if(module==null||!host.carriesModule(id))return 0;
        var entry=host.getModules().stream().filter(e->e.id().equals(id)).findFirst().orElse(null);if(entry==null)return 0;
        if (entry.dormant()) return 0;
        // 不可变方块没有运行中的复苏实例。
        if (!host.allowsAbilityRevivalStimulation()) return entry.intensity();
        return actualStrength(module, entry.intensity(), GhostRevival.of(entry));
    }

    /** 融合组成共享主实例进度，但使用自己的本质强度和复苏曲线。 */
    public static double actualStrength(GhostModule module, double essence, GhostRevival revival) {
        if (revival.dormant()) return 0;
        double strength = module.actualStrength(essence, revival);
        return Double.isFinite(strength) ? Math.max(0, strength) : 0;
    }
}
