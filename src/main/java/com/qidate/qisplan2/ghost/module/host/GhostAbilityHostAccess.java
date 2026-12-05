package com.qidate.qisplan2.ghost.module.host;
import com.qidate.qisplan2.ghost.module.composition.GhostChildModuleHost;

import com.qidate.qisplan2.ghost.module.GhostModuleHost;
import com.qidate.qisplan2.ghost.module.host.item.GhostItemModuleHost;
import net.minecraft.world.level.block.entity.BlockEntity;

/** 运行时宿主身份适配。临时玩家包装器不能绕过同一身体的占用。 */
public final class GhostAbilityHostAccess {
    private GhostAbilityHostAccess(){}
    /** 物品具有自己的宿主身份，不把持有者误当作驾驭者。 */
    public static Object owner(GhostModuleHost host){
        host=GhostChildModuleHost.physical(host);
        if(host instanceof GhostItemModuleHost item)return item.stack();
        var body=GhostEnvironmentAdapters.bearer(host);return body==null?host:body;
    }
    /** 调度器按服务器隔离，不跨存档推进。 */
    public static Object scope(GhostModuleHost host){var level=ModuleGhostDomains.level(host);return level==null?GhostChildModuleHost.physical(host):level.getServer();}
    /** 卸载、死亡或物品被清除后，未提交的行为取消。 */
    public static boolean alive(GhostModuleHost host){
        host=GhostChildModuleHost.physical(host);
        if(host instanceof BlockEntity block)return !block.isRemoved()&&block.getLevel()!=null&&block.getLevel().hasChunkAt(block.getBlockPos());
        if(host instanceof GhostItemModuleHost item&&item.stack().isEmpty())return false;
        var body=GhostEnvironmentAdapters.bearer(host);return body==null||body.isAlive()&&!body.isRemoved();
    }
}
