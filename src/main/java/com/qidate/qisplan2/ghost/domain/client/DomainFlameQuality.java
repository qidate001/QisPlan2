package com.qidate.qisplan2.ghost.domain.client;

import com.qidate.qisplan2.ghost.module.implementation.fire.GhostFireModuleDomain.GhostDomainFlames;
import com.qidate.qisplan2.ghost.domain.particle.DomainFlameOptions;
import com.qidate.qisplan2.ghost.isolation.client.ClientGhostIsolationManager;
import net.minecraft.client.Minecraft;
import org.joml.Vector3f;

import java.util.Objects;

/** 安全模式下独立显示火星。 */
public final class DomainFlameQuality {
    private DomainFlameQuality() {}

    /** 仅显式禁用后处理的安全模式需要用火星提示鬼域范围。 */
    static void animate(Minecraft client) {
        var level = client.level;
        if (DomainRenderQuality.atmosphere() || level == null || client.isPaused() || (level.getGameTime() & 1) != 0) return;
        var camera = client.gameRenderer.getMainCamera().getPosition();
        var dimension = level.dimension().location();
        for (int i=0; i<2; i++) {
            double x=camera.x+level.random.nextDouble()*16-8;
            double y=camera.y+level.random.nextDouble()*6-2;
            double z=camera.z+level.random.nextDouble()*16-8;
            for (var domain : ClientGhostDomainManager.getDomains()) {
                if (!domain.getDimension().equals(dimension) || !domain.hasEffect(GhostDomainFlames.class)
                        || !domain.contains(x,y,z) || !Objects.equals(domain.getSourceRegionUUID(),
                        ClientGhostIsolationManager.getRegionId(dimension,x,y,z))) continue;
                var tint=domain.palette();
                level.addParticle(new DomainFlameOptions(new Vector3f(tint.red(),tint.green(),tint.blue())),x,y,z,0,0,0);
                break;
            }
        }
    }
}
