package com.qidate.qisplan2.ghost.domain;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

public final class GhostDomainServerManager {

    private static final GhostDomainTiming TIMING=new GhostDomainTiming("server-domain");
    private GhostDomainServerManager() {}

    public static void tick(
            MinecraftServer server
    ) {

        long before=System.nanoTime();
        int count=0;
        for (ServerLevel level : server.getAllLevels()) {
            /*
             * 执行鬼域自身行为
             */
            var manager=GhostDomainManager.get(level);
            manager.tick();
            count+=manager.getDomains().size();
        }
        TIMING.record(before,count);
    }
}