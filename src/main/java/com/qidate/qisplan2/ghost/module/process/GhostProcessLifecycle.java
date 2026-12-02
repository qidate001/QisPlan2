package com.qidate.qisplan2.ghost.module.process;

import com.qidate.qisplan2.QisPlan2;
import com.qidate.qisplan2.ghost.module.ability.flow.GhostAbilityActions;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;

/** 只清理服务器级临时过程索引，不另建死亡或诅咒生命周期。 */
@EventBusSubscriber(modid=QisPlan2.MODID)
public final class GhostProcessLifecycle {
    private GhostProcessLifecycle(){}
    @SubscribeEvent public static void stopped(ServerStoppedEvent event){try{GhostAbilityActions.clear(event.getServer());}finally{GhostProcesses.clear();}}
}
