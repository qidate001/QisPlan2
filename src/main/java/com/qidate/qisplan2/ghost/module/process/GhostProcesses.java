package com.qidate.qisplan2.ghost.module.process;
import com.qidate.qisplan2.ghost.module.composition.GhostModuleComposition;
import com.qidate.qisplan2.ghost.module.composition.GhostCompositionView;

import com.qidate.qisplan2.ghost.module.*;
import com.qidate.qisplan2.ghost.module.host.ModuleGhostDomains;
import com.qidate.qisplan2.ghost.module.host.item.GhostItemModuleHost;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.block.entity.BlockEntity;
import java.util.*;
import net.minecraft.resources.ResourceLocation;
import com.qidate.qisplan2.ghost.module.ability.flow.GhostAbilityTargetRouter;
import com.qidate.qisplan2.ghost.module.host.GhostAbilityHostAccess;

/** 按服务器、目标 UUID 和过程阶段订阅；分发不扫描世界或全部厉鬼。 */
public final class GhostProcesses {
    private record Key(UUID target,GhostProcess.Stage stage) {}
    private record Binding(GhostModuleHost host, ResourceLocation module,
                           GhostProcessInterceptor declaration,long seen) {}
    private static final Map<MinecraftServer,Map<Key,List<Binding>>> INDEX=new WeakHashMap<>();
    private record Subscription(Object owner,ResourceLocation module,GhostProcessInterceptor declaration) {}
    private record Lease(UUID target,Runnable close,long seen) {}
    private static final Map<MinecraftServer,Map<Subscription,Lease>> TARGETS=new WeakHashMap<>();
    private GhostProcesses(){}
    /** 世界关闭时释放索引，绑定引用不得把旧服务器留在内存中。 */
    public static void clear(){TARGETS.values().forEach(m->m.values().forEach(l->l.close.run()));TARGETS.clear();INDEX.clear();ACTIVE.remove();}
    /** 由宿主已有生命周期刷新；不创建全世界每 tick 实体遍历。 */
    public static void sync(GhostModuleHost host) {
        if(!(host instanceof GhostCompositionView))for(var component:GhostModuleComposition.hosts(host))if(component!=host)sync(component);
        var level=ModuleGhostDomains.level(host);if(level==null)return;
        var index=INDEX.computeIfAbsent(level.getServer(),ignored->new HashMap<>());
        long now=level.getServer().overworld().getGameTime();
        for(var entry:host.getModules()){
            var module=GhostModuleRegistry.get(entry.id());if(module==null)continue;
            var context=new GhostModuleContext(host,entry.id());
            for(var declaration:module.processInterceptors()){
                var target=declaration.target(context);if(target==null)continue;
                var subscriptions=TARGETS.computeIfAbsent(level.getServer(),s->new HashMap<>());
                var subscription=new Subscription(host instanceof GhostCompositionView?host:GhostAbilityHostAccess.owner(host),entry.id(),declaration);
                var previous=subscriptions.get(subscription);
                Runnable close;
                if(previous!=null&&previous.target.equals(target))close=previous.close;
                else {
                    if(previous!=null)previous.close.run();
                    close=GhostAbilityTargetRouter.subscribe(level.getServer(),target,event->{
                        var lease=subscriptions.get(subscription);
                        if(lease==null||level.getServer().overworld().getGameTime()-lease.seen>2
                                ||!host.carriesModule(entry.id())||!GhostAbilityHostAccess.alive(host))return;
                        var current=new GhostModuleContext(host,entry.id());
                        if(!event.target().identity().equals(declaration.target(current))
                                ||!current.progress().allows(host,entry.id()) ||!GhostModuleCombatState.available(current.getData())
                                ||!host.suppression(entry.id()).canUseAbility(host.controlsIntrinsicModules()))return;
                        declaration.affect(current,event);
                    });
                }
                subscriptions.put(subscription,new Lease(target,close,now));
                for(var stage:declaration.stages()){
                    var list=index.computeIfAbsent(new Key(target,stage),ignored->new ArrayList<>());
                    list.removeIf(binding->now-binding.seen()>2 || ((host instanceof GhostCompositionView || binding.host() instanceof GhostCompositionView ? binding.host().equals(host) : ModuleGhostDomains.same(binding.host(),host))&&binding.module().equals(entry.id()) && binding.declaration()==declaration));
                    list.add(new Binding(host,entry.id(),declaration,now));
                }
            }
        }
        if(now%200==0){var subscriptions=TARGETS.get(level.getServer());if(subscriptions!=null)
            subscriptions.entrySet().removeIf(e->{if(now-e.getValue().seen<=2)return false;e.getValue().close.run();return true;});}
        // 只清除失去刷新源的短租约，不执行能力，不重新判定世界几何。
        if(now%200==0)index.entrySet().removeIf(e->{e.getValue().removeIf(b->now-b.seen()>2);return e.getValue().isEmpty();});
    }
    /** 没有任何拦截器时，纯常态效果无需逐个目标构造过程事件。 */
    public static boolean hasInterceptors(MinecraftServer server){
        var index=INDEX.get(server);
        return index!=null&&!index.isEmpty();
    }

    /** 分发前复核来源存活、认证对象及压制状态，避免卸载或改认证留下旧保护。 */
    public static GhostProcess dispatch(MinecraftServer server,GhostProcess process){
        if(server==null || GhostAbilityTargetRouter.delivering(process.target()))return process;
        var index=INDEX.get(server);if(index==null)return process;
        var list=index.get(new Key(process.target(),process.stage()));if(list==null)return process;
        long now=server.overworld().getGameTime();
        for(var binding:List.copyOf(list)){
            if(process.blocked())break;
            var host=binding.host();
            if(now-binding.seen()>2 || !host.carriesModule(binding.module()))continue;
            if(host instanceof BlockEntity block && (block.isRemoved() || block.getLevel()==null || !block.getLevel().hasChunkAt(block.getBlockPos())))continue;
            if(host instanceof GhostItemModuleHost item && (item.stack().isEmpty() || item.carrier()==null || !item.carrier().isAlive()))continue;
            var context=new GhostModuleContext(host,binding.module());
            if(!process.target().equals(binding.declaration().target(context))
                    || !context.progress().allows(host,binding.module()) || !GhostModuleCombatState.available(context.getData()))continue;
            // 介入可能查询压制；阻止同一订阅在重入中再次消费自身力量。
            if(ACTIVE.get().contains(binding))continue;
            ACTIVE.get().add(binding);
            try {
                if(host.suppression(binding.module()).canUseAbility(host.controlsIntrinsicModules()))
                    binding.declaration().intercept(context,process);
            } finally {ACTIVE.get().remove(binding);}
        }
        return process;
    }
    private static final ThreadLocal<Set<Binding>> ACTIVE=ThreadLocal.withInitial(HashSet::new);
}
