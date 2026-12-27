package com.qidate.qisplan2.ghost.module;

import com.qidate.qisplan2.ghost.bearing.SpiritualPart;
import com.qidate.qisplan2.ghost.module.composition.GhostComponentDomains;
import com.qidate.qisplan2.ghost.module.composition.GhostModuleComponents;
import com.qidate.qisplan2.ghost.module.form.GhostParts;
import com.qidate.qisplan2.ghost.module.host.ModuleGhostDomains;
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
            if (module != null) total += actualStrength(host, module, entry);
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
        return root == null ? 0 : actualStrength(host, module, root) * host.abilityStrengthFraction(root.id());
    }

    /** 只计算已复苏的部分。实际强度包含在场叠加，尚未扣除配平。 */
    public static double actualStrength(GhostModuleHost host, GhostModule module, GhostModuleData.Entry root) {
        if (root.dormant()) return 0;
        var progress = GhostRevival.of(root);
        double ordinary = root.intensity(), actual = 0;
        // 存档总值只包含一份单体基数。用多部分的贡献替换这一份，不能让其他融合组成都乘上数量。
        var primary = parts(host, root, root.id(), progress);
        if (primary != null) {
            ordinary -= GhostComponentDomains.essence(root, root.id());
            actual = primary.actual();
        }
        if (root.hasCustomKey(GhostModuleComponents.KEY)) for (var id : GhostModuleComponents.read(root)) {
            var child = parts(host, root, id, progress);
            if (child == null) continue;
            ordinary -= GhostComponentDomains.essence(root, id);
            actual += child.actual();
        }
        if (ordinary > 0)
            actual += host.allowsAbilityRevivalStimulation() ? unitStrength(module, ordinary, progress) : ordinary;
        return Math.min(Double.MAX_VALUE, actual);
    }

    /** 单一形态无需拆分。只读运行时层数，不查询开域权限或配平，避免循环求值。 */
    public static GhostParts.Strength parts(GhostModuleHost host, GhostModuleData.Entry root, ResourceLocation id,
                                            GhostRevival progress) {
        var parts = GhostModuleRegistry.parts(id);
        if (parts == GhostParts.SINGLE) return null;
        var type = GhostModuleRegistry.get(id);
        double unit = GhostComponentDomains.essence(root, id);
        if (host.allowsAbilityRevivalStimulation()) unit = unitStrength(type, unit, progress);
        int layers = 0;
        if (parts.stackWithDomain() && root.customFlag("domainOpen")) {
            String owner = root.customString("domainGeometry");
            if (owner.isEmpty() ? root.id().equals(id) : owner.equals(id.toString())) {
                // 客户端和纯数据宿主读取同步快照。服务端仅在鬼域确实存在时给出加成。
                if (ModuleGhostDomains.level(host) == null) layers = root.customInt("domainLayer");
                else {
                    var active = ModuleGhostDomains.current(host, root.id());
                    if (active != null) layers = active.getLayer();
                }
                layers = Math.clamp(layers, 0, GhostComponentDomains.unlockedLayers(root, id));
            }
        }
        return parts.resolve(progress, unit, layers);
    }

    /** 单体换算供独立组成和鬼域共用，不能以已叠加的模块总值再次展开。 */
    public static double unitStrength(GhostModule module, double essence, GhostRevival revival) {
        if (revival.dormant()) return 0;
        double strength = module.unitStrength(essence, revival);
        return Double.isFinite(strength) ? Math.max(0, strength) : 0;
    }
}
