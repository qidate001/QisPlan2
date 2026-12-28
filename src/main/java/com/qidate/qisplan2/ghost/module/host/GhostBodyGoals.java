package com.qidate.qisplan2.ghost.module.host;

import com.qidate.qisplan2.block.entity.AbstractModularGhostBlockEntity;
import com.qidate.qisplan2.core.ModAttachments;
import com.qidate.qisplan2.core.ModEntities;
import com.qidate.qisplan2.entity.ai.ModuleScheduledGoal;
import com.qidate.qisplan2.ghost.module.*;
import com.qidate.qisplan2.ghost.module.composition.GhostCompositionView;
import com.qidate.qisplan2.ghost.module.host.entity.GhostModuleGoals;
import com.qidate.qisplan2.ghost.module.host.player.PlayerGhostModuleHost;
import com.qidate.qisplan2.network.GhostSteering;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.profiling.InactiveProfiler;
import net.minecraft.world.entity.ai.goal.GoalSelector;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/** 没有原版 GoalSelector 的身体使用临时附件。物品只接收规则事件，不取得持有者的行动权。 */
public final class GhostBodyGoals {
    private final GoalSelector selector = new GoalSelector(() -> InactiveProfiler.INSTANCE);
    private final List<ModuleScheduledGoal> tasks = new ArrayList<>();
    private record Source(ResourceLocation root, List<String> children) {}
    private List<Source> structure = List.of();
    private ResourceLocation release;
    private GhostActorAdapter walker, observer, follower;
    private Vec3 destination, focus;
    private float speed;
    private ResourceLocation controller, holdOwner;
    private String motion;
    private float weight, hold;
    private Vec3 holdFocus;

    /** 仅在 F4 请求时读取运行中的任务和最后一次下发的输入，不给空闲玩家创建附件。 */
    public record Snapshot(ResourceLocation controller, float weight, String motion, List<GhostRuleExecution.Activity> tasks) {
        private static final Snapshot IDLE = new Snapshot(null,0,null,List.of());
    }
    public static Snapshot snapshot(ServerPlayer player) {
        if (!player.hasData(ModAttachments.GHOST_BODY_GOALS) || !player.isAlive() || player.isSpectator()) return Snapshot.IDLE;
        var goals = player.getData(ModAttachments.GHOST_BODY_GOALS);
        if (player.level().getGameTime() - goals.lastTick > 1) return Snapshot.IDLE;
        var running = goals.tasks.stream().map(ModuleScheduledGoal::activity).filter(java.util.Objects::nonNull).toList();
        return new Snapshot(goals.controller,goals.weight,goals.motion,running);
    }

    void hold(ResourceLocation owner, float grip, Vec3 point) {
        if (grip < hold) return;
        if (!owner.equals(holdOwner)) holdFocus = null;
        holdOwner = owner;
        hold = grip;
        if (point != null) holdFocus = point;
    }

    private long lastTick = Long.MIN_VALUE;
    private long nextRelease;
    private final GhostWalkingPath path = new GhostWalkingPath();

    static GhostBodyGoals forHost(GhostModuleHost host) {
        if (host instanceof PlayerGhostModuleHost carrier && carrier.player() instanceof ServerPlayer player)
            return player.getData(ModAttachments.GHOST_BODY_GOALS);
        if (host instanceof AbstractModularGhostBlockEntity block && block.getLevel() instanceof ServerLevel)
            return block.getData(ModAttachments.GHOST_BODY_GOALS);
        return null;
    }

    public static void tick(GhostModuleHost host) {
        // 普通方块不需要调度器，已创建的附件仍要推进，以便释放上次的任务。
        if (host instanceof AbstractModularGhostBlockEntity block && !block.hasData(ModAttachments.GHOST_BODY_GOALS)
                || host instanceof PlayerGhostModuleHost carrier && !carrier.player().hasData(ModAttachments.GHOST_BODY_GOALS)) {
            boolean needed = false;
            for (var entry : host.getModules()) {
                if (!entry.sleeping() && !entry.deadlocked() && (GhostEventSubscriptions.hasTasks(entry.id())
                        || entry.hasCustomKey(com.qidate.qisplan2.ghost.module.composition.GhostModuleComponents.KEY))) {
                    needed = true;
                    break;
                }
            }
            if (!needed) return;
        }
        var goals = forHost(host);
        if (goals == null) return;
        var level = ModuleGhostDomains.level(host);
        if (level == null || goals.lastTick == level.getGameTime()) return;
        goals.lastTick = level.getGameTime();
        goals.advance(host,level);
    }

    private void advance(GhostModuleHost host, ServerLevel level) {
        var player = GhostEnvironmentAdapters.bearer(host) instanceof ServerPlayer p ? p : null;
        var sources = new ArrayList<Source>();
        if (player == null || player.isAlive() && !player.isSpectator()) {
            for (var entry : host.getModules()) {
                var type = GhostModuleRegistry.get(entry.id());
                if (type == null || entry.sleeping() || entry.deadlocked() || !host.carriesModule(entry.id())) continue;
                var children = GhostModuleGoals.structure(type,host);
                if (!children.isEmpty() || GhostEventSubscriptions.hasTasks(entry.id()))
                    sources.add(new Source(entry.id(),children));
            }
        }
        // 只在组成或沉睡状态变化时重建。复苏增长、写规则状态不能反复重置寻路。
        if (!sources.equals(structure)) {
            tasks.forEach(selector::removeGoal);
            tasks.clear();
            walker = observer = follower = null;
            path.reset();
            structure = sources;
            for (var source : sources) {
                var module = GhostModuleRegistry.get(source.root());
                for (var b : GhostModuleGoals.bindings(module, host)) {
                    var goal = new ModuleScheduledGoal(b.host(), b.module(), b.order(), b.task(),
                            () -> tasks, () -> release == null && host.moduleEnvironment(source.root()).exposed(),
                            level::getGameTime);
                    tasks.add(goal);
                    selector.addGoal(1,goal);
                }
            }
        }
        observer = null;
        if (!tasks.isEmpty()) selector.tick();
        if (player != null) steer(player);
        if (release != null && host instanceof AbstractModularGhostBlockEntity block) {
            var id = release;
            release = null;
            // 被封死或被生成事件取消时最多每秒重试一次，不能逐刻创建临时实体。
            if (lastTick >= nextRelease) {
                nextRelease = lastTick + 20;
                release(block,level,id);
            }
        }
    }

    boolean releasing() { return release != null; }
    void breakOut(GhostModuleHost host, ResourceLocation module) {
        // 子模块没有独立存档，发出移动请求的是组成时，迁移它所属的完整实例。
        if (release == null) release = host instanceof GhostCompositionView view ? view.rootId() : module;
    }

    /** 只在移动意图落地后释放。生成被取消或附近无空间时，原模块仍留在方块内。 */
    private void release(AbstractModularGhostBlockEntity block, ServerLevel level, ResourceLocation id) {
        var entry = block.moduleEntry(id);
        if (block.isRemoved() || entry == null || !GhostModuleCombatState.available(entry)
                || !block.suppression(id).canAct() || !block.suppression(id).canRunRules()) return;
        var ghost = ModEntities.MODULAR_GHOST.get().create(level);
        if (ghost == null) return;
        for (var pos : net.minecraft.core.BlockPos.spiralAround(block.getBlockPos(), 2,
                net.minecraft.core.Direction.EAST, net.minecraft.core.Direction.SOUTH)) {
            if (!level.hasChunkAt(pos)) continue;
            for (int dy = 0; dy <= 1; dy++) {
                ghost.moveTo(pos.getX()+.5, pos.getY()+dy, pos.getZ()+.5, 0, 0);
                if (!level.noCollision(ghost,ghost.getBoundingBox())) continue;
                if (!ghost.importGhostModule(entry) || !level.addFreshEntity(ghost)) {
                    ghost.discard();
                    return;
                }
                if (!block.removeModule(id)) ghost.discard();
                else ModuleGhostDomains.closeRuntime(block,id);
                return;
            }
        }
    }

    void follow(GhostActorAdapter actor) { follower = actor; }
    void endFollowing(GhostActorAdapter actor) { if (follower == actor) follower = null; }
    void walk(GhostActorAdapter actor, Vec3 point, double speed) {
        walker = actor;
        destination = point;
        this.speed = (float)Math.clamp(speed,0,1);
    }
    boolean walking(GhostActorAdapter actor) { return walker == actor; }
    void stopWalking(GhostActorAdapter actor) {
        if (walker == actor) { walker = null; path.reset(); }
    }
    void look(GhostActorAdapter actor, Vec3 point) { observer = actor; focus = point; }

    /** 没有动作时立即释放输入，不能因一个 MOVE 声明就持续锁住玩家。 */
    private void steer(ServerPlayer player) {
        if (hold > 0 && player.isAlive() && !player.isSpectator()) {
            drive(player,holdOwner,hold,"hold",null,holdFocus,0);
            hold = 0;
            holdFocus = null;
            return;
        }
        hold = 0;
        holdFocus = null;
        Vec3 step = null;
        if (walker != null) {
            step = path.next(player,destination);
            // 保留上次寻路冷却，目标不可达时不重复构造探针。
            if (step == null) walker = null;
        }
        var actor = walker != null ? walker : observer != null ? observer : follower;
        float grip = actor == null ? 0 : actor.grip();
        if (grip > 0) {
            var aim = observer == null ? null : focus;
            String action = walker != null ? "walk" : observer != null ? "look" : "follow";
            drive(player,actor.moduleId(),grip,action,step,aim,speed);
        } else if (controller != null) {
            drive(player,null,0,null,null,null,0);
        }
    }

    /** 控制权取实际下发的混合权重，避免把达到夺舍门槛的空闲模块当成当前操作者。 */
    private void drive(ServerPlayer player, ResourceLocation owner, float grip, String action, Vec3 step, Vec3 aim, float speed) {
        GhostSteering.send(player,grip,step,aim,speed);
        controller = owner;
        motion = action;
        weight = grip;
    }
}
