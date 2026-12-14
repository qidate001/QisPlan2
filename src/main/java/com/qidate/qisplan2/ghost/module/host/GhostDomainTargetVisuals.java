package com.qidate.qisplan2.ghost.module.host;

import com.qidate.qisplan2.ghost.domain.particle.DomainFlameOptions;
import com.qidate.qisplan2.ghost.domain.GhostDomain;
import com.qidate.qisplan2.ghost.domain.GhostDomainManager;
import com.qidate.qisplan2.ghost.module.GhostModuleHost;
import com.qidate.qisplan2.ghost.module.domain.GhostDomainAtmosphere;
import com.qidate.qisplan2.ghost.module.domain.GhostDomainFlames;
import com.qidate.qisplan2.ghost.module.domain.GhostDomainPalette;
import com.qidate.qisplan2.ghost.module.host.item.GhostItemData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import org.joml.Vector3f;
import java.util.Set;
import java.util.HashMap;
import com.qidate.qisplan2.ghost.layer.GhostLayerHandler;
import java.util.WeakHashMap;

/** 将目标外观声明映射到物理载体；不包含任何具体厉鬼的判断。 */
public final class GhostDomainTargetVisuals {
    private GhostDomainTargetVisuals() {}
    private static final WeakHashMap<ServerLevel,Budget> BUDGETS=new WeakHashMap<>();
    private static final class Budget {long tick=Long.MIN_VALUE;int remaining;}
    /** 实体、驾驭者及其携带物分别检查承载；携带不等同于身体驾驭。 */
    private static boolean carries(Entity target){
        if(target instanceof LivingEntity living)
            return GhostLivingHosts.collect(living).stream().anyMatch(GhostDomainTargetVisuals::carries);
        if(target instanceof ItemEntity item)return !GhostItemData.getModules(item.getItem()).isEmpty();
        return target instanceof GhostModuleHost host && carries(host);
    }
    private static boolean carries(GhostModuleHost host){return host.getModules().stream().anyMatch(e->host.carriesModule(e.id()));}
    /**
     * 使用已算好的空间覆盖集合，十 tick 一次并错开各域；不会遍历世界实体。
     * 每域最多二十四个目标、每维度每 tick 最多一百九十二颗粒子。
     * 轮转下标避免大量目标时永远只显示集合开头；原版发送器另有观察距离裁剪。
     */
    public static int emit(ServerLevel level,GhostDomain domain,Set<Entity> covered,int cursor){
        long tick=level.getGameTime();
        if(Math.floorMod(tick+domain.getId().hashCode(),10)!=0 || covered.isEmpty())return cursor;
        var refs=domain.getBehavior().areaEffects();
        if(refs.stream().flatMap(ref->ref.effects().stream()).noneMatch(e->e instanceof GhostDomainFlames fire && fire.intensity()>0))return cursor;
        var optionsByLayer=new HashMap<Integer,DomainFlameOptions>();
        for(int layer=1;layer<=10;layer++) {
            final int selected=layer;
            var effects=refs.stream().flatMap(ref->ref.effectsAt(selected).stream()).distinct().toList();
            if(effects.stream().noneMatch(e->e instanceof GhostDomainFlames fire && fire.intensity()>0))continue;
            var color=GhostDomainPalette.mix(effects.stream().filter(GhostDomainAtmosphere.class::isInstance).map(GhostDomainAtmosphere.class::cast).toList());
            optionsByLayer.put(layer,new DomainFlameOptions(new Vector3f(color.red(),color.green(),color.blue())));
        }
        var budget=BUDGETS.computeIfAbsent(level,k->new Budget());
        if(budget.tick!=tick){budget.tick=tick;budget.remaining=192;}
        var targets=covered.toArray(Entity[]::new);int start=Math.floorMod(cursor,targets.length),visited=0,shown=0;
        while(visited<targets.length && shown<24 && budget.remaining>=8){
            var target=targets[(start+visited++)%targets.length];
            if(!target.isAlive() || target.getUUID().equals(domain.getSourceUUID()) || !carries(target)
                    || GhostDomainManager.get(level).influence(domain,target)<=0)continue;
            var options=optionsByLayer.get(Math.max(1,GhostLayerHandler.getLayer(target)));
            if(options==null)continue;
            for(var viewer:level.players())if(optionsByLayer.containsKey(Math.max(1,GhostLayerHandler.getLayer(viewer)))
                    && GhostLayerHandler.canSee(viewer,target))level.sendParticles(viewer,options,false,target.getX(),target.getY()+target.getBbHeight()*.4,target.getZ(),8,
                    target.getBbWidth()*.35,target.getBbHeight()*.3,target.getBbWidth()*.35,0);
            shown++;budget.remaining-=8;
        }
        return (start+visited)%targets.length;
    }
}
