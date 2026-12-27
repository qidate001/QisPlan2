package com.qidate.qisplan2.ghost.possession.suppression;

import com.qidate.qisplan2.ghost.module.GhostHostProperties;
import com.qidate.qisplan2.ghost.module.GhostModuleRegistry;
import com.qidate.qisplan2.ghost.module.GhostRevival;
import com.qidate.qisplan2.ghost.module.host.player.PlayerGhostModuleHost;
import com.qidate.qisplan2.ghost.possession.manager.BalancePlan;
import com.qidate.qisplan2.ghost.possession.manager.GhostSuppressionAllocationHandler;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.WeakHashMap;

public final class GhostSuppressionSystem {
    private GhostSuppressionSystem() {}

    public static Map<ResourceLocation, Double> strengths(Player player) {
        var host = new PlayerGhostModuleHost(player);
        var accepted = host.bearing().accepted();
        Map<ResourceLocation, Double> result = new LinkedHashMap<>();
        for (var entry : host.getModules()) {
            var module = GhostModuleRegistry.get(entry.id());
            result.put(entry.id(), module == null || !accepted.contains(entry.id()) ? 0d :
                    GhostHostProperties.actualStrength(module, entry.intensity(), GhostRevival.of(entry)));
        }
        return result;
    }

    // 同一刻内的多个复苏来源共享结算前的快照，避免先后顺序影响压制。
    private record Snapshot(int tick, BalancePlan saved, BalancePlan.Result result) {}
    private static final Map<Player, Snapshot> CACHE = new WeakHashMap<>();

    public static double getSuppression(Player player, ResourceLocation target) {
        var result = snapshot(player);
        return result == null ? 0 : result.suppression(target);
    }

    public static double abilityFraction(Player player, ResourceLocation source) {
        var result = snapshot(player);
        return result == null ? 1 : result.abilityFraction(source);
    }

    private static BalancePlan.Result snapshot(Player player) {
        if (player == null) return null;
        var saved = GhostSuppressionAllocationHandler.get(player);
        if (saved.links().isEmpty()) return null;
        return resolve(player, saved);
    }

    private static synchronized BalancePlan.Result resolve(Player player, BalancePlan saved) {
        var snapshot = CACHE.get(player);
        if (snapshot == null || snapshot.tick != player.tickCount || snapshot.saved != saved) {
            var values = strengths(player);
            snapshot = new Snapshot(player.tickCount, saved, saved.layout(values.keySet()).evaluate(values));
            CACHE.put(player, snapshot);
        }
        return snapshot.result;
    }
}
