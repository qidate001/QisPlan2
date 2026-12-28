package com.qidate.qisplan2.ghost.module.event;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.LivingEntity;
import java.util.Objects;

/**
 * 某个生物听见了指定门处的敲门声。
 *
 * 公共门系统在声音产生并确认听者时立即派发此事实。
 * 发声位置包含鬼门回声。回调已绑定本次敲门，不向模块传递敲门者实体。
 * 延迟、袭击强度和裁决结果属于规则执行流程，不属于听声事件。
 */
public record DoorKnockHeardEvent(BlockPos door,
        LivingEntity target) implements GhostEvent {
    public DoorKnockHeardEvent {
        Objects.requireNonNull(target, "target");
        door = Objects.requireNonNull(door, "door").immutable();
    }
}
