package com.qidate.qisplan2.ghost.module.implementation.door;

import com.qidate.qisplan2.ghost.module.form.GhostInteraction;

import com.qidate.qisplan2.ghost.module.form.GhostPhysicalForm;
import com.qidate.qisplan2.ghost.module.form.GhostShapes;
import com.qidate.qisplan2.ghost.module.form.GhostShape;
import com.qidate.qisplan2.ghost.module.form.GhostForm;
import com.qidate.qisplan2.ghost.module.ability.flow.*;

import java.util.Set;
import com.qidate.qisplan2.ghost.module.*;
import com.qidate.qisplan2.ghost.module.ability.*;
import com.qidate.qisplan2.ghost.module.data.GhostModuleInitialData;
import com.qidate.qisplan2.ghost.module.event.*;
import com.qidate.qisplan2.death.ModDamageTypes;
import net.minecraft.resources.ResourceLocation;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/** 完整鬼门：开门后随机等待，关门时袭击门前、门后与门中目标。 */
public final class GhostDoorModule implements GhostModule {
    @Override public int panelColor() { return 0x54c6d2; }

    public static final ResourceLocation ID = ResourceLocation.parse("qisplan2:ghost_door");

    /** 上下两片共享同一扇门的坐标，正面留出铭牌、穿刺与观察位。 */
    private static final GhostForm FORM = GhostForm.DEFAULT
            .withInteractions(GhostInteraction.use("door", GhostInteraction.Operation.PHYSICAL))
            .withPhysical(GhostPhysicalForm.structure(GhostPhysicalForm.Structure.HINGED))
            .withShape(new GhostShape(GhostShape.Body.baked(80,List.of(
                    GhostShapes.face(-4,27,-1.8f), GhostShapes.face(4,27,-1.8f),
                    GhostShapes.face(0,9,-1.8f), GhostShapes.at(GhostShape.PANEL,0,20,-2.1f,1),
                    GhostShapes.at(GhostShape.PIERCE,5,13,-1.6f,.65f)),
                    GhostShape.Region.cover(GhostShape.RIM,
                            GhostShapes.energy(-7,17,-2,8), GhostShapes.energy(7,17,-2,8),
                            GhostShapes.energy(0,34,0,9)),
                    GhostShapes.piece(ID,"bottom_left",0,8,-6.5f,90),
                    GhostShapes.piece(ID,"top_left",0,24,-6.5f,90))));
    @Override public GhostForm form() { return FORM; }

    public static final ResourceLocation CLOSE = ResourceLocation.parse("qisplan2:ghost_door/close_attack");
    /** 返回模块标识。 */
    public ResourceLocation getId() { return ID; }
    /** 初始强度为 20，后续始终读取模块实例强度。 */
    public GhostModuleInitialData getInitialData() { return new GhostModuleInitialData(20, 0); }

    /** 站在门前属于硬性媒介；开门计时属于规则。 */
    private static List<GhostMedium> abilityMedia() {
        return List.of(new GhostMedium() {
            /** 返回媒介标识。 */
            public ResourceLocation getId() { return ResourceLocation.parse("qisplan2:ghost_door/in_front"); }
            /** 门必须真实打开，且处于环境报告的正面作用范围。 */
            public boolean allows(GhostAbilityContext c) {
                var doors = c.getModuleContext().world().doors();
                return doors.frontDoor() != null && doors.open(doors.frontDoor());
            }
        });
    }

    /** 同一扇门明确发生开关变化时清除旧计时，避免同一 tick 手动关开沿用上一轮截止时间。 */
    public Set<Class<? extends GhostEvent>> abilityEventTypes() { return Set.of(DoorChangedEvent.class); }

    /** 仅接收已声明订阅的持续能力事实。 */
    public void onAbilityEvent(GhostModuleContext context, GhostEvent event) {
        if (!(event instanceof DoorChangedEvent changed)) return;
        var data = context.getCustomData();
        if (data.contains("timedDoor") && data.getLong("timedDoor") == changed.doorPos().asLong()) {
            data.remove("closeAt"); data.remove("timedDoor"); context.setCustomData(data);
        }
    }

    /** 自动行为只走规则运行时，因此死机与沉睡后停止。 */
    public List<GhostRule> getRules() {
        return List.of(new GhostRule() {
            /** 返回计时规则标识。 */
            public ResourceLocation getId() { return ResourceLocation.parse("qisplan2:ghost_door/auto_close"); }
            /** 接受周期语义。 */
            public Set<Class<? extends GhostEvent>> eventTypes() { return Set.of(ModuleTickEvent.class); }

            /** 只在暴露的世界环境中计时。 */
            public boolean canTrigger(GhostRuleContext c, GhostEvent e) { return c.getModuleContext().world().present(); }
            /** 沉睡期间只维护开门计时；到点且射线上有人才惊醒，不关门、不袭击。 */
            public boolean disturbedWhileSleeping(GhostRuleContext c, GhostEvent event) {
                var m = c.getModuleContext(); var doors = m.world().doors(); var pos = doors.frontDoor();
                if (pos == null || !doors.open(pos)) {
                    if (!m.getData().hasCustomKey("closeAt")) return false;
                    var data = m.getCustomData();
                    data.remove("closeAt"); data.remove("timedDoor"); m.setCustomData(data);
                    return false;
                }
                var data = m.getCustomData();
                long now = m.world().gameTime();
                if (!data.contains("closeAt") || data.getLong("timedDoor") != pos.asLong()) {
                    data.putLong("timedDoor", pos.asLong());
                    data.putLong("closeAt", now + ThreadLocalRandom.current().nextInt(300, 801));
                    m.setCustomData(data); return false;
                }
                if (now < data.getLong("closeAt")) return false;
                data.remove("closeAt"); m.setCustomData(data);
                return doors.attackLine(pos, 16).stream().anyMatch(target -> !m.world().isOrigin(target));
            }
            /** 新门或新一轮开启重新随机计时；手动关闭会清除本轮，避免旧延迟误关新一轮。 */
            public void onTrigger(GhostRuleContext c, GhostEvent e) {
                var m = c.getModuleContext(); var doors = m.world().doors(); var pos = doors.frontDoor();
                if (pos == null || !doors.open(pos)) {
                    if (!m.getData().hasCustomKey("closeAt")) return;
                    var data = m.getCustomData();
                    data.remove("closeAt"); data.remove("timedDoor"); m.setCustomData(data);
                    return;
                }
                var data = m.getCustomData();
                long now = m.world().gameTime();
                if (!data.contains("closeAt") || data.getLong("timedDoor") != pos.asLong()) {
                    data.putLong("timedDoor", pos.asLong());
                    data.putLong("closeAt", now + ThreadLocalRandom.current().nextInt(300, 801));
                    m.setCustomData(data);
                } else if (now >= data.getLong("closeAt")) {
                    data.remove("closeAt"); m.setCustomData(data);
                    var run = c.prepareAbility(CLOSE, e); if (run != null) run.run();
                }
            }
        });
    }

    /** 公共关门袭击：主动调用绕过计时，但仍校验正面媒介。 */
    public List<GhostAbility> getIntrinsicAbilities() {
        return List.of(new GhostAbility() {
            /** 本能力无持续前摇，显式声明瞬时行为。 */
            @Override public GhostAbilityBehavior<GhostAbilityContext> behavior(){
                return (c,progress)->{
                    var m = c.getModuleContext();
                    var doors = m.world().doors();
                    var pos = doors.frontDoor();

                    if (pos == null || !doors.close(pos))return GhostAbilityBehavior.Step.CANCELLED;
                    var data=m.getCustomData();data.remove("closeAt");data.remove("timedDoor");m.setCustomData(data);
                    return GhostAbilityBehavior.Step.READY;
                };
            }

            /** 当前能力的作用范围由此阶段声明。 */
            @Override public List<GhostEffectTarget> targets(GhostAbilityContext context){
                var m = context.getModuleContext();
                var doors = m.world().doors();
                var pos = doors.frontDoor();

                if(pos == null)return List.of();
                return doors.attackLine(pos, 16).stream().filter(target
                        -> !m.world().isOrigin(target)).map(m.world()::effectTarget).toList();
            }

        /** 本能力独立声明硬性媒介，所有调用渠道统一检查。 */
        @Override public List<GhostMedium> media(GhostAbilityContext context) { return abilityMedia(); }
            /** 返回独立技能标识。 */
            public ResourceLocation getId() { return CLOSE; }
            /** 使用原版门图标，避免依赖不存在的纹理。 */
            public ResourceLocation iconTexture() { return ResourceLocation.parse("qisplan2:textures/modules/ghost_door/icon.png"); }
            /** 媒介负责门状态校验。 */
            public boolean canExecute(GhostAbilityContext c) { return true; }
            /** 先完成一次关门，再为每位目标分别收集保护并进行灵异裁决。 */
            public boolean result(GhostAbilityContext c, GhostEffectTarget resolvedTarget, double resolvedIntensity) {
                return resolvedTarget.attack(ModDamageTypes.GHOST_DOOR,resolvedIntensity);
            }
        });
    }
}
