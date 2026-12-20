package com.qidate.qisplan2.ghost.module.host.player;

import com.qidate.qisplan2.ghost.module.suppression.GhostSuppressionState;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import com.qidate.qisplan2.ghost.module.host.GhostPersistentSuppression;
import com.qidate.qisplan2.ghost.curse.CurseManager;
import java.util.List;
import java.util.HashMap;
import java.util.Map;
import java.util.WeakHashMap;

/** 只在玩家查看诊断时旁听本来就会执行的压制判定，不能为了 HUD 再触发一次保护。 */
public final class GhostRuntimeMonitor {
    private static final Map<ServerPlayer, GhostRuntimeMonitor> OPEN = new WeakHashMap<>();
    private final Map<ResourceLocation, Sample> samples = new HashMap<>();
    private int lastRequest;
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
