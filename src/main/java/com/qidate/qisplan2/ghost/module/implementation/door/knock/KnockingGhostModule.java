package com.qidate.qisplan2.ghost.module.implementation.door.knock;

import com.qidate.qisplan2.ghost.module.ability.flow.*;

import com.qidate.qisplan2.ghost.module.form.GhostForm;
import com.qidate.qisplan2.ghost.module.form.GhostExistence;
import java.util.Set;
import com.qidate.qisplan2.ghost.module.ability.flow.*;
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
    private static final ResourceLocation MEDIUM = ResourceLocation.fromNamespaceAndPath(MODID, "knocking_ghost/door_sound");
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

    /** 形态统一声明承载、侵蚀与力量来源，不判断宿主种类。 */
    @Override public GhostForm form() { return GhostForm.DEFAULT.withExistence(GhostExistence.SOURCE.withCorrosion(CORROSION)); }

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
                        return c.getModuleContext().world().present()
                                && e instanceof DoorKnockHeardEvent heard && c.getModuleContext().world().isOrigin(heard.source());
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
            @Override public List<GhostMedium> media(GhostAbilityContext context) { return List.of(GhostMedium.of(KNOCK,c -> {var world=c.getModuleContext().world();return world.present() && c.isModuleAvailable() && door(c)!=null && world.isDoor(door(c));})); }

            /** 当前能力的作用范围由此阶段声明。 */
            @Override public List<GhostEffectTarget> targets(GhostAbilityContext context){
                return GhostAbilityTargets.one(context.getModuleContext().world().surfaceTarget(door(context)));
            }

            /** 技能图标由所属模块直接声明。 */
            @Override public ResourceLocation iconTexture() { return ResourceLocation.parse("qisplan2:textures/item/ghost_door.png"); }

            /**
             * 获取当前定义的唯一标识。
             * 注册、能力查找和规则分发使用此标识，不代表某个运行时实例。
             */
            @Override public ResourceLocation getId() { return KNOCK; }

            /** 主动使用复苏代价由模块声明；规则与行为调用不重复收取。 */
            @Override public GhostAbilityStimulation getStimulation(GhostAbilityContext c) {
                if (c.source() != GhostAbilityContext.Source.POSSESSION) return GhostAbilityStimulation.standard(c);
                var data = c.getModuleContext().getCustomData();
                long last = data.getLong("lastDirectUse");
                long now = c.getModuleContext().world().gameTime();
                double gain = data.contains("lastDirectUse") && now >= last && now - last < 200 ? 30 : 10;
                return new GhostAbilityStimulation(gain + c.getModuleContext().world().hearingTargets(door(c)) * 2, GhostAbilityStimulation.Timing.ON_ACCEPTED);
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
                    public void finish(GhostAbilityContext c,boolean completed){c.getModuleContext().world().presentAction(completed?"knock":"action_end");}
                };
            }


            /**
             * 执行当前能力的效果。
             * 调用方应使用统一执行器，以确保模块状态和媒介已经检查。
             */
            @Override public boolean result(GhostAbilityContext c, GhostEffectTarget resolvedTarget, double resolvedIntensity) {
                var world = c.getModuleContext().world();
                boolean knocked=resolvedTarget.knock(resolvedIntensity, c::isModuleAvailable, heard -> {
                    // 延续主动释放的能力链；自动行为仍发布听声事实，由规则决定是否袭击。
                    if (c.source() == GhostAbilityContext.Source.POSSESSION) {
                        Runnable attack = c.getModuleContext().prepareContinuation(ATTACK, heard);
                        if (attack != null) world.scheduleKnockAttack(attack);
                    } else c.getModuleContext().dispatchEvent(heard);
                });
                if (c.source() == GhostAbilityContext.Source.POSSESSION) {
                    var state = c.getModuleContext().getCustomData();
                    state.putLong("lastDirectUse", world.gameTime());
                    c.getModuleContext().setCustomData(state);
                    resolvedTarget.breakOrdinaryDoor(resolvedIntensity);
                }

                return knocked;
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
            @Override public List<GhostMedium> media(GhostAbilityContext context) { return List.of(GhostMedium.of(ATTACK,c -> {var world=c.getModuleContext().world();return world.present() && c.isModuleAvailable() && c.event() instanceof DoorKnockHeardEvent heard && world.isOrigin(heard.source()) && heard.target().isAlive() && world.sameWorld(heard.target().level());})); }

            /** 技能图标由所属模块直接声明。 */
            @Override public ResourceLocation iconTexture() { return ResourceLocation.parse("qisplan2:textures/item/ghost_door.png"); }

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
     * 10 秒。
     */
    private static final GhostCorrosion CORROSION =
            GhostCorrosion.builder()
                    .add(SpiritualPart.GLOBAL, 20)
                    .add(SpiritualPart.HAND, 20)
                    .build();


    /**
     * 灵异侵蚀
     */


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
