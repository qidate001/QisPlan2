package com.qidate.qisplan2.ghost.module.implementation.door.knock;

import com.qidate.qisplan2.ghost.module.environment.GhostActor;
import com.qidate.qisplan2.ghost.module.environment.GhostWanderTask;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import com.qidate.qisplan2.ghost.module.GhostRuleTask;
import java.util.EnumSet;
import java.util.List;
import com.qidate.qisplan2.ghost.module.ability.DoorKnockParameters;

/**
 * 敲门鬼模块的实体行为。每个宿主创建独立的目标门与冷却状态，
 * 不把可变寻路状态保存在全局共享的模块定义中。
 */
public final class KnockingGhostBehavior {
    private static final int DOOR_SEARCH_RADIUS = 32;
    private static final int DOOR_SEARCH_VERTICAL = 6;
    private static final int KNOCK_COOLDOWN = 10;

    /**
     * 为敲门鬼创建独立的找门行为与游荡行为，避免跨实体共享临时目标。
     */
    public static List<GhostRuleTask> create(GhostActor ghost) {
        return List.of(new KnockDoorTask(ghost, 1.0D), new GhostWanderTask(ghost, 0.7D) {
            /**
             * 判断当前行为是否可以开始执行。
             * 检查行为需要的模块状态、环境或目标条件，交由 Goal 调度器决定是否取得控制。
             */
            @Override public boolean canUse() {
                return ghost.isActive() && super.canUse();
            }

            /**
             * 重新检查行为是否仍可继续。
             * 条件不满足时由调度器停止行为，释放占用的控制资源。
             */
            @Override public boolean canContinueToUse() {
                return ghost.isActive() && super.canContinueToUse();
            }
        });
    }

    /**
     * 在搜索范围内寻找最近的可用门，并跳过最近敲过的位置。
     * 无筛选参数时优先鬼门；带筛选参数时只搜索对应类别。
     */
    private static BlockPos findNearestDoor(GhostActor ghost) {
        // 同一轮只扫描一次，禁止为了找门加载新区块。尚不能接管身体时只观察身旁两格。
        boolean approach = ghost.canSteer();
        int radius = approach ? DOOR_SEARCH_RADIUS : 2;
        int height = approach ? DOOR_SEARCH_VERTICAL : 2;
        var center = ghost.blockPosition();
        BlockPos best = null;
        boolean special = false;
        double nearest = Double.MAX_VALUE;
        for (int x = -radius; x <= radius; x++) for (int z = -radius; z <= radius; z++) {
            if (!ghost.level().hasChunkAt(center.offset(x, 0, z))) continue;
            for (int y = -height; y <= height; y++) {
                var pos = center.offset(x, y, z);
                if (ghost.isAnchor(pos) || !KnockingGhostDoorSystem.isDoor(ghost.level(), pos)) continue;
                double distance = ghost.distanceToSqr(net.minecraft.world.phys.Vec3.atBottomCenterOf(pos));
                if ((!approach && distance > 4) || KnockingGhostDoorSystem.wasRecentlyKnocked(ghost.getUUID(), pos)) continue;
                boolean candidate = KnockingGhostDoorSystem.isGhostDoor(ghost.level(), pos);
                if (candidate == special ? distance >= nearest : !candidate) continue;
                best = pos;
                special = candidate;
                nearest = distance;
            }
        }
        return best;
    }

    private static class KnockDoorTask
            extends GhostRuleTask {

        private final GhostActor ghost;

        private final double speedModifier;

        /** 本轮行为阶段只属于当前任务实例，不会在两只厉鬼之间共享。 */
        private enum Phase { SEARCHING, APPROACHING, COOLDOWN }
        private Phase phase = Phase.SEARCHING;
        private BlockPos targetDoor;

        private int cooldown = 0;
        private int nextSearch;

        /**
         * 为指定实体建立独立的找门行为，并保存寻路速度倍率。
         * 声明移动与视线控制，目标门和短暂行为冷却保存在本 Goal 实例中。
         */
        public KnockDoorTask(
                GhostActor ghost,
                double speedModifier
        ) {

            this.ghost = ghost;
            this.speedModifier = speedModifier;

            setFlags(
                    EnumSet.of(
                            Flag.MOVE,
                            Flag.LOOK
                    )
            );
        }

        /*
         * ========================================================
         * 开始执行
         * ========================================================
         */

        @Override
        public boolean canUse() {

            /*
             * 死机时不寻找门。
             */
            if (!ghost.isActive()) {
                return false;
            }

            /*
             * 敲门冷却。
             */
            if (cooldown > 0) {
                phase = Phase.COOLDOWN;
                cooldown--;

                return false;
            }

            /*
             * 寻找目标门。
             */
            if (ghost.age() < nextSearch) return false;
            nextSearch = ghost.age() + (ghost.canSteer() ? 20 : 4);
            phase = Phase.SEARCHING;
            targetDoor = findNearestDoor(ghost);

            if (targetDoor != null) phase = Phase.APPROACHING;
            return phase == Phase.APPROACHING && targetDoor != null
                    && (ghost.canSteer() || distance() <= 4);
        }

        /*
         * ========================================================
         * 是否继续
         * ========================================================
         */

        @Override
        public boolean canContinueToUse() {

            if (!ghost.isActive()) {
                return false;
            }

            return phase == Phase.APPROACHING && targetDoor != null
                    && (ghost.canSteer() || distance() <= 4);
        }

        /*
         * ========================================================
         * 开始
         * ========================================================
         */

        @Override
        public void start() {

            if (targetDoor == null) {
                return;
            }

            if (ghost.canSteer() && distance() > 4) moveToDoor();
        }

        private double distance() {
            return ghost.distanceToSqr(net.minecraft.world.phys.Vec3.atBottomCenterOf(targetDoor));
        }

        /*
         * ========================================================
         * 停止
         * ========================================================
         */

        @Override
        public void stop() {

            ghost.stopNavigation();

            targetDoor = null;
        }

        /*
         * ========================================================
         * Tick
         * ========================================================
         */

        @Override
        public void tick() {

            if (targetDoor == null) {
                return;
            }

            /*
             * ====================================================
             * 必须在服务器。
             * ====================================================
             */

            if (!(ghost.level()
                    instanceof ServerLevel serverLevel)) {

                return;
            }

            /*
             * ====================================================
             * 门已经不存在。
             * ====================================================
             */

            if (!KnockingGhostDoorSystem.isDoor(
                    serverLevel,
                    targetDoor
            )) {

                targetDoor = null;

                return;
            }

            /*
             * ====================================================
             * 面向门。
             * ====================================================
             */

            ghost.lookAt(
                    targetDoor.getX() + 0.5D,
                    targetDoor.getY() + 0.5D,
                    targetDoor.getZ() + 0.5D,
                    30.0F,
                    30.0F
            );

            /*
             * ====================================================
             * 计算距离。
             * ====================================================
             */

            // 已在门前就直接敲，避免未取得身体控制权时把玩家瞬移到门边。
            if (distance() <= 4 || ghost.canBlink() && distance() <= 25) {
                // 保留独立厉鬼原有的五格接近方式。其他身体按寻路结果走到门边。
                if (ghost.canBlink()) {
                    var approach = findBestApproachPosition();
                    var pos = approach == null ? targetDoor : approach;
                    ghost.teleportTo(pos.getX()+.5,pos.getY(),pos.getZ()+.5);
                }
                ghost.stopNavigation();

                /*
                 * =================================================
                 * 真正敲门。
                 *
                 * 所有规则：
                 *
                 * · 敲门声
                 * · 听声范围
                 * · 0.5 秒灵异攻击延迟
                 * · 鬼门
                 * · 50 格传播
                 * · 50 层递归
                 *
                 * 全部交给公共系统。
                 * =================================================
                 */

                ghost.execute(KnockingGhostModule.KNOCK, new DoorKnockParameters(targetDoor));

                /*
                 * 当前目标结束。
                 */
                targetDoor = null;

                /*
                 * 下一次寻找前短暂冷却。
                 */
                cooldown = KNOCK_COOLDOWN;
                phase = Phase.COOLDOWN;

                return;
            }

            /*
             * ====================================================
             * 还比较远：
             *
             * 正常寻路。
             * ====================================================
             */

            if (ghost.canSteer()) moveToDoor();
        }

        /*
         * ========================================================
         * 前往门
         * ========================================================
         */

        private void moveToDoor() {

            if (targetDoor == null) {
                return;
            }

            BlockPos bestApproach = findBestApproachPosition();

            /*
             * ====================================================
             * 有合适门前位置：
             * 往门旁边走。
             * ====================================================
             */

            if (bestApproach != null) {

                ghost.walkTo(
                        bestApproach.getX() + 0.5D,
                        bestApproach.getY(),
                        bestApproach.getZ() + 0.5D,
                        speedModifier
                );

                return;
            }

            /*
             * ====================================================
             * 找不到门前位置：
             *
             * 直接朝门走。
             * ====================================================
             */

            ghost.walkTo(
                    targetDoor.getX() + 0.5D,
                    targetDoor.getY(),
                    targetDoor.getZ() + 0.5D,
                    speedModifier
            );
        }

        /*
         * ========================================================
         * 寻找最佳门前位置
         * ========================================================
         */

        private BlockPos findBestApproachPosition() {

            if (targetDoor == null) {
                return null;
            }

            BlockPos best = null;
            double bestDistance = Double.MAX_VALUE;

            /*
             * ====================================================
             * 四个水平面。
             * ====================================================
             */

            for (Direction direction : Direction.Plane.HORIZONTAL) {
                BlockPos pos = targetDoor.relative(direction);

                /*
                 * =================================================
                 * 人可以站进去。
                 * =================================================
                 */

                if (!ghost.level()
                        .getBlockState(pos)
                        .getCollisionShape(
                                ghost.level(),
                                pos
                        )
                        .isEmpty()) {

                    continue;
                }

                /*
                 * =================================================
                 * 脚下必须有支撑。
                 * =================================================
                 */

                BlockPos below =
                        pos.below();

                if (ghost.level()
                        .getBlockState(below)
                        .getCollisionShape(
                                ghost.level(),
                                below
                        )
                        .isEmpty()) {

                    continue;
                }

                /*
                 * =================================================
                 * 选择离自己最近的位置。
                 * =================================================
                 */

                double distance =
                        ghost.distanceToSqr(
                                pos.getX() + 0.5D,
                                pos.getY(),
                                pos.getZ() + 0.5D
                        );

                if (distance < bestDistance) {
                    bestDistance = distance;
                    best = pos;
                }
            }

            return best;
        }
    }

}
