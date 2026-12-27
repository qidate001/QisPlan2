package com.qidate.qisplan2.ghost.module;

import net.minecraft.resources.ResourceLocation;
import com.qidate.qisplan2.ghost.module.composition.GhostCompositionView;

/** 复苏只会强制唤醒，不会反过来把清醒的低复苏实例改成沉睡。 */
public final class GhostRuleControl {
    private GhostRuleControl() {}

    /** 每秒一个稳定窗口，避免逐刻掷骰，也避免恰好错过整秒触发的规则。 */
    public static boolean active(GhostModuleHost host, ResourceLocation id) {
        if (!host.allowsRules()) return false;
        if (!host.controlsIntrinsicModules()) return true;
        var revival = GhostRevival.of(host, id);
        if (!revival.atPercent(80) || revival.atPercent(90)) return true;
        // 组成共享同一次苏醒，避免同一厉鬼在同一秒内既清醒又沉睡。
        var root = host instanceof GhostCompositionView child ? child.rootId() : id;
        return window(revival, host.moduleWorld(id).gameTime(), root.hashCode());
    }

    static boolean window(GhostRevival revival, long tick, int offset) {
        int phase = Math.floorMod(Math.floorDiv(tick, 20) * 7 + offset, 10);
        return revival.atPercent(80 + phase);
    }

    /** 身体争夺和规则启动分开计算。只有任务实际操作身体时才消费这一权重。 */
    public static float grip(GhostRevival revival) {
        if (!revival.atPercent(90)) return 0;
        if (revival.atPercent(95)) return 1;
        return (float) (0.45 + (revival.fraction() - 0.9) * 9);
    }
}
