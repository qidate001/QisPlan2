package com.qidate.qisplan2.ghost;


import com.qidate.qisplan2.ghost.domain.GhostDomainServerManager;
import com.qidate.qisplan2.ghost.possession.manager.GhostPossessionManager;
import com.qidate.qisplan2.ghost.reboot.GhostRebootManager;
import net.minecraft.server.MinecraftServer;

import net.minecraft.server.level.ServerPlayer;

public final class GhostServerManager {

    private GhostServerManager() {}

    public static void tick(
            MinecraftServer server
    ) {

        /*
         * 驭鬼系统
         */
        GhostPossessionManager.tick(server);

        /*
         * 鬼域
         */
        GhostDomainServerManager.tick(server);

        // 鬼域统一由上面的 GhostDomainServerManager 推进，每个服务器 tick 只能执行一次。

        /*
         * 每个玩家时间记录
         */
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            GhostRebootManager.tick(player);
        }
    }
}