package com.qidate.qisplan2.ghost.module;

import com.qidate.qisplan2.ghost.module.data.GhostModuleData;
import com.qidate.qisplan2.ghost.module.composition.GhostComponentDomains;
import net.minecraft.resources.ResourceLocation;

/** 数值和上限属于主实例。能力、状态机及强度公式只读取这个不可变快照。 */
public record GhostRevival(double value, double maximum) {
    public GhostRevival {
        if (!Double.isFinite(value) || !Double.isFinite(maximum) || maximum <= 0)
            throw new IllegalArgumentException("Invalid revival value or maximum");
        value = Math.min(value, maximum);
    }

    /** 从旧计时迁移时以原自然恢复速度折算，不再持有倒计时。 */
    public static double fromLegacySleep(ResourceLocation id, double current, double ticks) {
        if (ticks <= 0 || !Double.isFinite(ticks)) return current;
        var module = GhostModuleRegistry.get(id);
        double recovery = module == null ? 1 : module.dormantRecoveryPerSecond();
        return Math.min(current, -Math.min(Double.MAX_VALUE, ticks / 20 * recovery));
    }

    public static double maximum(ResourceLocation id) {
        var module = GhostModuleRegistry.get(id);
        return module == null ? 100 : module.getMaxRevival();
    }

    public static GhostRevival of(GhostModuleData.Entry root) {
        return new GhostRevival(root.revival(), maximum(root.id()));
    }

    public static GhostRevival of(GhostModuleHost host, ResourceLocation id) {
        var root = GhostComponentDomains.root(host, id);
        return root == null ? new GhostRevival(-1, 100) : of(root);
    }

    /** 按能力或规则的声明方检查。不可变宿主没有复苏时钟，负值仍强制休眠。 */
    public boolean allows(GhostModuleHost host, ResourceLocation owner) {
        var module = GhostModuleRegistry.get(owner);
        return module != null && !dormant()
                && (!host.allowsAbilityRevivalStimulation() || atPercent(module.unlockPercent()));
    }

    public boolean dormant() { return value < 0; }
    public double fraction() { return Math.max(0, value) / maximum; }
    public boolean atPercent(double percent) { return value >= maximum * percent / 100; }
}
