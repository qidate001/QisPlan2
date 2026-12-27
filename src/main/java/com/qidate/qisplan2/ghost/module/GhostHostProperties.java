package com.qidate.qisplan2.ghost.module;

import com.qidate.qisplan2.ghost.bearing.SpiritualPart;
import com.qidate.qisplan2.ghost.module.composition.GhostComponentDomains;
import com.qidate.qisplan2.ghost.corrosion.CorrosionMatrix;
import net.minecraft.resources.ResourceLocation;
import com.qidate.qisplan2.ghost.module.data.GhostModuleData;
import java.util.ArrayList;
import java.util.List;

/** 所有宿主共用的侵蚀、属性与强度计算。此处不读取任何玩家或实体类型。 */
public final class GhostHostProperties {
    private static final double TRANSFORMATION_RESISTANCE = 1.2;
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
    /** 只统计宿主实际承载的主实例。融合强度已并入主实例，不展开组成或携带物。 */
    public static double totalActualStrength(GhostModuleHost host) {
        var entries = host.getModules();
        if (entries.isEmpty()) return 0;
        var accepted = host.bearing().accepted();
        double total = 0;
        for (var entry : entries) {
            if (!accepted.contains(entry.id())) continue;
            var module = GhostModuleRegistry.get(entry.id());
            if (module != null) total += effectiveStrength(host, module, entry);
        }
        return total;
    }

    /** 改变外部宿主实体或形态的结果统一受限，普通目标不产生灵异抗性。 */
    public static boolean allowsTransformation(double intensity, GhostModuleHost target) {
        if (!Double.isFinite(intensity) || intensity < 0) return false;
        if (target == null) return true;
        double resistance = totalActualStrength(target);
        return resistance == 0 || resistance < intensity * TRANSFORMATION_RESISTANCE;
    }

    /** 统一从模块复苏单位换算发挥比例，不经过旧驭鬼 DTO，也不按宿主身份分支。 */
    public static double effectiveStrength(GhostModuleHost host,ResourceLocation id) {
        var module=GhostModuleRegistry.get(id);
        if (module == null || !host.carriesModule(id)) return 0;
        // 普通融合能力仍以主实例总强度为基数，使用声明方的复苏曲线。
        var root = GhostComponentDomains.root(host, id);
        return root == null ? 0 : effectiveStrength(host, module, root) * host.abilityStrengthFraction(root.id());
    }

    private static double effectiveStrength(GhostModuleHost host, GhostModule module, GhostModuleData.Entry entry) {
        if (entry == null || entry.dormant()) return 0;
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
