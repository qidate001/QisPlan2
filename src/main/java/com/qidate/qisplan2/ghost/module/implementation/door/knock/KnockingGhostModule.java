package com.qidate.qisplan2.ghost.module.implementation.door.knock;

import com.qidate.qisplan2.ghost.module.form.GhostAssets;
import com.qidate.qisplan2.ghost.module.form.GhostShape;
import com.qidate.qisplan2.ghost.module.form.GhostShape.Socket;
import static com.qidate.qisplan2.ghost.module.form.GhostShape.SURFACE;
import static com.qidate.qisplan2.ghost.module.form.GhostShape.ENERGY;
import com.qidate.qisplan2.ghost.module.ability.flow.*;

import com.qidate.qisplan2.ghost.module.form.GhostForm;
import com.qidate.qisplan2.ghost.module.form.GhostExistence;
import java.util.Set;
import com.qidate.qisplan2.ghost.module.ability.GhostAbilityInfluence;
import com.qidate.qisplan2.ghost.module.ability.GhostAbilityStimulation;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import com.qidate.qisplan2.ghost.module.ability.GhostAbility;

import com.qidate.qisplan2.death.ModDamageTypes;
import com.qidate.qisplan2.ghost.bearing.SpiritualPart;
import com.qidate.qisplan2.ghost.corrosion.GhostCorrosion;
import com.qidate.qisplan2.ghost.module.*;
import com.qidate.qisplan2.ghost.module.ability.*;
import com.qidate.qisplan2.ghost.module.data.GhostModuleInitialData;
import com.qidate.qisplan2.ghost.module.event.DoorKnockHeardEvent;
import com.qidate.qisplan2.ghost.module.event.GhostEvent;
import com.qidate.qisplan2.ghost.module.influence.GhostInfluenceType;
import com.qidate.qisplan2.ghost.possession.classification.GhostClassification;
import com.qidate.qisplan2.ghost.possession.classification.GhostTag;
import java.util.List;
import net.minecraft.resources.ResourceLocation;
import static com.qidate.qisplan2.QisPlan2.MODID;

/**
 * 完整的敲门鬼模块：行为负责找门与靠近，媒介限定有效门和敲门声事件，
 * 听声规则提交延迟袭击裁决，能力负责敲门、鬼门传播和获准后的灵异袭击。
 */
public final class KnockingGhostModule implements GhostModule {
    @Override public int panelColor() { return 0xce695a; }

    public static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath(MODID, "knocking_ghost");
    public static final ResourceLocation KNOCK = ResourceLocation.fromNamespaceAndPath(MODID, "knocking_ghost/knock");
    public static final ResourceLocation ATTACK = ResourceLocation.fromNamespaceAndPath(MODID, "knocking_ghost/attack");
    private static final ResourceLocation RULE = ResourceLocation.fromNamespaceAndPath(MODID, "knocking_ghost/hearing");
    public static final double INITIAL_INTENSITY = 5.0D;

    /**
     * 获取当前定义的唯一标识。
     * 注册、能力查找和规则分发使用此标识，不代表某个运行时实例。
     */
    @Override public ResourceLocation getId() { return ID; }

    /**
     * 提供新建模块实例的初始强度和复苏值。
     * 仅用于初始化；已存在实例以保存的模块数据为准。
     */
    @Override public GhostModuleInitialData getInitialData() { return new GhostModuleInitialData(INITIAL_INTENSITY, 0); }

    private static final GhostCorrosion CORROSION =
            GhostCorrosion.builder()
                    .add(SpiritualPart.GLOBAL, 20)
                    .add(SpiritualPart.HAND, 20)
                    .build();

    // 骨骼处于静止姿态时的像素坐标，插槽随所属骨骼一起运动。
    private static final GhostForm FORM = GhostForm.DEFAULT.withExistence(GhostExistence.SOURCE.withCorrosion(CORROSION))
            .withShape(new GhostShape(GhostShape.Body.geo(GhostAssets.asset(ID,"body"),List.of(
                    new Socket(SURFACE,"Head",0,30,-3.4f,.65f),
                    new Socket(SURFACE,"Body",-1.7f,21,-2.1f,.72f), new Socket(SURFACE,"Body",1.7f,21,-2.1f,.72f),
                    new Socket(SURFACE,"RightHand",4.7f,17,-2.1f,.72f), new Socket(SURFACE,"LeftHand",-4.7f,17,-2.1f,.72f),
                    new Socket(SURFACE,"Body",0,16,-2.25f,.85f),
                    new Socket(SURFACE,"RightLeg",1.8f,9,-2,.72f), new Socket(SURFACE,"LeftLeg",-1.8f,9,-2,.72f),
                    new Socket(SURFACE,"RightArm",4.7f,22,-2.1f,.68f), new Socket(SURFACE,"LeftArm",-4.7f,22,-2.1f,.68f),
                    new Socket(GhostShape.GRIP,"LeftWrist",-6,12,-2,.78f),
                    new Socket(GhostShape.GRIP,"RightWrist",5,12,-2,.75f),
                    new Socket(GhostShape.TORSO,"Body",0,25,0,1),
                    new Socket(GhostShape.PIERCE,"Body",0,18,-2.1f,.68f),
                    new Socket(GhostShape.PANEL,"Body",0,19,-3.6f,.6f)
            ),java.util.Map.of("move",GhostShape.Motion.LOOP,"hurt",GhostShape.Motion.ONCE,
                    "attack",GhostShape.Motion.ONCE,"knock",GhostShape.Motion.ONCE,
                    "knock_prepare",GhostShape.Motion.HOLD,"knock_interrupted",GhostShape.Motion.LOOP,
                    "action_end",GhostShape.Motion.ONCE))
                    // 皮肤连续，前后两面及各运动骨骼都提供采样点。手中的物件属于另一个区域。
                    .withRegions(GhostShape.Region.cover(GhostShape.FLESH,
                            new Socket(ENERGY,"Head",0,33,0,12),
                            new Socket(ENERGY,"Head",3.6f,30,-1,8), new Socket(ENERGY,"Head",-3.6f,30,1,9),
                            new Socket(ENERGY,"Body",0,23,2,13), new Socket(ENERGY,"Body",0,18,-2.4f,12),
                            new Socket(ENERGY,"Body",2,15,2,10), new Socket(ENERGY,"Body",-2,15,2,10),
                            new Socket(ENERGY,"RightArm",5,24,0,11), new Socket(ENERGY,"LeftArm",-5,24,0,11),
                            new Socket(ENERGY,"RightHand",5,18,-2,9), new Socket(ENERGY,"LeftHand",-5,18,-2,9),
                            new Socket(ENERGY,"RightWrist",5.5f,13,0,9), new Socket(ENERGY,"LeftWrist",-5.5f,13,0,9),
                            new Socket(ENERGY,"RightLeg",2,10,-2,9), new Socket(ENERGY,"LeftLeg",-2,10,-2,9),
                            new Socket(ENERGY,"RightLeg",2,8,2,9), new Socket(ENERGY,"LeftLeg",-2,8,2,9),
                            new Socket(ENERGY,"RightShin",2,4,0,10), new Socket(ENERGY,"LeftShin",-2,4,0,10)))));
    @Override public GhostForm form() { return FORM; }


    /**
     * 声明本厉鬼响应的语义事件及对应规则。
     * 规则负责决定何时发起能力或提交影响，不绕过执行器直接完成袭击。
     */
    @Override
    public List<GhostRule> getRules() {
        return List.of(GhostRule.autonomous(ResourceLocation.fromNamespaceAndPath(ID.getNamespace(), ID.getPath() + "/activity"),
                context -> {
                    var actor = context.world().actor();
                    return actor == null ? List.of() : KnockingGhostBehavior.create(actor);
                }), new GhostRule() {
                    /**
                     * 获取当前定义的唯一标识。
                     * 注册、能力查找和规则分发使用此标识，不代表某个运行时实例。
                     */
                    @Override public ResourceLocation getId() { return RULE; }

                    /**
                     * 判断当前语义事件是否属于本规则处理的范围。
                     * 这里只筛选事件种类或语义，不执行能力和世界操作。
                     */
                    @Override public Set<Class<? extends GhostEvent>> eventTypes() { return Set.of(DoorKnockHeardEvent.class); }


                    /**
                     * 检查当前事实和模块上下文是否满足规则触发条件。
                     * 返回 false 时跳过本规则，不提交能力或灵异影响。
                     */
                    @Override public boolean canTrigger(GhostRuleContext c, GhostEvent e) {
                        return e instanceof DoorKnockHeardEvent && c.getModuleContext().world().present();
                    }

                    /**
                     * 响应听见敲门的事实，准备可重新校验的延迟袭击。
                     * 先提交灵异裁决，只有获准后才把袭击加入延迟队列。
                     */
                    @Override public void onTrigger(GhostRuleContext c, GhostEvent event) {
                        DoorKnockHeardEvent e = (DoorKnockHeardEvent) event;
                        // 听见声音时立即处理规则并提交裁决。获准效果安排延迟能力调用，
                        // 延迟结束不再制造事件；执行器会重新检查模块、媒介与能力。
                        Runnable attack = c.prepareAbility(ATTACK, e);
                        if (attack != null) c.submitInfluence(e.target().getUUID(), GhostInfluenceType.ATTACK,
                                c.getModuleContext().effectiveIntensity(),
                                () -> c.getModuleContext().world().scheduleKnockAttack(attack));
                    }
                }
        );
    }

    /**
     * 返回本厉鬼自身的能力定义。
     * 世界效果由这些能力执行，输入桥和行为适配器只负责发起调用。
     */
    @Override public List<GhostAbility> getIntrinsicAbilities() {
        return List.of(new GhostAbility() {
            /** 本能力独立声明硬性媒介，所有调用渠道统一检查。 */
            @Override public List<GhostMedium> media(GhostAbilityContext context) {
                return List.of(GhostMedium.of(KNOCK, c -> {
                    var world = c.getModuleContext().world();
                    var pos = door(c);
                    return world.present() && c.isModuleAvailable() && pos != null && world.isDoor(pos);
                }));
            }

            /** 举手时就确定门，避免转头动作让下一刻的准星落到地面或另一扇门上。 */
            @Override public GhostAbilityParameters executionParameters(GhostAbilityContext c) {
                if (c.parameters() instanceof DoorKnockParameters input) return input;
                var pos = door(c);
                return pos == null ? null : new DoorKnockParameters(pos);
            }

            /** 当前能力的作用范围由此阶段声明。 */
            @Override public List<GhostEffectTarget> targets(GhostAbilityContext context){
                return GhostAbilityTargets.one(context.getModuleContext().world().surfaceTarget(door(context)));
            }

            /** 技能图标由所属模块直接声明。 */
            @Override public ResourceLocation iconTexture() { return ResourceLocation.parse("qisplan2:textures/modules/ghost_door/icon.png"); }

            /**
             * 获取当前定义的唯一标识。
             * 注册、能力查找和规则分发使用此标识，不代表某个运行时实例。
             */
            @Override public ResourceLocation getId() { return KNOCK; }

            @Override public GhostAbilityStimulation getStimulation(GhostAbilityContext c) {
                // 先让门发声，再结算这次敲击。否则满复苏会在前摇中释放模块，吞掉最后一声。
                return GhostAbilityStimulation.repeated(c, 200, 10, 30,
                        c.getModuleContext().world().hearingTargets(door(c)) * 2,
                        GhostAbilityStimulation.Timing.ON_EFFECT_SUCCESS);
            }

            /**
             * 检查本次能力调用的事件、参数或环境是否可用于执行。
             * 模块可用性与媒介由统一执行器共同校验。
             */
            @Override public boolean canExecute(GhostAbilityContext c) { return door(c) != null; }

            /** 敲门前摇占用身体；受干扰时保留举手阶段，不提交声音或后续袭击。 */
            @Override public GhostAbilityBehavior<GhostAbilityContext> behavior(){
                return new GhostAbilityBehavior<>() {
                    public boolean occupiesBody(){return true;}
                    /** 身体占用期间持续保持静止，干扰不会因药效到期而失效。 */
                    public void maintain(GhostAbilityContext c,GhostAbilityFlow.Progress progress){c.getModuleContext().world().immobilizeSource();}
                    public Step advance(GhostAbilityContext c,GhostAbilityFlow.Progress progress){
                        var world=c.getModuleContext().world();
                        world.immobilizeSource();
                        if(progress.ticks()==0){world.facePosition(Vec3.atCenterOf(door(c)));world.presentAction("knock_prepare");}
                        return progress.ticks()>=10?Step.READY:Step.RUNNING;
                    }
                    public void interrupted(GhostAbilityContext c,GhostAbilityFlow.Progress progress){
                        c.getModuleContext().world().immobilizeSource();
                        c.getModuleContext().world().presentAction("knock_interrupted");
                    }
                    public void finish(GhostAbilityContext c, boolean completed) {
                        c.ifModulePresent(module -> module.world().presentAction(completed ? "knock" : "action_end"));
                    }
                };
            }


            /**
             * 执行当前能力的效果。
             * 调用方应使用统一执行器，以确保模块状态和媒介已经检查。
             */
            @Override public boolean result(GhostAbilityContext c, GhostEffectTarget resolvedTarget, double resolvedIntensity) {
                var world = c.getModuleContext().world();
                // 每次只敲击一次。门只传递声音，既不破门，也不自行决定调用权限。
                return resolvedTarget.knock(resolvedIntensity, c::isModuleAvailable,
                        heard -> c.getModuleContext().respondTo(heard, ATTACK, world::scheduleKnockAttack));
            }
        }, new GhostAbility() {
            /** 本能力无持续前摇，显式声明瞬时行为。 */
            @Override public GhostAbilityBehavior<GhostAbilityContext> behavior(){return GhostAbilityBehavior.instant();}

            /** 当前能力的作用范围由此阶段声明。 */
            @Override public List<GhostEffectTarget> targets(GhostAbilityContext context){
                return GhostAbilityTargets.one(context.getModuleContext().world().effectTarget(context.event()
                        instanceof DoorKnockHeardEvent heard ? heard.target() : null));
            }

            /** 本能力独立声明硬性媒介，所有调用渠道统一检查。 */
            @Override public List<GhostMedium> media(GhostAbilityContext context) { return List.of(GhostMedium.of(ATTACK,c -> {var world=c.getModuleContext().world();return world.present() && c.isModuleAvailable() && c.event() instanceof DoorKnockHeardEvent heard && heard.target().isAlive() && world.sameWorld(heard.target().level());})); }

            /** 技能图标由所属模块直接声明。 */
            @Override public ResourceLocation iconTexture() { return ResourceLocation.parse("qisplan2:textures/modules/ghost_door/icon.png"); }

            /**
             * 获取当前定义的唯一标识。
             * 注册、能力查找和规则分发使用此标识，不代表某个运行时实例。
             */
            @Override public ResourceLocation getId() { return ATTACK; }

            /** 仅由已满足语义的内部流程发动，不允许独立点选袭击。 */
            @Override public boolean isPublicSkill() { return false; }

            /** 主动渠道与规则使用相同的袭击/保护语义，获准前不执行世界效果。 */
            @Override public GhostAbilityInfluence activeInfluence(GhostAbilityContext context) {
                return GhostAbilityInfluence.of(context.event() instanceof DoorKnockHeardEvent heard
                        ? heard.target() : null, GhostInfluenceType.ATTACK, context.getModuleContext().effectiveIntensity());
            }

            /**
             * 检查本次能力调用的事件、参数或环境是否可用于执行。
             * 模块可用性与媒介由统一执行器共同校验。
             */
            @Override public boolean canExecute(GhostAbilityContext c) { return c.event() instanceof DoorKnockHeardEvent heard && c.getModuleContext().world().validTarget(heard.target()); }

            /**
             * 执行能力并返回实际效果是否成功。
             * 返回值供主动交互及成功后结算使用，不能等同于仅接受了调用。
             */
            @Override public boolean result(GhostAbilityContext c, GhostEffectTarget resolvedTarget, double resolvedIntensity) {
                return resolvedTarget.attack(ModDamageTypes.KNOCKING_GHOST,resolvedIntensity);
            }
        });
    }

    /**
     * 厉鬼标签
     */
    @Override
    public GhostClassification classification() {
        return GhostClassification.of(
                GhostTag.ENTITY,
                GhostTag.EXISTENCE_FORM,
                GhostTag.DOOR
        );
    }

    /**
     * 声明能够压制的目标标签；空集合表示没有额外的标签压制对象。
     */
    @Override
    public GhostClassification suppressionTargets() {
        return GhostClassification.empty();
    }

    /**
     * 返回可分配的压制单位数量，供驾驭压制配置使用。
     */
    @Override
    public int suppressionUnits() {
        return 1;
    }

    /**
     * 返回每个压制单位对应的基础灵异强度。
     */
    @Override
    public double suppressionUnitStrength() {
        return 20.0D;
    }

    /** 行为传入门参数；主动输入由世界接口解析，二者共用同一敲门能力。 */
    private static BlockPos door(GhostAbilityContext context) {
        var world = context.getModuleContext().world();
        return world.normalizeDoor(context.parameters() instanceof DoorKnockParameters input ? input.door() : world.aimedBlock(8));
    }
}
