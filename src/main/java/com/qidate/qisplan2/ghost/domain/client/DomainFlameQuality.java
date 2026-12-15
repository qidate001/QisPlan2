package com.qidate.qisplan2.ghost.domain.client;

import com.qidate.qisplan2.QisPlan2;
import com.qidate.qisplan2.ghost.domain.particle.DomainFlameOptions;
import com.qidate.qisplan2.ghost.isolation.client.ClientGhostIsolationManager;
import net.minecraft.client.Minecraft;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;

import java.util.Locale;
import java.util.Objects;

/** 仅在客户端渲染线程首次使用时识别图形环境，不在资源加载线程查询 GL。 */
public final class DomainFlameQuality {
    private DomainFlameQuality() {}
    private enum Mode { FULL, LITE, SAFE }
    private static Mode selected;

    /** 启动参数优先，安卓启动器可能将系统名伪装为 Linux，因此同时检查运行时和图形驱动。 */
    private static Mode mode() {
        if (selected != null) return selected;
        String option = System.getProperty("qisplan2.domainFlames", "auto").toLowerCase(Locale.ROOT);
        String gpu = GL11.glGetString(GL11.GL_RENDERER) + " " + GL11.glGetString(GL11.GL_VERSION);
        String platform = (gpu + " " + System.getProperty("os.name") + " "
                + System.getProperty("java.runtime.name") + " " + System.getProperty("java.home"))
                .toLowerCase(Locale.ROOT);
        boolean mobile = System.getenv("ANDROID_ROOT") != null || System.getenv("POJAV_RENDERER") != null
                || platform.contains("android") || platform.contains("pojav") || platform.contains("gl4es")
                || platform.contains("adreno") || platform.contains("mali-") || platform.contains("powervr")
                || platform.contains("turnip") || platform.contains("opengl es");
        selected = switch (option) {
            case "full" -> Mode.FULL;
            case "lite" -> Mode.LITE;
            case "safe" -> Mode.SAFE;
            default -> mobile ? Mode.LITE : Mode.FULL;
        };
        QisPlan2.LOGGER.info("[GhostDomain] Flame mode={} option={} GPU={}", selected, option, gpu);
        return selected;
    }

    /** 轻量模式保留其他组成的染色和雾，安全模式跳过整个大气后处理。 */
    public static boolean atmosphere() { return mode() != Mode.SAFE; }
    public static boolean volumetric() { return mode() == Mode.FULL; }

    /** 所有鬼域共享每两刻两个采样点，沿用相机所在层的混色、空间归属和隔绝判定。 */
    static void animate(Minecraft client) {
        var level = client.level;
        if (level == null || client.isPaused() || (level.getGameTime() & 1) != 0 || volumetric()) return;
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
