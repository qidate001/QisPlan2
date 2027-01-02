package com.qidate.qisplan2.ghost.module.implementation;

import com.qidate.qisplan2.ghost.module.form.GhostPhysicalForm;
import com.qidate.qisplan2.ghost.module.form.GhostShapes;
import com.qidate.qisplan2.ghost.module.form.GhostAssets;
import com.qidate.qisplan2.ghost.module.form.GhostShape;
import com.qidate.qisplan2.ghost.module.ability.flow.*;

import com.qidate.qisplan2.ghost.module.form.GhostForm;
import com.qidate.qisplan2.ghost.module.form.GhostExistence;
import java.util.Set;
import com.qidate.qisplan2.ghost.module.influence.GhostAttackResponse;
import com.qidate.qisplan2.ghost.bearing.GhostModuleForm;

import com.qidate.qisplan2.ghost.bearing.SpiritualPart;
import com.qidate.qisplan2.ghost.corrosion.GhostCorrosion;
import com.qidate.qisplan2.ghost.module.GhostMedium;
import com.qidate.qisplan2.ghost.module.ImmediateGhostModule;
import com.qidate.qisplan2.ghost.module.GhostRule;
import com.qidate.qisplan2.ghost.module.GhostRuleContext;
import com.qidate.qisplan2.ghost.module.ability.GhostAbility;
import com.qidate.qisplan2.ghost.module.ability.GhostAbilityContext;
import com.qidate.qisplan2.ghost.module.data.GhostModuleInitialData;
import com.qidate.qisplan2.ghost.module.event.GhostEvent;
import com.qidate.qisplan2.ghost.module.event.ModuleTickEvent;
import com.qidate.qisplan2.ghost.module.event.SupernaturalAttackEvent;
import com.qidate.qisplan2.ghost.module.influence.GhostInfluenceType;
import java.util.List;
import net.minecraft.resources.ResourceLocation;

/**
 * 完整鬼寿衣：覆盖媒介成立时，以永久最大生命损失抵挡来袭，并持续侵蚀当前生命。
 * 模块只处理语义事实、强度与计时，覆盖关系和生命操作均由接口解释。
 */
public final class GhostShroudModule implements ImmediateGhostModule {
    @Override public int panelColor() { return 0xc4b9a3; }

    /** 形态统一声明承载、侵蚀与力量来源，不判断宿主种类。 */
    @Override public GhostForm form() { return FORM; }

    public static final ResourceLocation ID = id("ghost_shroud");

    /** 没有其他骨架时使用基础人形展示衣身，肩线跟随躯干骨骼。 */
    private static final GhostForm FORM = GhostForm.DEFAULT
            .withPhysical(GhostPhysicalForm.garment(ResourceLocation.parse("qisplan2:textures/modules/ghost_shroud/worn.png")))
            .withExistence(GhostExistence.SOURCE.withBearing(GhostModuleForm.replacing(SpiritualPart.SKIN))
                    .withCorrosion(GhostCorrosion.builder().add(SpiritualPart.SKIN, 60).build()))
            .withShape(new GhostShape(GhostShapes.humanoid(GhostShape.STEVE.asset(),55),"",null,List.of(
                    new GhostShape.Part(GhostShape.TORSO,GhostShape.GARMENT,
                            GhostAssets.texture(GhostAssets.asset(ID,"worn")),null,0xffffff,1,false,false))));

    public static final ResourceLocation PROTECT = id("ghost_shroud/protect");
    // 沿用旧属性标识，让存档中已经支付的永久代价继续累计。
    private static final ResourceLocation LOSS = id("ghost_shroud_max_health_loss");
    private static final int DRAIN_INTERVAL = 500;

    /** 创建模块内部标识。 */
    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath("qisplan2", path);
    }

    /** 返回唯一模块身份。 */
    @Override public ResourceLocation getId() { return ID; }

    /** 新实例初始强度为三十；运行时抵挡上限读取实例当前强度。 */
    @Override public GhostModuleInitialData getInitialData() { return new GhostModuleInitialData(30, 0); }

    /** 使用既有物品纹理作为模块图标。 */
    @Override public ResourceLocation iconTexture() { return id("textures/modules/ghost_shroud/icon.png"); }

    /** 按实际抵挡量支付最大生命，最低一点；非有限强度不能形成合法代价。 */
    public static double protectionCost(double intensity) {
        return Double.isFinite(intensity) && intensity >= 0 ? Math.max(1, intensity) : Double.POSITIVE_INFINITY;
    }

    /** 保护与持续侵蚀都要求覆盖媒介；保护还必须对应当前受袭目标。 */
    private static List<GhostMedium> abilityMedia() {
        return List.of(new GhostMedium() {
            /** 返回覆盖媒介标识。 */
            public ResourceLocation getId() { return id("ghost_shroud/surface"); }

            /** 不询问覆盖如何实现，只验证环境提供的关系事实。 */
            public boolean allows(GhostAbilityContext context) {
                var environment = context.getModuleContext().environment();
                return environment.surfaceCovered()
                        && (!(context.event() instanceof SupernaturalAttackEvent attack)
                        || environment.coversSurface(attack.target()));
            }
        });
    }

    /** 对抗声明只调用本模块的保护能力，规则状态、媒介和付费逻辑仍由执行器检查。 */
    @Override public List<GhostAttackResponse> getAttackResponses() {
        return List.of((module, attack) -> module.reactAbility(PROTECT, attack.event()));
    }

    /** 持续侵蚀仍属于自动规则；袭击抵挡由对抗声明参与。 */
    @Override public List<GhostRule> getRules() {
        return List.of(new GhostRule() {
            /** 返回持续侵蚀规则标识。 */
            public ResourceLocation getId() { return id("ghost_shroud/erosion"); }

            /** 只接收统一模块生命周期事件。 */
            public Set<Class<? extends GhostEvent>> eventTypes() { return Set.of(ModuleTickEvent.class,SupernaturalAttackEvent.class); }


            /** 受到覆盖表面的灵异袭击才惊醒；不支付生命代价、不抵挡本次袭击。 */
            public boolean disturbedWhileSleeping(GhostRuleContext c, GhostEvent event) {
                return event instanceof SupernaturalAttackEvent attack
                        && c.getModuleContext().environment().surfaceCovered()
                        && c.getModuleContext().environment().coversSurface(attack.target());
            }

            /** 未覆盖时暂停计时；死机和沉睡由规则运行时统一阻止。 */
            public boolean canTrigger(GhostRuleContext context, GhostEvent event) {
                return event instanceof ModuleTickEvent && context.getModuleContext().environment().surfaceCovered();
            }

            /** 计时存入模块独有数据，迁移或保存时随模块一起保留。 */
            public void onTrigger(GhostRuleContext context, GhostEvent event) {
                var module = context.getModuleContext();
                var data = module.getCustomData();
                int ticks = Math.clamp(data.getInt("erosionTicks"), 0, DRAIN_INTERVAL - 1) + 1;
                data.putInt("erosionTicks", ticks >= DRAIN_INTERVAL ? 0 : ticks);
                module.setCustomData(data);
                if (ticks >= DRAIN_INTERVAL) {
                    module.world().drainHealth(1);
                }
            }
        });
    }

    /** 能力只通过世界端口支付生命代价，不接触具体宿主实现。 */
    @Override public List<GhostAbility> getIntrinsicAbilities() {
        return List.of(new GhostAbility() {
            /** 本能力无持续前摇，显式声明瞬时行为。 */
            @Override public GhostAbilityBehavior<GhostAbilityContext> behavior(){return GhostAbilityBehavior.instant();}

            /** 当前能力的作用范围由此阶段声明。 */
            @Override public List<GhostEffectTarget> targets(GhostAbilityContext context){return List.of(GhostAbilityFlow.LOCAL);}

            /** 本能力独立声明硬性媒介，所有调用渠道统一检查。 */
            @Override public List<GhostMedium> media(GhostAbilityContext context) { return abilityMedia(); }

            /** 技能图标由所属模块直接声明。 */
            @Override public ResourceLocation iconTexture() { return ResourceLocation.parse("qisplan2:textures/modules/ghost_shroud/icon.png"); }

            /** 返回保护能力标识。 */
            public ResourceLocation getId() { return PROTECT; }

            /** 多个保护依次执行时，后续保护必须再次检查袭击结果。 */
            public boolean canExecute(GhostAbilityContext context) {
                return context.event() instanceof SupernaturalAttackEvent attack && !attack.isBlocked();
            }

            /** 每次最多抵挡自身强度；代价支付失败时，不修改来袭剩余强度。 */
            public boolean result(GhostAbilityContext context, GhostEffectTarget resolvedTarget, double resolvedIntensity) {
                if (!canExecute(context)) return false;
                var attack = (SupernaturalAttackEvent) context.event();
                var module = context.getModuleContext();
                double capacity = module.effectiveIntensity();
                if (!Double.isFinite(capacity) || capacity <= 0) return false;
                double absorbed = Math.min(attack.remainingIntensity(), capacity);
                if (!module.world().consumeMaxHealth(LOSS, protectionCost(absorbed), 1)) return false;
                // 只削弱已经支付代价的部分；未归零时，后续保护及原袭击继续处理剩余强度。
                attack.absorb(absorbed);
                return true;
            }
        });
    }
}
