package com.qidate.qisplan2.ghost.module.implementation.calling;

import com.qidate.qisplan2.ghost.module.form.GhostAssets;
import com.qidate.qisplan2.ghost.module.form.GhostShape;
import com.qidate.qisplan2.ghost.module.form.GhostShape.Socket;
import static com.qidate.qisplan2.ghost.module.form.GhostShape.SURFACE;
import static com.qidate.qisplan2.ghost.module.form.GhostShape.ENERGY;
import com.qidate.qisplan2.ghost.module.ability.flow.*;

import java.util.Set;
import com.qidate.qisplan2.ghost.module.form.GhostForm;
import com.qidate.qisplan2.death.ModDamageTypes;
import com.qidate.qisplan2.ghost.module.*;
import com.qidate.qisplan2.ghost.module.ability.*;
import com.qidate.qisplan2.ghost.module.data.GhostModuleInitialData;
import com.qidate.qisplan2.ghost.module.event.*;
import com.qidate.qisplan2.ghost.module.influence.GhostInfluenceType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.LivingEntity;
import java.util.List;
import java.util.UUID;

/** 喊名是持续能力；目标、起始视角、喊名次数和转向进度全部属于模块实例。 */
public final class CallingGhostModule implements GhostModule {
    @Override public int panelColor() { return 0xfa95ba; }

    public static final ResourceLocation ID = id("calling_ghost");
    public static final ResourceLocation FOLLOW = id("calling_ghost/follow_call");
    public static final ResourceLocation CANCEL = id("calling_ghost/cancel_follow");
    public static final ResourceLocation ATTACK = id("calling_ghost/attack");
    public static final double INITIAL_INTENSITY = 30;
    // 骨骼处于静止姿态时的像素坐标，插槽随所属骨骼一起运动。
    private static final GhostForm FORM = GhostForm.DEFAULT
            .withShape(new GhostShape(GhostShape.Body.geo(GhostAssets.asset(ID,"body"),List.of(
                    new Socket(SURFACE,"bone3",0,22.5f,-3.2f,.65f),
                    new Socket(SURFACE,"bb_main",-2,19,-2.2f,.7f), new Socket(SURFACE,"bb_main",2,19,-2.2f,.7f),
                    new Socket(SURFACE,"bb_main",0,14,-2.2f,.85f),
                    new Socket(SURFACE,"bone",5,15,-1.2f,.63f), new Socket(SURFACE,"bone2",-5,19,-1.2f,.63f),
                    new Socket(SURFACE,"left_leg",-1.5f,8,.7f,.72f), new Socket(SURFACE,"right_leg",1.5f,8,.7f,.72f),
                    new Socket(SURFACE,"left_leg",-1.5f,4,.7f,.65f), new Socket(SURFACE,"right_leg",1.5f,4,.7f,.65f),
                    new Socket(GhostShape.GRIP,"bone2",-5,12,-2,.75f),
                    new Socket(GhostShape.GRIP,"bone",5,12,-2,.75f),
                    new Socket(GhostShape.TORSO,"bb_main",0,22,0,1),
                    new Socket(GhostShape.PIERCE,"bb_main",0,15,-2.1f,.68f),
                    new Socket(GhostShape.PANEL,"bb_main",0,16,-3.6f,.6f)
            ),java.util.Map.of("move",GhostShape.Motion.LOOP,"hurt",GhostShape.Motion.ONCE,
                    "attack",GhostShape.Motion.ONCE,"call",GhostShape.Motion.ONCE))
                    .withRegions(GhostShape.Region.cover(GhostShape.FLESH,
                            new Socket(ENERGY,"bone3",0,28,0,11),
                            new Socket(ENERGY,"bone",5,12,0,9), new Socket(ENERGY,"bone2",-5,17,0,9),
                            new Socket(ENERGY,"bb_main",0,18,-2.3f,10), new Socket(ENERGY,"bb_main",0,20,2.3f,11),
                            new Socket(ENERGY,"left_leg",-1.5f,6,2,10), new Socket(ENERGY,"right_leg",1.5f,6,2,10)))));
    @Override public GhostForm form() { return FORM; }
    /** 标识工具不包含宿主信息。 */
    private static ResourceLocation id(String name) { return ResourceLocation.fromNamespaceAndPath("qisplan2", name); }
    /** 返回能力或模块的稳定标识。 */
    public ResourceLocation getId() { return ID; }
    /** 提供新实例的初始强度和复苏。 */
    public GhostModuleInitialData getInitialData() { return new GhostModuleInitialData(INITIAL_INTENSITY, 0); }
    /** 后方偏移只用开始追踪时的水平朝向，目标转头不会使来源绕到另一边。 */
    public static Vec3 behindOffset(float initialYaw) {
        double radians = Math.toRadians(initialYaw);
        return new Vec3(Math.sin(radians) * 2.5, 1, -Math.cos(radians) * 2.5);
    }
    /** 第一次七十度，后续逐次增强到完整半圈；实际转向始终朝来源且不越过。 */
    public static float turnAmount(int call) { return Math.min(180, Math.max(0, call) * 70F); }

    /** 公开喊名要求可移动、可追踪；私有袭击只能针对真实看见来源事件中的当前目标。 */


    /** 自主喊名观察到目标看见来源后，在当前规则批次提交袭击。 */
    public List<GhostRule> getRules() {
        return List.of(GhostRule.autonomous(ResourceLocation.fromNamespaceAndPath(ID.getNamespace(), ID.getPath() + "/activity"),
                context -> {
                    var actor = context.world().actor();
                    if (actor == null) return List.of(); CallingGhostState.initialize(actor);
                    return List.of(new CallingGhostBehavior(actor));
                }), new GhostRule() {
                    /** 返回能力或模块的稳定标识。 */
                    public ResourceLocation getId() { return id("calling_ghost/turn_rule"); }

                    /** 只筛选本规则能处理的语义事件。 */
                    public Set<Class<? extends GhostEvent>> eventTypes() { return Set.of(SourceSeenEvent.class,ModuleTickEvent.class); }

                    /** 判定本事件是否应触发自动规则。 */
                    public boolean canTrigger(GhostRuleContext c, GhostEvent e) { return e instanceof SourceSeenEvent && !c.getModuleContext().getCustomData().getBoolean("manualCalling"); }

                    /** 沉睡后停止跟随和扭头，但仍观察原目标是否真正看见来源。 */
                    public boolean disturbedWhileSleeping(GhostRuleContext c, GhostEvent e) {
                        var m = c.getModuleContext(); var target = m.world().target();
                        return target != null && m.world().validTarget(target) && m.world().sourceVisibleTo(target);
                    }

                    /** 在当前事件会话中提交能力影响。 */
                    public void onTrigger(GhostRuleContext c, GhostEvent e) {
                        var turn = (SourceSeenEvent)e;
                        c.submitAbilityInfluence(ATTACK, turn, turn.observer().getUUID(), GhostInfluenceType.ATTACK, c.getModuleContext().effectiveIntensity());
                    }
                }
        );
    }

    /** 持续主动喊名不依赖自动规则开关；目标失效或遇到空间阻隔时结束。 */
    public boolean ticksAbilities() { return true; }

    /** 维护已启动能力，由注册时声明的 Tick 订阅调度。 */
    public void tickAbilities(GhostModuleContext context) {
        var data = context.getCustomData();
        int cooldown = Math.max(0, data.getInt("attackTargetCooldown") - 1);
        data.putInt("attackTargetCooldown", cooldown);
        if (cooldown == 0) data.remove("recentlyAttacked");
        context.setCustomData(data);
        if (data.getBoolean("manualCalling")) {
            var target = context.world().target();
            if (target == null || !context.world().canTrack(target) || !context.world().canMove()) { finish(context, target); return; }
            context.continueAbility(FOLLOW, null, new GhostTargetParameters(target));
        }
    }

    /** 已经锁定的追踪步骤使用绑定目标，新一轮追踪从准星获取目标，空放可取消。 */
    private static LivingEntity followTarget(GhostAbilityContext c) {
        return c.parameters() instanceof GhostTargetParameters bound ? bound.target()
                : c.getModuleContext().world().aimedTarget(32);
    }

    /** 对外提供喊名和取消追踪；空放喊名同样取消，袭击始终私有。 */
    public List<GhostAbility> getIntrinsicAbilities() { return List.of(new GhostAbility() {
            /** 本能力无持续前摇，显式声明瞬时行为。 */
            @Override public GhostAbilityBehavior<GhostAbilityContext> behavior(){return GhostAbilityBehavior.instant();}

            /** 当前能力的作用范围由此阶段声明。 */
            @Override public List<GhostEffectTarget> targets(GhostAbilityContext context){
                var world=context.getModuleContext().world();
                var target = followTarget(context);
                return target==null?List.of(GhostAbilityFlow.LOCAL):GhostAbilityTargets.one(world.effectTarget(target));
            }

        /** 本能力独立声明硬性媒介，所有调用渠道统一检查。 */
        @Override public List<GhostMedium> media(GhostAbilityContext context) {
            return List.of(GhostMedium.of(FOLLOW, c -> {
                var world = c.getModuleContext().world();
                var target = followTarget(c);
                if (target == null) return !(c.parameters() instanceof GhostTargetParameters);
                return world.present() && world.canTrack(target) && world.canMove();
            }));
        }

        /** 返回能力或模块的稳定标识。 */
        public ResourceLocation getId() { return FOLLOW; }
        /** 每次推进一刻，二十刻合计一次基础刺激。 */
        @Override public GhostAbilityStimulation getStimulation(GhostAbilityContext c) {
            return GhostAbilityStimulation.perTick();
        }
        /** 声明技能使用的图标纹理。 */
        public ResourceLocation iconTexture() { return ResourceLocation.parse("minecraft:textures/item/name_tag.png"); }
        /** 检查本次执行所需的环境与语义条件。 */
        public boolean canExecute(GhostAbilityContext c) { return true; }
        /** 在通过统一执行器后更新本能力的状态与效果。 */
        @Override public boolean result(GhostAbilityContext c, GhostEffectTarget resolvedTarget, double resolvedIntensity) {
                var context=c.getModuleContext();
            if(resolvedTarget==GhostAbilityFlow.LOCAL){finish(context,context.world().target());return true;}
            if (!(c.parameters() instanceof GhostTargetParameters)) {
                if(!(resolvedTarget.identity() instanceof UUID id))return false;
                var data=context.getCustomData();data.putUUID("target",id);data.putBoolean("manualCalling",true);
                data.putBoolean("callInitialized",false);data.remove("lastFollowTick");context.setCustomData(data);
            }
            step(context,resolvedTarget);return true;
            }
    }, new GhostAbility() {
            /** 本能力无持续前摇，显式声明瞬时行为。 */
            @Override public GhostAbilityBehavior<GhostAbilityContext> behavior(){return GhostAbilityBehavior.instant();}

            /** 当前能力的作用范围由此阶段声明。 */
            @Override public List<GhostEffectTarget> targets(GhostAbilityContext context){return List.of(GhostAbilityFlow.LOCAL);}

        /** 取消不需要目标、视线或移动媒介，随时可以结束追踪。 */
        public ResourceLocation getId() { return CANCEL; }
        /** 取消操作不继承追踪的媒介。 */
        public List<GhostMedium> media(GhostAbilityContext context) { return List.of(); }
        /** 取消使用独立图标。 */
        public ResourceLocation iconTexture() { return ResourceLocation.parse("minecraft:textures/item/barrier.png"); }
        /** 没有目标时重复取消也有效。 */
        public boolean canExecute(GhostAbilityContext c) { return true; }
        /** 立即清空目标及尚未执行的视角牵引。 */
        @Override public boolean result(GhostAbilityContext c, GhostEffectTarget resolvedTarget, double resolvedIntensity) { finish(c.getModuleContext(), c.getModuleContext().world().target());
                return true;
            }
    }, new GhostAbility() {
            /** 本能力无持续前摇，显式声明瞬时行为。 */
            @Override public GhostAbilityBehavior<GhostAbilityContext> behavior(){return GhostAbilityBehavior.instant();}

            /** 当前能力的作用范围由此阶段声明。 */
            @Override public List<GhostEffectTarget> targets(GhostAbilityContext context){
                return GhostAbilityTargets.one(context.getModuleContext().world().effectTarget(context.event() instanceof SourceSeenEvent seen ? seen.observer() : null));
            }

        /** 本能力独立声明硬性媒介，所有调用渠道统一检查。 */
        @Override public List<GhostMedium> media(GhostAbilityContext context) {
            return List.of(GhostMedium.of(ATTACK, c -> {
                var world = c.getModuleContext().world();
                var target = world.target();
                return world.present() && target != null && world.canTrack(target)
                        && c.event() instanceof SourceSeenEvent seen && seen.observer() == target
                        && world.sourceVisibleTo(target) && world.validTarget(target);
            }));
        }

        /** 返回能力或模块的稳定标识。 */
        public ResourceLocation getId() { return ATTACK; }
        /** 内部袭击不作为玩家可直接释放的技能。 */
        public boolean isPublicSkill() { return false; }
        /** 声明技能使用的图标纹理。 */
        public ResourceLocation iconTexture() { return ResourceLocation.parse("minecraft:textures/item/name_tag.png"); }
        /** 检查本次执行所需的环境与语义条件。 */
        public boolean canExecute(GhostAbilityContext c) { return c.event() instanceof SourceSeenEvent turn && c.getModuleContext().world().validTarget(turn.observer()); }
        /** 为持续能力的袭击声明真实目标与强度。 */
        public GhostAbilityInfluence activeInfluence(GhostAbilityContext c) {
            return GhostAbilityInfluence.of(c.event() instanceof SourceSeenEvent turn ? turn.observer() : null,
                    GhostInfluenceType.ATTACK, c.getModuleContext().effectiveIntensity());
        }
        /** 在通过统一执行器后更新本能力的状态与效果。 */

        /** 执行效果并返回真实结果。 */
        public boolean result(GhostAbilityContext c, GhostEffectTarget resolvedTarget, double resolvedIntensity) {
                return resolvedTarget.attack(ModDamageTypes.CALLING_GHOST,resolvedIntensity);
            }
    }); }

    /** 推进一次持续喊名；每 tick 最多一次，转向基线始终保持为本轮开始时的朝向。 */
    private static void step(GhostModuleContext context,GhostEffectTarget target) {
        var world=context.world();
        if (!target.trackable()) { finishResolved(context,target);return; }
        var data = context.getCustomData();
        long now = world.gameTime();
        if (data.contains("lastFollowTick") && data.getLong("lastFollowTick") == now) return;
        data.putLong("lastFollowTick", now);
        if (!data.getBoolean("callInitialized")) {
            data.putBoolean("callInitialized", true); data.putFloat("initialYaw", target.yaw());
            data.putInt("callCount", 0); data.putInt("callCooldown", 0);
            data.putFloat("pendingTurn", 0); data.putBoolean("heardCall", false);
        }
        // 先按固定世界方向跟随位置，再判定目标能否真正看见来源。
        var behind = target.position().add(behindOffset(data.getFloat("initialYaw")));
        target.relocateSource(behind);
        if (attackIfSeen(context, target, data)) return;
        int cooldown = Math.max(0, data.getInt("callCooldown") - 1);
        if (cooldown == 0) {
            cooldown = 100;
            if (target.hearsCall()) {
                int count = Math.min(1000, data.getInt("callCount") + 1);
                data.putInt("callCount", count); data.putBoolean("heardCall", true);
                data.putFloat("pendingTurn", data.getFloat("pendingTurn") + turnAmount(count));
                target.hearCall();
            }
        }
        data.putInt("callCooldown", cooldown);
        if (target.hearsCall()) {
            float turn = Math.min(Math.min(12, 4 + data.getInt("callCount") * 2), data.getFloat("pendingTurn"));
            float moved = turn > 0 ? target.turnTowardSource(turn) : 0;
            data.putFloat("pendingTurn", Math.max(0, data.getFloat("pendingTurn") - moved));
        } else data.putFloat("pendingTurn", 0);
        context.setCustomData(data);
        // 强制视角已同步到服务端，立即判断，不等下一 tick 被新的移动包覆盖。
        attackIfSeen(context, target, data);
    }

    /** 只在来源实际进入视野且无遮挡时发布看见事实，随后统一裁决并结束本轮。 */
    private static boolean attackIfSeen(GhostModuleContext context, GhostEffectTarget target, CompoundTag data) {
        if (!target.seesSource()) return false;
        context.setCustomData(data);
        var event=target.sourceSeenEvent();if(event==null)return false;
        context.respondTo(event, ATTACK, Runnable::run);
        finishResolved(context,target);
        return true;
    }

    /** 无论袭击是否成功都结束本轮，短暂避免再次选择同一目标。 */
    private static void finish(GhostModuleContext context, LivingEntity target) {
        finishResolved(context,context.world().effectTarget(target));
    }
    /** 收尾只记录目标身份，未选中任何目标时也允许清空持续能力。 */
    private static void finishResolved(GhostModuleContext context,GhostEffectTarget target) {
        var data = context.getCustomData();
        data.remove("target"); data.putBoolean("manualCalling", false); data.putBoolean("callInitialized", false);
        data.putFloat("pendingTurn", 0); data.putBoolean("heardCall", false);
        data.remove("lastFollowTick"); data.remove("initialYaw"); data.putInt("callCount", 0); data.putInt("callCooldown", 0);
        if (target != null) { data.putUUID("recentlyAttacked", (UUID)target.identity()); data.putInt("attackTargetCooldown", 100); }
        context.setCustomData(data);
    }
}
