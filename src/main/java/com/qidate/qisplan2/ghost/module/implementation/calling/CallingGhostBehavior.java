package com.qidate.qisplan2.ghost.module.implementation.calling;

import com.qidate.qisplan2.ghost.module.environment.GhostActor;
import com.qidate.qisplan2.ghost.module.ability.GhostTargetParameters;
import com.qidate.qisplan2.ghost.module.GhostRuleTask;
import net.minecraft.world.phys.Vec3;
import java.util.EnumSet;

/**
 * 取得移动、朝向控制后才跟随。探测是否可运行不绑定目标，也不修改实体物理状态，
 * 因此强度调度器探测竞争行为时不会抢先产生世界操作。
 */
public final class CallingGhostBehavior extends GhostRuleTask {
    private final GhostActor host;
    private boolean previousNoPhysics;
    private boolean previousNoGravity;

    /**
     * 绑定当前实体并声明移动与视线控制需求。
     * 构造阶段不修改实体物理状态，取得执行权后才在 start 中接管。
     */
    public CallingGhostBehavior(GhostActor host) {
        this.host = host;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    /**
     * 判断当前行为是否可以开始执行。
     * 检查行为需要的模块状态、环境或目标条件，交由 Goal 调度器决定是否取得控制。
     */
    @Override public boolean canUse() {
        return host.isActive() && host.canSteer() && CallingGhostTargets.available(host) != null;
    }

    /**
     * 重新检查行为是否仍可继续。
     * 条件不满足时由调度器停止行为，释放占用的控制资源。
     */
    @Override public boolean canContinueToUse() { return canUse(); }

    /**
     * 声明此行为需要每 tick 更新，避免目标观察或动作推进被默认调度间隔跳过。
     */
    @Override public boolean requiresUpdateEveryTick() { return true; }

    /**
     * 取得移动控制后保存旧物理状态，开启悬浮跟随并重建转身观察基线。
     * 不会把被其他模块抢占期间的朝向变化计入本轮跟随。
     */
    @Override public void start() {
        if (!host.beginFollowing()) return;
        previousNoPhysics = host.noPhysics();
        previousNoGravity = host.isNoGravity();
        var data = CallingGhostState.read(host);
        data.putBoolean("physicsOwned", true);
        data.putBoolean("previousNoPhysics", previousNoPhysics);
        data.putBoolean("previousNoGravity", previousNoGravity);
        // 被其他模块抢占期间的转身不计入本次跟随，重新建立观察基线。
        data.putBoolean("hasLastPlayerRotation", false);
        data.putBoolean("callInitialized", false);
        CallingGhostState.write(host, data);
        host.setNoPhysics(true);
        host.setNoGravity(true);
        host.stopNavigation();
    }

    /**
     * 恢复取得控制前的碰撞与重力状态，并停止运动与导航。
     * 清除物理控制标记和观察基线，避免影响共享实体上的其他模块。
     */
    @Override public void stop() {
        host.setNoPhysics(previousNoPhysics);
        host.setNoGravity(previousNoGravity);
        host.setDeltaMovement(Vec3.ZERO);
        host.stopNavigation();
        if (host.hasGhostModule(CallingGhostModule.ID)) {
            var data = CallingGhostState.read(host);
            data.putBoolean("physicsOwned", false);
            data.putBoolean("hasLastPlayerRotation", false);
            data.putBoolean("callInitialized", false);
            CallingGhostState.write(host, data);
        }
    }

    /**
     * 选择或保留目标，然后交给模块推进瞬移、喊名和累计回头判断。
     * Goal 不再依据相邻帧转角自行触发袭击。
     */
    @Override public void tick() {
        var player = CallingGhostTargets.available(host);
        if (player == null || !host.isActive()) return;
        var data = CallingGhostState.read(host);
        if (!data.hasUUID("target") || !data.getUUID("target").equals(player.getUUID())) {
            CallingGhostState.bind(host, player);
            data = CallingGhostState.read(host);
        }
        host.execute(CallingGhostModule.FOLLOW, new GhostTargetParameters(player));
    }
}
