package com.qidate.qisplan2.ghost.module.implementation.umbrella;

import com.qidate.qisplan2.ghost.module.form.GhostPhysicalForm;
import com.qidate.qisplan2.ghost.module.form.GhostAssets;
import com.qidate.qisplan2.ghost.module.ability.flow.*;

import java.util.Set;
import com.qidate.qisplan2.ghost.module.form.GhostForm;
import com.qidate.qisplan2.ghost.module.form.GhostShape;
import com.qidate.qisplan2.ghost.module.form.GhostShape.Socket;
import com.qidate.qisplan2.death.ModDamageTypes;
import com.qidate.qisplan2.ghost.domain.shape.CylinderDomainShape;
import com.qidate.qisplan2.ghost.module.*;
import com.qidate.qisplan2.ghost.module.ability.*;
import com.qidate.qisplan2.ghost.module.data.GhostModuleInitialData;
import com.qidate.qisplan2.ghost.module.domain.GhostDomainDefinition;
import com.qidate.qisplan2.ghost.module.domain.GhostDomainShaderEffect;
import com.qidate.qisplan2.ghost.module.event.*;
import com.qidate.qisplan2.ghost.module.influence.GhostInfluenceType;
import net.minecraft.resources.ResourceLocation;
import java.util.List;
import java.util.Optional;

/** 鬼雨伞的完整定义：撑开鬼域，鬼雨袭击与反噬均属于模块能力。 */
public final class GhostUmbrellaModule implements GhostModule {
    @Override public int panelColor() { return 0x9e8fc7; }

    public static final ResourceLocation ID = ResourceLocation.parse("qisplan2:ghost_umbrella");
    private static final ResourceLocation RAIN = ResourceLocation.parse("qisplan2:ghost_umbrella/rain");
    private static final ResourceLocation STILL = ResourceLocation.parse("qisplan2:ghost_umbrella/still");

    private static final ResourceLocation CLOSED = GhostAssets.asset(ID,"closed");
    private static final ResourceLocation OPEN = GhostAssets.asset(ID,"open");
    private static final GhostForm FORM = GhostForm.DEFAULT
            .withPhysical(GhostPhysicalForm.handheld(GhostPhysicalForm.Handling.FOLDING, 0)).withShape(new GhostShape(
            canopy(false), "domainOpen", canopy(true), List.of(
                    GhostShape.Part.grip(CLOSED,OPEN,6))));
    @Override public GhostForm form() { return FORM; }

    /** 伞面各瓣自带旋转，只需描述一瓣上的局部位置。伞杆和吊坠不属于边缘。 */
    private static GhostShape.Body canopy(boolean open) {
        var sockets = new java.util.ArrayList<Socket>();
        var edge = new java.util.ArrayList<Socket>();
        sockets.add(new Socket(GhostShape.PANEL,"pendant",0,12,-2,.32f));
        sockets.add(new Socket(GhostShape.PIERCE,"ferrule",0,41,-1,.34f));
        for (int i=1;i<=16;i++) {
            String bone = "leaf_" + (i<10 ? "0" : "") + i;
            if (open) edge.add(new Socket(GhostShape.ENERGY,bone,0,35,25,8));
            if (open || i%4==1)
                sockets.add(new Socket(GhostShape.SURFACE,bone,0,open?36:25,open?22:5.5f,.55f));
        }
        return GhostShape.Body.rigid(open?OPEN:CLOSED,sockets).withRegions(open
                ? new GhostShape.Region(GhostShape.RIM,edge.size(),edge)
                : GhostShape.Region.local(GhostShape.RIM,new Socket(GhostShape.ENERGY,"ferrule",0,45,0,11)));
    }

    /** 模块身份也是鬼域类型和渲染资源身份。 */
    @Override public ResourceLocation getId(){return ID;}

    /** 新鬼伞的基础强度，袭击倍率由能力单独定义。 */
    public static final double INITIAL_INTENSITY = 30000;
    @Override public GhostModuleInitialData getInitialData(){return new GhostModuleInitialData(INITIAL_INTENSITY,0);}

    /** 雨幕使用单层圆柱，不开启框架透视和化虹。 */
    @Override public Optional<GhostDomainDefinition> domainDefinition(){
        return Optional.of(GhostUmbrellaModuleDomain.DEFINITION);
    }

    /** 所有能力都要求真实暴露，雨幕袭击额外验证本模块鬼域的有效覆盖。 */
    private static List<GhostMedium> abilityMedia(){
        return List.of(new GhostMedium(){
            /** 返回当前媒介、规则或能力的稳定标识。 */
            public ResourceLocation getId(){return ResourceLocation.parse("qisplan2:ghost_umbrella/exposed");}
            /** 校验真实暴露与有效覆盖，不从宿主类型推断媒介。 */
            public boolean allows(GhostAbilityContext c){
                var world=c.getModuleContext().world();
                if(!world.present())return false;
                return true;
            }
        });
    }

    /** 使用事实只请求开关；死机物品规则不触发，但驾驭主动调用仍可使用能力。 */
    @Override public List<GhostRule> getRules(){
        return List.of(new GhostRule(){
            /** 返回当前媒介、规则或能力的稳定标识。 */
            public ResourceLocation getId(){return ResourceLocation.parse("qisplan2:ghost_umbrella/use");}
            /** 只接受已经发生的使用事实。 */
            public Set<Class<? extends GhostEvent>> eventTypes() { return Set.of(GhostUseEvent.class); }

            /** 规则只在当前环境具备鬼域出口时触发。 */
            public boolean canTrigger(GhostRuleContext c,GhostEvent e){return c.getModuleContext().world().canToggleDomain();}
            /** 通过统一执行器请求开关能力。 */
            public void onTrigger(GhostRuleContext c,GhostEvent e){c.getModuleContext().reactDomainToggle(e);}
        });
    }

    /** 展开的鬼域维持停步代价；能力状态由统一执行器校验。 */
    @Override public boolean ticksAbilities() { return true; }

    /** 维护已启动能力，由注册时声明的 Tick 订阅调度。 */
    public void tickAbilities(GhostModuleContext c){if(c.world().domain().exists())c.continueAbility(STILL,null);}

    /** 周期曝光继续已展开的雨幕能力，不让域控制器直接实施袭击。 */
    @Override public Set<Class<? extends GhostEvent>> abilityEventTypes() { return Set.of(GhostDomainExposureEvent.class); }

    /** 仅接收已声明订阅的持续能力事实。 */
    public void onAbilityEvent(GhostModuleContext c,GhostEvent event) {
        if (event instanceof GhostDomainExposureEvent e && c.world().containsInDomain(e.domainId(),e.target())) c.continueAbility(RAIN,e);
    }

    @Override public int minimumDomainOpenTicks() { return 200; }

    @Override public List<GhostAbility> getIntrinsicAbilities() {
        return List.of(
        new GhostAbility(){
            /** 本能力无持续前摇，显式声明瞬时行为。 */
            @Override public GhostAbilityBehavior<GhostAbilityContext> behavior(){return GhostAbilityBehavior.instant();}

            /** 当前能力的作用范围由此阶段声明。 */
            @Override public List<GhostEffectTarget> targets(GhostAbilityContext context){
                return GhostAbilityTargets.one(context.getModuleContext().world().effectTarget(context.event() instanceof GhostDomainExposureEvent e ? e.target() : null));
            }

            /** 本能力独立声明硬性媒介，所有调用渠道统一检查。 */
            @Override public List<GhostMedium> media(GhostAbilityContext context) { return List.of(GhostMedium.of(RAIN,c -> {var world=c.getModuleContext().world();return world.present() && c.event() instanceof GhostDomainExposureEvent e && world.containsInDomain(e.domainId(),e.target());})); }

            /** 返回当前媒介、规则或能力的稳定标识。 */
            public ResourceLocation getId(){return RAIN;}

            /** 内部持续效果不进入技能轮盘。 */
            public boolean isPublicSkill(){return false;}

            /** 检查该能力的环境条件与持续时间限制。 */
            public boolean canExecute(GhostAbilityContext c){return c.event() instanceof GhostDomainExposureEvent;}

            /** 自身反噬为鬼雨强度四分之一；仍通过统一影响裁决。 */
            public GhostAbilityInfluence activeInfluence(GhostAbilityContext c){
                var e = (GhostDomainExposureEvent)c.event();
                return GhostAbilityInfluence.of(e.target(),GhostInfluenceType.ATTACK,strength(c,e));
            }

            /** 根据模块强度计算雨幕袭击及四分之一的自身反噬。 */
            private double strength(GhostAbilityContext c,GhostDomainExposureEvent e){return c.getModuleContext().effectiveIntensity()/10*(c.getModuleContext().world().isOrigin(e.target())?.25:1);}
            /** 执行已通过状态和媒介检查的能力。 */
            @Override public boolean result(GhostAbilityContext c, GhostEffectTarget resolvedTarget, double resolvedIntensity) {
                return resolvedTarget.attack(ModDamageTypes.GHOST_UMBRELLA,resolvedIntensity);
            }

            /** 鬼雨强度在目标路由前确定，顶替后不重新读取原目标。 */
            public double resultIntensity(GhostAbilityContext c){return strength(c,(GhostDomainExposureEvent)c.event());}
        }, new GhostAbility(){
            /** 本能力无持续前摇，显式声明瞬时行为。 */
            @Override public GhostAbilityBehavior<GhostAbilityContext> behavior(){return GhostAbilityBehavior.instant();}

            /** 当前能力的作用范围由此阶段声明。 */
            @Override public List<GhostEffectTarget> targets(GhostAbilityContext context){return List.of(GhostAbilityFlow.LOCAL);}

            /** 本能力独立声明硬性媒介，所有调用渠道统一检查。 */
            @Override public List<GhostMedium> media(GhostAbilityContext context) { return abilityMedia(); }

            /** 返回当前媒介、规则或能力的稳定标识。 */
            public ResourceLocation getId(){return STILL;}
            /** 每次推进一刻，二十刻合计一次基础刺激。 */
            @Override public GhostAbilityStimulation getStimulation(GhostAbilityContext c) {
                return GhostAbilityStimulation.perTick();
            }
            /** 内部持续效果不进入技能轮盘。 */
            public boolean isPublicSkill(){return false;}
            /** 检查该能力的环境条件与持续时间限制。 */
            public boolean canExecute(GhostAbilityContext c){return c.getModuleContext().world().domain().exists();}
            /** 执行已通过状态和媒介检查的能力。 */
            @Override public boolean result(GhostAbilityContext c, GhostEffectTarget resolvedTarget, double resolvedIntensity) {c.getModuleContext().world().immobilizeSource();
                return true;
            }
        });
    }

}
