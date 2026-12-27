package com.qidate.qisplan2.ghost.module.host;

import com.qidate.qisplan2.ghost.module.GhostModuleHost;
import com.qidate.qisplan2.ghost.module.composition.GhostCompositionView;
import com.qidate.qisplan2.ghost.module.host.player.PlayerGhostModuleHost;
import com.qidate.qisplan2.ghost.possession.manager.BalanceRecovery.Event;
import com.qidate.qisplan2.ghost.possession.suppression.GhostSuppressionSystem;
import net.minecraft.resources.ResourceLocation;

import java.util.function.Supplier;

/** 仅驭鬼者的体内模块共享配平，组成使用主模块预算。 */
public final class GhostBalanceUse {
    private final GhostModuleHost host;
    private final ResourceLocation id;
    private boolean finished, held;

    public GhostBalanceUse(GhostModuleHost host, ResourceLocation id) {
        this.host = host;
        this.id = id;
    }

    private static ResourceLocation root(GhostModuleHost host, ResourceLocation id) {
        return host instanceof GhostCompositionView child ? child.rootId() : id;
    }

    public static <T> T preview(GhostModuleHost host, ResourceLocation id, Supplier<T> action) {
        if (GhostCompositionView.physical(host) instanceof PlayerGhostModuleHost player)
            return GhostSuppressionSystem.preview(player.player(),root(host,id),action);
        return action.get();
    }

    static void signal(GhostModuleHost host, ResourceLocation id, Event event) {
        if (GhostCompositionView.physical(host) instanceof PlayerGhostModuleHost player)
            GhostSuppressionSystem.update(player.player(),root(host,id),event);
    }

    // 调度器同步推进首步，瞬发时 finish 先于 started。
    public void started() {
        if (finished) return;
        held = true;
        signal(host,id,Event.BEGIN);
    }

    public void finish(boolean success) {
        finished = true;
        if (held) signal(host,id,Event.END);
        else if (success) signal(host,id,Event.CAST);
    }
}
