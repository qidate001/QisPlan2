package com.qidate.qisplan2.ghost.domain.client;

import com.qidate.qisplan2.ghost.module.implementation.fire.GhostFireModuleDomain.GhostDomainFlames;
import com.qidate.qisplan2.ghost.domain.particle.DomainFlameOptions;
import com.qidate.qisplan2.ghost.isolation.client.ClientGhostIsolationManager;
import java.util.Objects;
import com.qidate.qisplan2.ghost.module.GhostModuleHost;
import com.qidate.qisplan2.ghost.module.host.block.GhostBlockHosts;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import org.joml.Vector3f;
import java.util.List;

/** 借用原版附近方块动画采样绘制静态宿主火焰，不增加世界或方块遍历。 */
public final class DomainBlockFlames {
    private DomainBlockFlames() {}
    private static ClientLevel lastLevel;
    private static long lastTick=Long.MIN_VALUE;
    private static int checked,emitted;
    private static List<ClientGhostDomain> domains=List.of();
    /** 每 tick 缓存一次可见火幕，每 tick 最多检查二百五十六个原版采样点、发射二十四颗粒子。 */
    public static void animate(ClientLevel level,BlockPos position) {
        if(level!=lastLevel || lastTick!=level.getGameTime()) {
            lastLevel=level;lastTick=level.getGameTime();checked=0;emitted=0;
            domains=ClientGhostDomainManager.getDomains().stream()
                    .filter(d->d.getDimension().equals(level.dimension().location()) && d.hasEffect(GhostDomainFlames.class)).toList();
        }
        if(domains.isEmpty() || emitted>=24 || checked++>=256)return;
        var state=level.getBlockState(position);
        if(!(state.getBlock() instanceof GhostModuleHost) && !state.hasBlockEntity())return;
        var host=GhostBlockHosts.find(level,position);
        if(host==null || host.getModules().stream().noneMatch(e->host.carriesModule(e.id())))return;
        for(var domain:domains) {
            if(!domain.hasEffect(GhostDomainFlames.class))continue;
            double x=position.getX()+.5,y=position.getY()+.5,z=position.getZ()+.5;
            if(!domain.contains(x,y,z) || !Objects.equals(domain.getSourceRegionUUID(),
                    ClientGhostIsolationManager.getRegionId(level.dimension().location(),x,y,z)))continue;
            var color=domain.palette();
            level.addParticle(new DomainFlameOptions(new Vector3f(color.red(),color.green(),color.blue()),-1),
                    x,y,z,0,0,0);
            emitted++;break;
        }
    }
    /** 断开世界立即释放缓存，不让静态表现对象滞留整个客户端世界。 */
    public static void clear(){lastLevel=null;lastTick=Long.MIN_VALUE;domains=List.of();checked=0;emitted=0;}
}
