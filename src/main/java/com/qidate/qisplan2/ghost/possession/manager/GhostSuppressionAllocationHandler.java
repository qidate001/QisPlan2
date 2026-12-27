package com.qidate.qisplan2.ghost.possession.manager;

import com.qidate.qisplan2.core.ModAttachments;
import com.qidate.qisplan2.ghost.possession.suppression.GhostSuppressionSystem;
import com.qidate.qisplan2.ghost.module.host.player.PlayerGhostData;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

import java.util.LinkedHashSet;

public final class GhostSuppressionAllocationHandler {
    private GhostSuppressionAllocationHandler() {}

    public static BalancePlan get(Player player) {
        return player.getData(ModAttachments.GHOST_SUPPRESSION_ALLOCATION);
    }

    public static void update(ServerPlayer player, BalancePlan plan) {
        var owned = new LinkedHashSet<ResourceLocation>();
        for (var entry : PlayerGhostData.getModules(player)) owned.add(entry.id());
        if (!plan.validFor(owned)) {
            player.syncData(ModAttachments.GHOST_SUPPRESSION_ALLOCATION);
            return;
        }
        var old = get(player).links();
        var next = plan.links();
        // 客户端一次编辑一项。位置变动和删除不改写已有的固定值。
        int edited = -1;
        if (next.size() == old.size()+1) edited = old.size();
        else if (next.size() == old.size()) {
            for (int i=0; i<next.size(); i++) {
                if (old.get(i).amount() != next.get(i).amount() || old.get(i).daily() != next.get(i).daily()
                        || old.get(i).percent() != next.get(i).percent()) {
                    edited = i;
                    break;
                }
            }
        }
        if (edited >= 0) plan = plan.capped(edited, GhostSuppressionSystem.strengths(player));
        player.setData(ModAttachments.GHOST_SUPPRESSION_ALLOCATION, plan);
    }

    public static void clear(Player player) {
        player.setData(ModAttachments.GHOST_SUPPRESSION_ALLOCATION, BalancePlan.EMPTY);
    }

    public static void removeByGhost(Player player, ResourceLocation id) {
        var plan = get(player);
        var remaining = new LinkedHashSet<>(plan.cards().keySet());
        if (remaining.remove(id)) player.setData(ModAttachments.GHOST_SUPPRESSION_ALLOCATION, plan.layout(remaining));
    }
}
