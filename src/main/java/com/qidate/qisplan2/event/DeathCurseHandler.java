package com.qidate.qisplan2.event;

import com.qidate.qisplan2.QisPlan2;
import com.qidate.qisplan2.death.SupernaturalEntity;
import com.qidate.qisplan2.ghost.module.*;
import com.qidate.qisplan2.ghost.module.event.MeleeHitEvent;
import com.qidate.qisplan2.ghost.module.composition.GhostModuleComponents;
import com.qidate.qisplan2.ghost.module.host.item.GhostItemModuleHost;
import com.qidate.qisplan2.ghost.module.host.player.PlayerGhostModuleHost;
import com.qidate.qisplan2.ghost.module.implementation.DeathCurseSwordModule;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import java.util.ArrayList;
import java.util.List;

/** 近战命中适配桥。只处理物理输入与旧普通伤害表现，诅咒算法完全交给模块。 */
@EventBusSubscriber(modid=QisPlan2.MODID)
public final class DeathCurseHandler {
    /** 事件处理器无需实例化。 */
    private DeathCurseHandler() {}
    /** 攻击入口和普通伤害处理必须使用同一份运行状态，取空的剑不再获得灵异命中资格。 */
    public static boolean active(GhostModuleHost host) {
        for (var entry : host.getModules()) {
            if (!entry.id().equals(DeathCurseSwordModule.ID) && !GhostModuleComponents.read(entry).contains(DeathCurseSwordModule.ID))
                continue;
            if (host.carriesModule(entry.id()) && GhostModuleCombatState.available(entry)) return true;
        }
        return false;
    }

    /** 过滤投射物、环境伤害及灵异伤害，防止十层袭击递归生成新的近战命中。 */
    @SubscribeEvent public static void onLivingDamage(LivingDamageEvent.Pre event) {
        if (event.getEntity().level().isClientSide() || !event.getEntity().isAlive()) return;
        var source=event.getSource();
        if (!(source.getEntity() instanceof LivingEntity attacker) || source.getDirectEntity()!=attacker) return;
        if (!source.is(DamageTypes.PLAYER_ATTACK) && !source.is(DamageTypes.MOB_ATTACK)
                && !source.is(DamageTypes.MOB_ATTACK_NO_AGGRO)) return;
        List<GhostModuleHost> hosts=new ArrayList<>();
        if (attacker instanceof Player player) hosts.add(new PlayerGhostModuleHost(player));
        else if (attacker instanceof GhostModuleHost modules) hosts.add(modules);
        var stack=attacker.getMainHandItem();
        if (!stack.isEmpty()) hosts.add(new GhostItemModuleHost(stack,attacker));
        boolean active = hosts.stream().anyMatch(DeathCurseHandler::active);
        if (active) event.setNewDamage(event.getEntity() instanceof SupernaturalEntity ? 0 : 1);
        GhostModuleRuntime.dispatch(hosts,new MeleeHitEvent(event.getEntity()));
    }
}
