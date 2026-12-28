package com.qidate.qisplan2.ghost.module.host.player;

import com.qidate.qisplan2.ghost.module.suppression.GhostSuppressionState;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import com.qidate.qisplan2.ghost.module.host.GhostPersistentSuppression;
import com.qidate.qisplan2.ghost.curse.CurseManager;
import java.util.List;
import com.qidate.qisplan2.ghost.domain.GhostDomain;
import com.qidate.qisplan2.ghost.domain.GhostDomainConflict;
import com.qidate.qisplan2.ghost.domain.GhostDomainManager;
import java.util.HashMap;
import java.util.Map;
import java.util.WeakHashMap;

/** 只在玩家查看诊断时旁听本来就会执行的压制判定，不能为了 HUD 再触发一次保护。 */
public final class GhostRuntimeMonitor {
    private static final Map<ServerPlayer, GhostRuntimeMonitor> OPEN = new WeakHashMap<>();
    private final Map<ResourceLocation, Sample> samples = new HashMap<>();
    private int lastRequest;
    private Break recent;
    private final Map<ResourceLocation, Trigger> triggers = new HashMap<>();

    public record Trigger(ResourceLocation rule, int tick, ResourceLocation dimension) {}

    /** 仅旁听实际触发的事件，避免瞬时规则在两次 F4 刷新之间消失。 */
    public static void observeRule(com.qidate.qisplan2.ghost.module.GhostModuleHost host,
                                   ResourceLocation module, ResourceLocation rule) {
        if (OPEN.isEmpty() || !host.controlsIntrinsicModules()) return;
        var physical = com.qidate.qisplan2.ghost.module.composition.GhostCompositionView.physical(host);
        if (!(physical instanceof PlayerGhostModuleHost owner) || !(owner.player() instanceof ServerPlayer player)) return;
        var monitor = OPEN.get(player);
        if (monitor == null) return;
        int tick = player.getServer().getTickCount();
        if (tick - monitor.lastRequest <= 24)
            monitor.triggers.put(module, new Trigger(rule, tick, player.level().dimension().location()));
    }

    Trigger recentTrigger(ResourceLocation module) { return triggers.get(module); }
    public record Break(int tick, ResourceLocation dimension, ResourceLocation winner, String winnerId,
                        double power, ResourceLocation loser, String loserId, double resistance) {}

    /** 破域在两次 HUD 采样之间即可消失。只给正在查看的当事人留一条数值快照。 */
    public static void observeBreak(GhostDomainManager manager, GhostDomainConflict.Result solved, GhostDomain loser) {
        if (OPEN.isEmpty()) return;
        for (var duel : solved.duels(loser.getId())) {
            if (duel.outcome()!=GhostDomainConflict.Outcome.BROKEN) continue;
            var winner = manager.get(duel.opponent());
            if (winner==null) continue;
            OPEN.forEach((viewer,monitor) -> {
                int tick=viewer.getServer().getTickCount();
                if (tick-monitor.lastRequest>24 || !viewer.level().dimension().equals(loser.getDimension())) return;
                if (!viewer.getUUID().equals(winner.getSourceUUID()) && !viewer.getUUID().equals(loser.getSourceUUID())) return;
                monitor.recent=new Break(tick,loser.getDimension().location(),winner.getType(),winner.getId().toString().substring(0,6),
                        winner.getStrength(),loser.getType(),loser.getId().toString().substring(0,6),loser.getStrength());
            });
        }
    }
    public Break recentBreak(ServerPlayer viewer) {
        return recent != null && viewer.getServer().getTickCount()-recent.tick()<100
                && viewer.level().dimension().location().equals(recent.dimension()) ? recent : null;
    }
    public record Sample(int tick, GhostSuppressionState raw, GhostSuppressionState result,
                         List<CurseManager.SuppressionBlocker> blockers) {}
    private GhostRuntimeMonitor(int tick) { lastRequest = tick; }

    public static GhostRuntimeMonitor request(ServerPlayer player) {
        int tick = player.getServer().getTickCount();
        var monitor = OPEN.get(player);
        if (monitor != null && tick - monitor.lastRequest < 8) return null;
        if (monitor == null) {
            monitor = new GhostRuntimeMonitor(tick);
            OPEN.put(player, monitor);
        }
        if (tick - monitor.lastRequest > 24) monitor.triggers.clear();
        monitor.triggers.values().removeIf(t -> tick - t.tick() >= 100 || !player.level().dimension().location().equals(t.dimension()));
        monitor.lastRequest = tick;
        monitor.samples.values().removeIf(sample -> tick - sample.tick() > 12);
        return monitor;
    }

    static void observe(ServerPlayer player, ResourceLocation module, GhostSuppressionState raw, GhostSuppressionState result) {
        if (OPEN.isEmpty()) return;
        var monitor = OPEN.get(player);
        if (monitor == null) return;
        int tick = player.getServer().getTickCount();
        if (tick - monitor.lastRequest > 24) { OPEN.remove(player); return; }
        var previous = monitor.samples.get(module);
        if (previous != null && previous.tick() == tick && previous.raw().equals(raw) && previous.result().equals(result)) return;
        var report = raw.pressure() > 0 ? GhostPersistentSuppression.protectionReport(player) : null;
        var blockers = report != null && report.raw().equals(raw) && report.effective().equals(result)
                ? List.copyOf(report.blockers()) : List.<CurseManager.SuppressionBlocker>of();
        monitor.samples.put(module, new Sample(tick, raw, result, blockers));
    }

    public Sample get(ResourceLocation module) { return samples.get(module); }
}
