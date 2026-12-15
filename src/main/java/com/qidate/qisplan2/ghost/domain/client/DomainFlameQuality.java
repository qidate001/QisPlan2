package com.qidate.qisplan2.ghost.domain.client;

import com.qidate.qisplan2.core.QisConfig;
import com.qidate.qisplan2.ghost.domain.particle.DomainFlameOptions;
import com.qidate.qisplan2.ghost.isolation.client.ClientGhostIsolationManager;
import net.minecraft.client.Minecraft;
import org.joml.Vector3f;

import java.util.Objects;

/** 安卓默认轻量渲染，其他平台默认完整渲染。轻量模式使用球形染色代替体积火幕。 */
public final class DomainFlameQuality {
    private DomainFlameQuality() {}

    /** 保留诊断用的安全模式，只有显式指定时才禁用整个大气后处理。 */
    private static final boolean SAFE = "safe".equalsIgnoreCase(System.getProperty("qisplan2.domainFlames"));
    public static boolean atmosphere() { return !SAFE; }

    /** 配置保存后下一帧重新选择已加载的程序，无需重新进入世界。 */
    public static boolean volumetric() {
        return !SAFE && !QisConfig.CLIENT.LIGHTWEIGHT_DOMAIN_RENDERING.get();
    }

    /** 仅显式禁用后处理的安全模式需要用火星提示鬼域范围。 */
    static void animate(Minecraft client) {
        var level = client.level;
        if (!SAFE || level == null || client.isPaused() || (level.getGameTime() & 1) != 0) return;
        var camera = client.gameRenderer.getMainCamera().getPosition();
        var dimension = level.dimension().location();
        for (int i=0; i<2; i++) {
            double x=camera.x+level.random.nextDouble()*16-8;
            double y=camera.y+level.random.nextDouble()*6-2;
            double z=camera.z+level.random.nextDouble()*16-8;
            for (var domain : ClientGhostDomainManager.getDomains()) {
                if (!domain.getDimension().equals(dimension) || domain.flames().isEmpty()
                        || !domain.contains(x,y,z) || !Objects.equals(domain.getSourceRegionUUID(),
                        ClientGhostIsolationManager.getRegionId(dimension,x,y,z))) continue;
                var tint=domain.palette();
                level.addParticle(new DomainFlameOptions(new Vector3f(tint.red(),tint.green(),tint.blue())),x,y,z,0,0,0);
                break;
            }
        }
    }
}
