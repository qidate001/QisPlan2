package com.qidate.qisplan2.ghost.module.form;

import com.qidate.qisplan2.ghost.module.event.GhostEvent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import java.util.function.Function;

/** 形态声明动作与入口。普通使用、对目标使用和需要工具的使用均不限定身体介质。 */
public record GhostInteraction(String name, Trigger trigger, Operation operation,
                               ResourceLocation ability, Function<LivingEntity, GhostEvent> fact) {
    public enum Trigger { USE, ON_LIVING, ON_HOST, WITH_STYLUS }
    public enum Operation { ABILITY, DOMAIN, IGNITION, PHYSICAL, FACT }

    public static GhostInteraction ability(String name, Trigger trigger, ResourceLocation id) {
        return new GhostInteraction(name, trigger, Operation.ABILITY, id, null);
    }
    public static GhostInteraction use(String name, Operation operation) {
        return new GhostInteraction(name, Trigger.USE, operation, null, null);
    }
    /** 只有动作产生的业务事实才进入规则调度，例如已经抽签。 */
    public static GhostInteraction signal(String name, Function<LivingEntity, GhostEvent> fact) {
        return new GhostInteraction(name, Trigger.USE, Operation.FACT, null, fact);
    }
}
