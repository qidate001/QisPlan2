package com.qidate.qisplan2.ghost.module.host;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;

/** 原版地面寻路器要求 Mob。仅为正在寻路的玩家惰性构造一个人形探针，绝不添加到世界。 */
final class GhostWalkingPath {
    private Zombie probe;
    private Path path;
    private long refresh;
    private BlockPos target;

    void reset() { path = null; target = null; probe = null; refresh = 0; }

    Vec3 next(ServerPlayer player, Vec3 destination) {
        if (player.position().distanceToSqr(destination) < .64) return null;
        var point = BlockPos.containing(destination);
        long now = player.level().getGameTime();
        if (probe == null || probe.level() != player.level()) {
            reset();
            probe = new Zombie(player.level());
        }
        // 跟随移动目标时也限制重算频率，避免每刻搜索整条路径。
        if (now >= refresh || !point.equals(target) && now >= refresh-10) {
            target = point;
            probe.setPos(player.position());
            probe.setOnGround(player.onGround());
            path = probe.getNavigation().createPath(point,0);
            refresh = now + 15;
        }
        while (path != null && !path.isDone()) {
            var next = path.getNextEntityPos(player);
            if (next.distanceToSqr(player.position()) > .36) return next;
            path.advance();
        }
        return null;
    }
}
