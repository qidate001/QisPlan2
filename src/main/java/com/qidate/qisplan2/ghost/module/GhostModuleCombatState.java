package com.qidate.qisplan2.ghost.module;
import com.qidate.qisplan2.ghost.module.host.ModuleGhostDomains;

import com.qidate.qisplan2.ghost.module.host.GhostEnvironmentAdapters;
import com.qidate.qisplan2.ghost.curse.CurseManager;

import com.qidate.qisplan2.ghost.module.data.GhostModuleData;
import com.qidate.qisplan2.ghost.module.suppression.GhostSuppression;
import com.qidate.qisplan2.ghost.module.suppression.GhostSuppressionState;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import java.util.List;

/**
 * 通用模块的压制入睡、沉睡恢复与短时袭击状态。
 * 数据跟随模块迁移，逻辑只依赖宿主接口，不识别实体、玩家、方块或物品。
 * 只记录连续完全压制进度；负复苏决定休眠，手动沉睡与死机另行控制。
 */
public final class GhostModuleCombatState {
    public static final String KEY = "qisplan2:combat";
    private GhostModuleCombatState() {}

    /** 自主规则和行为只由模块沉睡及裁决死机决定，旧临时死机不再参与。 */
    public static boolean available(GhostModuleData.Entry entry) {
        return !entry.sleeping() && !entry.deadlocked();
    }
    public static final double PRESSURE_THRESHOLD = 6000;

    /** 基准 1.5 倍约五分钟；平方加速不设倍率上限，无解压制用独立的二十倍速度。 */
    private static double pressureRate(double pressure, double intensity) {
        if (pressure == Double.POSITIVE_INFINITY) return 20;
        double ratio = Math.max(1, pressure / Math.max(0.001, intensity) / 1.5);
        return Math.min(1e100, ratio * ratio);
    }
    /** 沿用原压制深度上限，按模块的负值恢复速度换算为复苏单位。 */
    public static double dormancyLimit(double pressure, double intensity, double recovery) {
        double seconds = pressure == Double.POSITIVE_INFINITY ? 86400 : 600 * pressureRate(pressure, intensity);
        return Math.min(Double.MAX_VALUE, seconds * recovery);
    }

    /** 显式的一秒普通压制；纯袭击入口不得调用。每次命中替换强度并刷新到期，不累加持续时间。 */
    public static void suppressForOneSecond(GhostModuleHost host, double strength) {
        if (!(host instanceof GhostModuleCustomDataModifier data) || !Double.isFinite(strength) || strength <= 0) return;
        for (var entry : List.copyOf(host.getModules())) {
            var custom = data.getModuleCustomData(entry.id());
            var combat = custom.getCompound(KEY).copy();
            combat.putDouble("attackStrength", strength);
            combat.putLong("attackUntil", host.moduleWorld(entry.id()).gameTime() + 20);
            custom.put(KEY, combat); data.setModuleCustomData(entry.id(), custom);
        }
    }
    /** 查询短时袭击权限；时间到即失效，不依赖下一轮清理 tick。 */
    public static GhostSuppressionState attackSuppression(GhostModuleHost host, ResourceLocation id) {
        var entry = host.moduleEntry(id);
        if (entry == null || !entry.hasCustomKey(KEY, "attackUntil")) return GhostSuppressionState.NONE;
        var data = entry.customDataKeys(KEY).getCompound(KEY);
        if (!data.contains("attackUntil") || data.getLong("attackUntil") <= host.moduleWorld(id).gameTime()) return GhostSuppressionState.NONE;
        double strength = data.getDouble("attackStrength");
        if (!Double.isFinite(strength) || strength <= 0) return GhostSuppressionState.NONE;
        return new GhostSuppressionState(new GhostSuppression(GhostSuppression.Kind.NORMAL, strength).level(entry.essence()),
                GhostSuppression.Level.NONE, strength);
    }
    /**
     * 在宿主原有 ModuleTick 中推进，不扫描世界或重新遍历压制来源。
     * 同一游戏 tick 重复派发只结算一次；卸载时间不补算，模块迁移不继承旧宿主时钟。
     */
    public static void tick(GhostModuleHost host) {
        if (!(host instanceof GhostModuleDataModifier state) || !(host instanceof GhostModuleCustomDataModifier data)) return;
        for (var entry : List.copyOf(host.getModules())) {
            var definition = GhostModuleRegistry.get(entry.id());
            // 兼容读档及命令直接修改到高复苏的实例。满复苏判定前必须先解除沉睡。
            if (definition != null && entry.manualSleeping() && GhostRevival.of(entry).atPercent(80))
                state.setSleeping(entry.id(), false);
            var suppression = host.suppression(entry.id());
            boolean complete = suppression.external() == GhostSuppression.Level.COMPLETE
                    || suppression.internal() == GhostSuppression.Level.COMPLETE;
            double previous = entry.customNumber(KEY, "pressureProgress");
            boolean attack = entry.hasCustomKey(KEY, "attackUntil");
            boolean ticking = definition != null && !entry.deadlocked() && host.allowsAbilityRevivalStimulation();
            if (!complete && previous == 0 && !attack && (!ticking || entry.revival() >= definition.getMaxRevival())) continue;

            long now = host.moduleWorld(entry.id()).gameTime();
            boolean second = now > 0 && now % 20 == 0;
            if (!complete && previous == 0 && !attack && !entry.dormant() && !second) continue;
            if (entry.hasCustomKey(KEY,"lastTick") && entry.customNumber(KEY,"lastTick") == now) continue;

            // 多部分形态全部休眠时有效本质可能为零，不能据此把压制倍率放大到近乎无穷。
            double basis = complete ? entry.essence() : 0;
            if (basis <= 0) basis = entry.intensity();
            double progress = complete ? Math.min(PRESSURE_THRESHOLD, previous + pressureRate(suppression.pressure(), basis)) : 0;
            boolean draining = progress >= PRESSURE_THRESHOLD;
            boolean changeRevival = ticking && host.carriesModule(entry.id());
            double next = entry.revival();
            boolean stimulate = false;
            if (changeRevival && draining) {
                double floor = -dormancyLimit(suppression.pressure(), basis, definition.dormantRecoveryPerSecond());
                // 已经更深的休眠不会被较弱的压制抬高。压制期间不同时结算自然增长。
                if (next > floor) {
                    next = Math.max(floor, next - definition.suppressedRevivalLossPerSecond() / 20);
                    if (Math.abs(next) < 1e-10) next = 0;
                }
            } else if (changeRevival && entry.dormant()) {
                var body = GhostEnvironmentAdapters.bearer(host);
                double multiplier = body == null ? 1 : CurseManager.revivalMultiplier(body);
                next += definition.dormantRecoveryPerSecond() * multiplier / 20;
                if (next >= -1e-10) next = 0;
            } else if (changeRevival && second && next < definition.getMaxRevival()) {
                stimulate = true;
            }
            boolean expire = attack && entry.customNumber(KEY, "attackUntil") <= now;
            if (!expire && previous == progress && next == entry.revival() && !stimulate) continue;
            var custom = data.getModuleCustomData(entry.id());
            var combat = custom.getCompound(KEY);
            combat.putLong("lastTick", now);
            if (progress > 0) combat.putDouble("pressureProgress", progress);
            else combat.remove("pressureProgress");
            if (expire) {
                combat.remove("attackUntil");
                combat.remove("attackStrength");
            }
            custom.put(KEY, combat);
            data.setModuleCustomData(entry.id(), custom);
            if (next != entry.revival()) state.setRevival(entry.id(), next);
            if (stimulate) {
                var domain = ModuleGhostDomains.current(host, entry.id());
                double gain = definition.getNaturalRevivalRate();
                if (domain != null) gain += definition.domainRevivalPerSecond(domain.getLayer());
                if (gain > 0) new GhostModuleContext(host, entry.id()).addRevival(gain);
            }
            if (entry.manualSleeping() && GhostRevival.of(host, entry.id()).atPercent(80))
                state.setSleeping(entry.id(), false);
        }
    }

    /** 触犯休眠规则只推进负复苏，最多到零；手动沉睡、死机和持续压制不能靠触犯解除。 */
    public static void disturbed(GhostModuleHost host, ResourceLocation id) {
        if (host instanceof com.qidate.qisplan2.ghost.module.composition.GhostCompositionView view) {
            disturbed(view.parent(), view.rootId());
            return;
        }
        if (!(host instanceof GhostModuleCustomDataModifier data) || !(host instanceof GhostModuleDataModifier state)) return;
        var entry = host.moduleEntry(id);
        var type = GhostModuleRegistry.get(id);
        if (type == null || entry == null || !entry.dormant() || entry.manualSleeping() || entry.deadlocked()
                || entry.customNumber(KEY, "pressureProgress") > 0 || !host.allowsAbilityRevivalStimulation()) return;
        long now = host.moduleWorld(id).gameTime();
        double elapsed = now - entry.customNumber(KEY,"lastDisturbed");
        if (entry.hasCustomKey(KEY,"lastDisturbed") && elapsed >= 0 && elapsed < 20) return;
        var custom = data.getModuleCustomData(id);
        var combat = custom.getCompound(KEY);
        combat.putLong("lastDisturbed", now);
        custom.put(KEY, combat);
        data.setModuleCustomData(id, custom);
        double gain = 5 * Math.sqrt(Math.max(1, entry.intensity())) * type.dormantRecoveryPerSecond();
        state.setRevival(id, Math.min(0, entry.revival() + gain));
    }
}
