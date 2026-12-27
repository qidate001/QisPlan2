package com.qidate.qisplan2.ghost.domain.client;

import com.qidate.qisplan2.ghost.domain.client.renderer.GhostDomainDepthTarget;
import com.qidate.qisplan2.ghost.isolation.client.GhostIsolationRegionTarget;
import com.qidate.qisplan2.ghost.isolation.client.renderer.GhostIsolationGpuData;
import net.minecraft.client.Minecraft;
import net.neoforged.bus.api.SubscribeEvent;
import com.qidate.qisplan2.ghost.domain.client.renderer.GhostDomainColorTarget;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;

public final class ClientGhostDomainEvents {

    private ClientGhostDomainEvents() {
    }

    @SubscribeEvent
    public static void onClientLogout(
            ClientPlayerNetworkEvent.LoggingOut event
    ) {
        ClientGhostDomainManager.clear();
        try {
            GhostDomainColorTarget.destroy();
            GhostDomainDepthTarget.destroy();
            GhostIsolationRegionTarget.destroy();
            GhostIsolationGpuData.destroy();
        } finally {
            Minecraft.getInstance().getMainRenderTarget().bindWrite(true);
        }
    }
}