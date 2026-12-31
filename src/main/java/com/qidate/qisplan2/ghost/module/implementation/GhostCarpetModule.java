package com.qidate.qisplan2.ghost.module.implementation;

import com.qidate.qisplan2.ghost.module.form.GhostShapes;
import com.qidate.qisplan2.ghost.module.form.GhostShape;
import com.qidate.qisplan2.ghost.module.form.GhostForm;
import com.qidate.qisplan2.ghost.module.ability.flow.*;

import java.util.Set;
import com.qidate.qisplan2.core.ModGameRules;
import com.qidate.qisplan2.ghost.module.ability.GhostAbilityInfluence;
import net.minecraft.world.entity.LivingEntity;
import com.qidate.qisplan2.death.ModDamageTypes;
import com.qidate.qisplan2.ghost.module.*;
import com.qidate.qisplan2.ghost.module.ability.*;
import com.qidate.qisplan2.ghost.module.data.GhostModuleInitialData;
import com.qidate.qisplan2.ghost.module.event.*;
import com.qidate.qisplan2.ghost.module.influence.GhostInfluenceType;
import com.qidate.qisplan2.ghost.module.influence.GhostInfluenceCollector;
import java.util.List;
import com.qidate.qisplan2.ghost.module.environment.BlockSpreadSpec;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;

/**
 * 完整鬼地毯：累计接触达到一轮时提交灵异袭击，获准后执行袭击，击杀成功才蔓延。
 * 离开不清空进度；只有真实接触采样增加计时。模块不读取或判断自己的宿主类型。
 * 计时阈值属于规则，接触事实属于媒介，世界效果统一由环境出口实现。
 */
public final class GhostCarpetModule implements GhostModule {
    @Override public int panelColor() { return 0xc95887; }

    public static final ResourceLocation ID = id("ghost_carpet");

    /** 保留一像素厚度，附着点抬到织物上方，传播只沿外缘。 */
    private static final GhostForm FORM = GhostForm.DEFAULT
            .withShape(new GhostShape(GhostShape.Body.baked(80,List.of(
                    GhostShapes.face(0,2.6f,0), GhostShapes.at(GhostShape.REST,0,1,0,.52f),
                    GhostShapes.at(GhostShape.REST,5,1,1,.5f)),
                    GhostShape.Region.cover(GhostShape.RIM,
                            GhostShapes.energy(-6,4,6,7), GhostShapes.energy(6,4,6,7),
                            GhostShapes.energy(-6,4,-6,7), GhostShapes.energy(6,4,-6,7)),
                    GhostShapes.piece(ID,"body",0,8,0,0))));
    @Override public GhostForm form() { return FORM; }

    public static final ResourceLocation ATTACK = id("ghost_carpet/contact_attack");
    public static final int CONTACT_TICKS = 15 * 20;
    private static final String PROGRESS = "contactTicks";

    /** 鬼地毯只声明自己的蔓延参数：同高四向、链式、仅空气、必须有下方支撑。 */
    private static final BlockSpreadSpec SPREAD = new BlockSpreadSpec(
            ID, 2, 3, BlockSpreadSpec.Shape.HORIZONTAL_2D, BlockSpreadSpec.Pattern.CHAIN,
            BlockSpreadSpec.Replacement.AIR_ONLY, true, 2, 4096);

    /** 在模组命名空间内创建规则和能力标识。 */
    private static ResourceLocation id(String path) { return ResourceLocation.fromNamespaceAndPath("qisplan2", path); }

    /** 返回完整鬼地毯的模块身份。 */
    @Override
    public ResourceLocation getId() { return ID; }

    /** 沿用旧鬼地毯的初始袭击强度 2，实例后续以自己的强度数据为准。 */
    @Override
    public GhostModuleInitialData getInitialData() { return new GhostModuleInitialData(2, 0); }

    /** 声明接触媒介；累计十五秒属于规则，主动调用仍需有真实接触目标。 */
    private static List<GhostMedium> abilityMedia() {
        return List.of(new GhostMedium() {
            /** 返回接触媒介标识。 */
            public ResourceLocation getId() { return id("ghost_carpet/contact"); }
            /** 只接受服务端仍存活目标的接触事实，不用宿主类别决定能力资格。 */
            public boolean allows(GhostAbilityContext c) {
                return contactTarget(c) != null;
            }
        });
    }

    /** 返回累计接触规则；瞬时点击不计入持续时间。 */
    @Override
    public List<GhostRule> getRules() {
        return List.of(new GhostRule() {
            /** 返回累计接触规则标识。 */
            public ResourceLocation getId() { return id("ghost_carpet/contact_duration"); }
            /** 复用接触语义，只处理携带真实持续时长的采样。 */
            public Set<Class<? extends GhostEvent>> eventTypes() { return Set.of(TouchEvent.class); }
            /** 已由订阅索引定位；此处只判断事件携带的事实。 */
            public boolean matches(GhostEvent event) {
                return event instanceof TouchEvent touch && touch.elapsedTicks() > 0;
            }
            /** 只在目标仍存活的服务端推进；死机过滤由规则运行时处理。 */
            public boolean canTrigger(GhostRuleContext c, GhostEvent event) {
                return event instanceof TouchEvent touch && touch.target().isAlive()
                        && !touch.target().level().isClientSide();
            }
            /** 沉睡仍累计真实接触，满一轮才惊醒；不袭击、不蔓延。 */
            public boolean disturbedWhileSleeping(GhostRuleContext c, GhostEvent event) {
                if (!canTrigger(c, event)) return false;
                var touch = (TouchEvent) event; var m = c.getModuleContext();
                int attempts = m.targetState().accumulate(touch.target(), PROGRESS, touch.elapsedTicks(),
                        m.world().integerRule(touch.target(), ModGameRules.GHOST_CARPET_KILL_TIME, CONTACT_TICKS));
                return attempts > 0;
            }
            /** 每次先保存新进度，再提交裁决；袭击被挡住也已消耗本轮接触时间。 */
            public void onTrigger(GhostRuleContext c, GhostEvent event) {
                var touch = (TouchEvent) event;
                var context = c.getModuleContext();
                int interval = context.world().integerRule(touch.target(), ModGameRules.GHOST_CARPET_KILL_TIME, CONTACT_TICKS);
                int attempts = context.targetState().accumulate(touch.target(), PROGRESS, touch.elapsedTicks(), interval);
                if (attempts > 0)
                    GhostInfluenceCollector.collectCurses(c, touch.target().getUUID(), touch.target().getServer());
                for (int i = 0; i < attempts; i++)
                    c.submitAbilityInfluence(ATTACK, touch, touch.target().getUUID(),
                            GhostInfluenceType.ATTACK, context.effectiveIntensity());
            }
        });
    }

    /**
     * 累计本次真实接触时间，保留不足一轮的余数并返回完整轮数。
     * 离开时不调用此方法，因此不会清零或把离线时间算作接触。
     */
    public static int accumulate(CompoundTag state, int elapsedTicks) {
        return accumulate(state, elapsedTicks, CONTACT_TICKS);
    }

    /** 按环境提供的有效间隔累计；配置改变时保留已有时间，并据新阈值结算完整轮数。 */
    public static int accumulate(CompoundTag state, int elapsedTicks, int interval) {
        if (interval <= 0) throw new IllegalArgumentException("Non-positive contact interval");
        if (elapsedTicks < 0) throw new IllegalArgumentException("Negative contact duration");
        long total = Math.max(0, state.getInt(PROGRESS)) + (long) elapsedTicks;
        state.putInt(PROGRESS, (int)(total % interval));
        return (int)(total / interval);
    }

    /** 能力只执行获准效果，不自行累计接触时间或重新触发规则。 */
    @Override
    public List<GhostAbility> getIntrinsicAbilities() {
        return List.of(new GhostAbility() {
            /** 本能力无持续前摇，显式声明瞬时行为。 */
            @Override public GhostAbilityBehavior<GhostAbilityContext> behavior(){return GhostAbilityBehavior.instant();}

            /** 当前能力的作用范围由此阶段声明。 */
            @Override public List<GhostEffectTarget> targets(GhostAbilityContext context){
                return GhostAbilityTargets.one(context.getModuleContext().world().effectTarget(contactTarget(context)));
            }

            /** 本能力独立声明硬性媒介，所有调用渠道统一检查。 */
            @Override public List<GhostMedium> media(GhostAbilityContext context) { return abilityMedia(); }

            /** 主动渠道与规则使用相同的袭击/保护语义，获准前不执行世界效果。 */
            @Override public GhostAbilityInfluence activeInfluence(GhostAbilityContext context) {
                return GhostAbilityInfluence.of(contactTarget(context), GhostInfluenceType.ATTACK, context.getModuleContext().effectiveIntensity());
            }

            /** 技能图标由所属模块直接声明。 */
            @Override public ResourceLocation iconTexture() { return ResourceLocation.parse("qisplan2:textures/modules/ghost_carpet/body.png"); }

            /** 返回灵异袭击能力标识。 */
            public ResourceLocation getId() { return ATTACK; }

            /** 确认本次调用具有接触目标。 */
            public boolean canExecute(GhostAbilityContext c) { return contactTarget(c) != null; }

            /** 播放袭击表现并尝试击杀；只有实际击杀成功后才请求地毯蔓延。 */
            public boolean result(GhostAbilityContext c, GhostEffectTarget resolvedTarget, double resolvedIntensity) {
                resolvedTarget.contactFeedback();
                boolean killed=resolvedTarget.attack(ModDamageTypes.GHOST_CARPET,resolvedIntensity);
                if(killed)resolvedTarget.spread(SPREAD,resolvedIntensity);
                return killed;
            }
        });
    }

    /** 接触是媒介，不要求先触发自动规则；主动释放仍必须正在接触目标。 */
    private static LivingEntity contactTarget(GhostAbilityContext context) {
        if (context.event() instanceof TouchEvent touch)
            return touch.target().isAlive() && !touch.target().level().isClientSide() ? touch.target() : null;
        var world = context.getModuleContext().world();
        var target = world.aimedTarget(3);
        return target != null && target.isAlive() && world.touching(target) ? target : null;
    }
}
