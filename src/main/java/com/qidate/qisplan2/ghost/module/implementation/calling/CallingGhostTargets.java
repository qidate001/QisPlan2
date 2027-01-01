package com.qidate.qisplan2.ghost.module.implementation.calling;
import com.qidate.qisplan2.ghost.module.environment.GhostActor;
import net.minecraft.server.level.ServerPlayer;

/** 目标查询与鬼石砖、关闭鬼门的阻隔检测；查询不改变模块状态。 */
public final class CallingGhostTargets {

    /**
     * 查询当前模块记录的有效运行时对象，不存在时返回 null。
     */
    public static ServerPlayer current(GhostActor host) {
        var data = CallingGhostState.read(host);
        if (!data.hasUUID("target")) return null;
        var player = host.findTarget(data.getUUID("target"));
        return player instanceof ServerPlayer serverPlayer && valid(host, serverPlayer) ? serverPlayer : null;
    }

    /**
     * 检查候选玩家是否存活、同维度且可以被当前厉鬼探测。
     */
    public static boolean valid(GhostActor host, ServerPlayer player) {
        return !host.isOrigin(player) && host.sameWorld(player) && player.isAlive() && !player.isCreative()
                && !player.isSpectator() && host.canDetectPlayer(player);
    }

    /**
     * 寻找可追踪目标，优先考虑红烛吸引，再沿用当前目标或筛选其他玩家。
     * 同时考虑阻隔和最近袭击后的目标避让冷却。
     */
    public static ServerPlayer available(GhostActor host) {
        var preferred = host.preferredTarget( 32,
                p -> p instanceof ServerPlayer server && valid(host, server) && canTrackPlayer(host, server));
        if (preferred instanceof ServerPlayer serverPlayer) return serverPlayer;
        ServerPlayer current = current(host);
        // 被阻隔时保留原目标，但不占用移动控制。
        if (current != null) return canTrackPlayer(host, current) ? current : null;
        var data = CallingGhostState.read(host);
        ServerPlayer best = null;
        int priority = Integer.MIN_VALUE;
        double distance = Double.MAX_VALUE;
        for (var player : host.nearbyPlayers(64)) {
            double squared = host.distanceToSqr(player);
            if (squared > 64 * 64 || !valid(host, player) || !canTrackPlayer(host, player)) continue;
            if (data.getInt("attackTargetCooldown") > 0 && data.hasUUID("recentlyAttacked")
                    && data.getUUID("recentlyAttacked").equals(player.getUUID())) continue;
            int candidatePriority = host.getPlayerTargetPriority(player);
            if (candidatePriority > priority || (candidatePriority == priority && squared < distance)) {
                best = player;
                priority = candidatePriority;
                distance = squared;
            }
        }
        return best;
    }

    /**
     * 把实体来源的位置转换成通用追踪检测输入，复用阻隔查询。
     */
    public static boolean canTrackPlayer(
            GhostActor ghost,
            ServerPlayer player
    ) {
        return ghost.canTrack(player);
    }
}
