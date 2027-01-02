package com.qidate.qisplan2.ghost.module.implementation;

import com.qidate.qisplan2.ghost.module.form.GhostPhysicalForm;
import com.qidate.qisplan2.ghost.module.form.GhostShapes;
import com.qidate.qisplan2.ghost.module.form.GhostShape;
import com.qidate.qisplan2.ghost.module.form.GhostForm;
import com.qidate.qisplan2.ghost.module.ability.flow.*;

import java.util.Set;
import com.qidate.qisplan2.ghost.module.environment.GhostWorkstationAccess;
import com.qidate.qisplan2.ghost.module.*;
import com.qidate.qisplan2.ghost.module.ability.*;
import com.qidate.qisplan2.ghost.module.event.*;
import com.qidate.qisplan2.ghost.module.influence.GhostInfluenceType;
import com.qidate.qisplan2.death.ModDamageTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvents;
import java.util.List;

/** 完整鬼灶台：携食者靠近触发袭击，另提供独立的炼制工作台能力，不识别载体。 */
public final class GhostStoveModule implements GhostModule {
    @Override public int panelColor() { return 0xff9a48; }

    public static final ResourceLocation ID = ResourceLocation.parse("qisplan2:ghost_stove");

    /** 炉膛只有一个出口，炉壁另留表面和穿刺位。 */
    private static final GhostForm FORM = GhostForm.DEFAULT
            .withPhysical(GhostPhysicalForm.structure(GhostPhysicalForm.Structure.CUBE))
            .withShape(new GhostShape(GhostShape.Body.baked(80,List.of(
                    GhostShapes.face(-4,5,-8.2f), GhostShapes.face(4,5,-8.2f),
                    GhostShapes.at(GhostShape.PIERCE,0,7,-8,.5f),
                    GhostShapes.at(GhostShape.REST,0,14,0,.4f)),
                    GhostShape.Region.local(GhostShape.CHAMBER,GhostShapes.energy(0,18,0,12)),
                    GhostShapes.piece(ID,"body",0,8,0,0))));
    @Override public GhostForm form() { return FORM; }

    public static final ResourceLocation ATTACK = ResourceLocation.parse("qisplan2:ghost_stove/food_attack");
    public static final ResourceLocation WORKSTATION = ResourceLocation.parse("qisplan2:ghost_stove/workstation");
    /** 以环境位置为中心各延伸五格；适配器只负责平移与查询。 */
    public static final AABB AREA = new AABB(-5,-5,-5,5,5,5);
    private static final CarriedItemSelector FOOD = CarriedItemSelector.food();
    /** 沿用旧默认灵异强度 1。 */
    public ResourceLocation getId() { return ID; }
    /** 工作台制作属于能力维护；死机禁止自动袭击，但不禁止已经投入的炼制。 */
    public boolean ticksAbilities() { return true; }

    /** 维护已启动能力，由注册时声明的 Tick 订阅调度。 */
    public void tickAbilities(GhostModuleContext context) { context.world().workstations().tick(GhostWorkstationAccess.FIVE_SLOT_COOKING); }
    /** 物品等交互适配器发布使用事实时，直接调用工作台能力，死机不禁止手动使用。 */
    public Set<Class<? extends GhostEvent>> abilityEventTypes() { return Set.of(GhostUseEvent.class); }

    /** 仅接收已声明订阅的持续能力事实。 */
    public void onAbilityEvent(GhostModuleContext context, GhostEvent event) {
        if (event instanceof GhostUseEvent) context.continueAbility(WORKSTATION,event);
    }
    /** 目标必须仍在范围内、符合袭击资格并携带食物。 */
    private static boolean eligible(GhostModuleContext context, LivingEntity target) {
        return target != null && context.world().inArea(target,AREA)
                && context.world().hasCarriedItem(target, stack -> FOOD.matches(stack, target));
    }
    /** 从语义或主动瞄准解析作用目标，不返回或识别来源载体。 */
    private static LivingEntity target(GhostAbilityContext context) {
        return context.event() instanceof ItemCarriedEvent event ? event.target() : context.getModuleContext().world().aimedTarget(8);
    }
    /** 工作台的交互者由可信的调用参数提供。 */
    private static LivingEntity user(GhostAbilityContext context) {
        return context.event() instanceof GhostUseEvent event ? event.user()
                : context.parameters() instanceof GhostInvocationParameters input ? input.recipient() : null;
    }
    /** 规则只查询一个局部 AABB，并把携食事实提交到共享灵异裁决会话。 */
    public List<GhostRule> getRules() { return List.of(new GhostRule() {
        /** 返回规则标识。 */
        public ResourceLocation getId() { return ResourceLocation.parse("qisplan2:ghost_stove/nearby_food"); }

        /** 携带事件由范围和物品条件订阅产生，无需订阅周期事件。 */
        public Set<Class<? extends GhostEvent>> eventTypes() { return Set.of(); }

        /** 食物条件也可以替换为 CarriedItemSelector.items(...) 或 tag(...)。 */
        public List<CarriedItemObservation> carriedItems() { return List.of(new CarriedItemObservation(AREA, FOOD)); }

        /** 规则只处理框架已观察到的事实，能力媒介在实际执行前重新验证。 */
        public boolean canTrigger(GhostRuleContext c, GhostEvent event) {
            return event instanceof ItemCarriedEvent && c.getModuleContext().world().present();
        }
        /** 同一次携带事实参与本轮共享裁决，不再由模块伪造事件。 */
        public void onTrigger(GhostRuleContext c, GhostEvent event) {
            var target = ((ItemCarriedEvent) event).target();
            c.submitAbilityInfluence(ATTACK,event,target.getUUID(),GhostInfluenceType.ATTACK,c.getModuleContext().effectiveIntensity());
        }
    }); }
    /** 两个独立公开能力分别声明自己的媒介，工作台不继承携食袭击条件。 */
    public List<GhostAbility> getIntrinsicAbilities() {
        return List.of(new GhostAbility() {
            /** 本能力无持续前摇，显式声明瞬时行为。 */
            @Override public GhostAbilityBehavior<GhostAbilityContext> behavior(){return GhostAbilityBehavior.instant();}

            /** 当前能力的作用范围由此阶段声明。 */
            @Override public List<GhostEffectTarget> targets(GhostAbilityContext context){
                return GhostAbilityTargets.one(context.getModuleContext().world().effectTarget(target(context)));
            }

            /** 返回携食袭击标识。 */
            public ResourceLocation getId() { return ATTACK; }
            /** 显示食物主题图标。 */
            public ResourceLocation iconTexture() { return ResourceLocation.parse("minecraft:textures/item/bread.png"); }
            /** 主动袭击同样参加保护与死机裁决。 */
            public GhostAbilityInfluence activeInfluence(GhostAbilityContext c) {
                return GhostAbilityInfluence.of(target(c),GhostInfluenceType.ATTACK,c.getModuleContext().effectiveIntensity());
            }
            /** 范围和食物是能力硬前提，延迟执行也会重新校验。 */
            public List<GhostMedium> media(GhostAbilityContext ignored) {
                return List.of(new GhostMedium() {
                    /** 返回携食范围媒介标识。 */
                    public ResourceLocation getId() { return ResourceLocation.parse("qisplan2:ghost_stove/food_in_range"); }
                    /** 重查物品与范围，不信任此前观察到的事实。 */
                    public boolean allows(GhostAbilityContext c) { return eligible(c.getModuleContext(),target(c)); }
                });
            }
            /** 额外条件由媒介统一处理。 */
            public boolean canExecute(GhostAbilityContext c) { return true; }
            /** 只有裁决获准后才播放表现并尝试击杀。 */
            public boolean result(GhostAbilityContext c, GhostEffectTarget resolvedTarget, double resolvedIntensity) {
                return resolvedTarget.attack(ModDamageTypes.GHOST_STOVE,resolvedIntensity);
            }
        }, new GhostAbility() {
            /** 本能力无持续前摇，显式声明瞬时行为。 */
            @Override public GhostAbilityBehavior<GhostAbilityContext> behavior(){return GhostAbilityBehavior.instant();}

            /** 当前能力的作用范围由此阶段声明。 */
            @Override public List<GhostEffectTarget> targets(GhostAbilityContext context){
                return GhostAbilityTargets.one(context.getModuleContext().world().effectTarget(user(context)));
            }
            /** 返回工作台能力标识。 */
            public ResourceLocation getId() { return WORKSTATION; }
            @Override public boolean needsRecipient() { return true; }
            /** 使用已有物品图标。 */
            public ResourceLocation iconTexture() { return ResourceLocation.parse("minecraft:textures/item/blaze_powder.png"); }
            /** 工作台出口判断交互者、距离和实际承载状态。 */
            public boolean canExecute(GhostAbilityContext c) { return c.getModuleContext().world().workstations().canOpen(GhostWorkstationAccess.FIVE_SLOT_COOKING,user(c)); }
            /** 玩家、实体或方块形态均通过同一工作台端口打开菜单。 */
            public boolean result(GhostAbilityContext c, GhostEffectTarget resolvedTarget, double resolvedIntensity) {
                return resolvedTarget.openWorkstation(GhostWorkstationAccess.FIVE_SLOT_COOKING);
            }
        });
    }
}
