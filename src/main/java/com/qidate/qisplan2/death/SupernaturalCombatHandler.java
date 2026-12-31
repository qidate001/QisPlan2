package com.qidate.qisplan2.death;

import com.qidate.qisplan2.event.DeathCurseHandler;
import com.qidate.qisplan2.ghost.module.host.item.GhostItemModuleHost;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

public final class SupernaturalCombatHandler {

    private SupernaturalCombatHandler() {
    }

    /**
     * 判断一个灵异实体是否允许受到普通伤害。
     *
     * false = 完全免疫
     * true  = 可以正常进入伤害流程
     */
    public static boolean canReceiveNormalDamage(
            LivingEntity entity,
            DamageSource damageSource
    ) {

        // 只有实际携带该命中规则的近战物品可以进入后续事件，弹射物不能借用手中装备。
        return damageSource.getEntity() instanceof Player player && damageSource.getDirectEntity() == player
                && DeathCurseHandler.active(new GhostItemModuleHost(player.getMainHandItem(), player));
    }

    /**
     * 统一判断是否应当免疫普通伤害。
     */
    public static boolean isInvulnerableTo(
            LivingEntity entity,
            DamageSource damageSource
    ) {
        return !canReceiveNormalDamage(
                entity,
                damageSource
        );
    }
}