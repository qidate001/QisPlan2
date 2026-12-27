package com.qidate.qisplan2.ghost.possession.suppression;

import com.qidate.qisplan2.core.ModAttachments;
import com.qidate.qisplan2.ghost.possession.manager.BalanceRecovery;
import com.qidate.qisplan2.ghost.module.GhostHostProperties;
import com.qidate.qisplan2.ghost.module.GhostModuleRegistry;
import com.qidate.qisplan2.ghost.module.GhostRevival;
import com.qidate.qisplan2.ghost.module.host.player.PlayerGhostModuleHost;
import com.qidate.qisplan2.ghost.possession.manager.BalancePlan;
import com.qidate.qisplan2.ghost.possession.manager.GhostSuppressionAllocationHandler;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;

import java.util.LinkedHashMap;
import java.util.function.Supplier;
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
    private record Snapshot(int tick, BalancePlan saved, BalanceRecovery recovery, BalancePlan.Result result) {}

    public static BalanceRecovery recovery(Player player) {
        return player.getData(ModAttachments.BALANCE_RECOVERY);
    }

    public static void update(Player player, ResourceLocation root, BalanceRecovery.Event event) {
        if (player.level().isClientSide()) return;
        if (event == BalanceRecovery.Event.CAST && GhostSuppressionAllocationHandler.get(player).links().stream()
                .noneMatch(l -> l.source().equals(root) && l.amount() != l.daily())) return;
        var before = recovery(player);
        var after = before.update(root, player.level().getGameTime(), event);
        if (before != after) player.setData(ModAttachments.BALANCE_RECOVERY, after);
    }

    // 预判和首次执行也必须看到普通档可用的强度，但校验失败不能改变真实压制或发包。
    private record Preview(Player player, ResourceLocation root, double fraction, Preview parent) {}
    private static final ThreadLocal<Preview> PREVIEW = new ThreadLocal<>();

    public static <T> T preview(Player player, ResourceLocation root, Supplier<T> action) {
        var plan = GhostSuppressionAllocationHandler.get(player);
        if (plan.links().isEmpty() || recovery(player).progress(root,player.level().getGameTime()) == 0 ||
                plan.links().stream().noneMatch(l -> l.source().equals(root) && l.daily() != l.amount()))
            return action.get();
        var previous = PREVIEW.get();
        if (previous != null && previous.player == player && previous.root.equals(root)) return action.get();
        var result = resolve(player, plan);
        double fraction = plan.layout(result.strengths().keySet()).castingFraction(root,result);
        PREVIEW.set(new Preview(player,root,fraction,previous));
        try {
            return action.get();
        } finally {
            if (previous == null) PREVIEW.remove();
            else PREVIEW.set(previous);
        }
    }

    private static final Map<Player, Snapshot> CACHE = new WeakHashMap<>();

    public static double getSuppression(Player player, ResourceLocation target) {
        var result = snapshot(player);
        return result == null ? 0 : result.suppression(target);
    }

    public static double abilityFraction(Player player, ResourceLocation source) {
        for (Preview p = PREVIEW.get(); p != null; p = p.parent)
            if (p.player == player && p.root.equals(source)) return p.fraction;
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
        var recovery = recovery(player);
        if (snapshot == null || snapshot.tick != player.tickCount || snapshot.saved != saved || snapshot.recovery != recovery) {
            var values = snapshot != null && snapshot.tick == player.tickCount && snapshot.saved == saved
                    ? snapshot.result.strengths() : strengths(player);
            long now = player.level().getGameTime();
            snapshot = new Snapshot(player.tickCount, saved, recovery,
                    saved.layout(values.keySet()).evaluate(values, id -> recovery.progress(id,now)));
            CACHE.put(player, snapshot);
        }
        return snapshot.result;
    }
}
