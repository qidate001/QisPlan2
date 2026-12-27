package com.qidate.qisplan2.ghost.module.host;
import java.util.List;
import com.qidate.qisplan2.ghost.module.composition.GhostComponentDomains;
import com.qidate.qisplan2.ghost.layer.GhostLayerHandler;
import com.qidate.qisplan2.network.ghostdomain.GhostDomainNetwork;
import com.qidate.qisplan2.ghost.module.composition.GhostAreaEffectRef;
import com.qidate.qisplan2.ghost.module.composition.GhostModuleComposition;
import com.qidate.qisplan2.ghost.module.composition.GhostCompositionView;
import java.nio.charset.StandardCharsets;

import com.qidate.qisplan2.ghost.module.component.GhostComponentState;
import com.qidate.qisplan2.ghost.module.process.GhostProcess;
import com.qidate.qisplan2.ghost.module.process.GhostProcesses;

import com.qidate.qisplan2.ghost.module.suppression.GhostSuppression;
import com.qidate.qisplan2.ghost.module.suppression.GhostSuppressionLedger;

import com.qidate.qisplan2.ghost.module.domain.GhostDomainAbilityContext;

import com.qidate.qisplan2.ghost.domain.*;
import com.qidate.qisplan2.ghost.module.*;
import com.qidate.qisplan2.ghost.module.domain.GhostDomainDefinition;
import com.qidate.qisplan2.ghost.module.domain.GhostDomainSettings;
import com.qidate.qisplan2.ghost.module.ability.GhostAbilityContext;
import com.qidate.qisplan2.ghost.module.ability.GhostAbilityExecutor;
import com.qidate.qisplan2.ghost.module.ability.GhostTargetParameters;
import com.qidate.qisplan2.ghost.module.event.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import java.util.*;
import net.minecraft.world.entity.player.Player;
import com.qidate.qisplan2.ghost.module.host.player.PlayerGhostModuleHost;

/** 将有效覆盖转换成事实。此桥接器不决定伤害、袭击或某只厉鬼的规则。 */
public final class ModuleGhostDomainBehavior implements GhostDomainBehavior {
    private final GhostModuleHost host;
    private final ResourceLocation module;
    private final GhostDomainDefinition definition;
    private final GhostDomainDefinition geometry;
    /** 主桥接器维护共享空间；组成桥接器运行各自声明，状态统一存于主模块。 */
    private final boolean composed;
    private final Map<ResourceLocation,ModuleGhostDomainBehavior> components=new LinkedHashMap<>();
    /** 子组件压制关系独立寻址，不能互相撤销。 */
    private UUID relationId(GhostDomain domain){
        return host instanceof GhostCompositionView child
                ? UUID.nameUUIDFromBytes((domain.getId()+":"+child.componentId()).getBytes(StandardCharsets.UTF_8)):domain.getId();
    }
    /** 组件增删时才创建或释放桥接器，不重置持续规则的运行状态。 */
    private void refreshComponents(GhostDomain domain){
        if(!composed)return;
        var live=new HashSet<ResourceLocation>();
        for(var child:GhostModuleComposition.components(host,module)){
            var entry=child.entry();var type=entry==null?null:GhostModuleRegistry.get(entry.id());
            if(type==null||type.domainDefinition(entry).isEmpty())continue;
            live.add(child.componentId());components.computeIfAbsent(child.componentId(),p->new ModuleGhostDomainBehavior(child,entry.id(),type.domainDefinition().orElseThrow(),false));
        }
        components.entrySet().removeIf(e->{if(live.contains(e.getKey()))return false;e.getValue().clearSuppression(domain);return true;});
    }
    /** 共享语义进入平铺的声明合集，周期事实仍只进入声明它的组件。 */
    private GhostModuleHost semanticHost(){return host instanceof GhostCompositionView child?child.parent():host;}
    private final Set<LivingEntity> suppressed = new HashSet<>();
    /** 当前鬼域组件按目标隔离规则阶段，存储由模块数据适配器处理。 */
    private GhostComponentState ruleState(LivingEntity target) {
        return ruleState(target.getUUID());
    }
    /** 状态端口可能跨回调存活；来源移除后读空、拒绝写入，不重建已消失的模块。 */
    GhostComponentState ruleState(UUID target) {
        String key=target.toString();
        return new GhostComponentState(
                () -> host.hasModule(module)
                        ? new GhostModuleContext(host,module).getCustomData().getCompound("domainRuleStates").getCompound(key)
                        : new CompoundTag(),
                state -> {
                    if(!host.hasModule(module))return;
                    var context=new GhostModuleContext(host,module);
                    var data=context.getCustomData();var targets=data.getCompound("domainRuleStates");
                    targets.put(key,state);data.put("domainRuleStates",targets);context.setCustomData(data);
                });
    }
    /** 每个同步回调都可能关闭鬼域、杀死来源或转移模块，不能沿用 tick 开始时的许可。 */
    private boolean componentRulesAvailable(ServerLevel level,GhostDomain domain) {
        if(!sourcePresent(level,domain))return false;
        var entry=host.getModules().stream().filter(e->e.id().equals(module)).findFirst().orElse(null);
        return entry!=null && GhostModuleCombatState.available(entry) && host.suppression(module).canRunRules()
                && GhostRuleControl.active(host,module);
    }
    /** 效果变化才增量同步；主模块压制或移除后及时撤下附着表现。 */
    private List<GhostAreaEffectRef> sentEffects;
    @Override public List<GhostAreaEffectRef> areaEffects(){
        var result=new ArrayList<GhostAreaEffectRef>();
        var own=GhostModuleRegistry.get(module);
        if(own!=null&&GhostModuleComposition.declaredDomain(GhostComponentDomains.root(host,module),module).isPresent())result.add(effectRef(module));
        if(composed)for(var child:GhostModuleComposition.components(host,module)){
            var entry=child.entry();var type=entry==null?null:GhostModuleRegistry.get(entry.id());
            if(type!=null&&type.domainDefinition(entry).isPresent()&&child.carriesModule(entry.id())
                    && ModuleGhostDomains.permitsDomain(child,entry.id()))result.add(effectRef(entry.id()));
        }
        return result.stream().distinct().toList();
    }
    /** 按组成当前等级同步显示范围，分层鬼域使用其可达层数。 */
    private GhostAreaEffectRef effectRef(ResourceLocation id){
        var type=GhostModuleRegistry.get(id);
        int limit=geometry.layered() && type!=null && type.domainDefinition().isPresent()
                ?Math.min(10,GhostComponentDomains.priority(host,GhostComponentDomains.root(host,module),id)):10;
        return new GhostAreaEffectRef(id,limit);
    }
    /** 同一门槛用于规则、常态压制和语义事实，避免只隐藏火焰而仍然造成压制。 */
    private int layerLimit(GhostDomain domain){
        if(!domain.getBehavior().supportsLayering())return 10;
        return GhostComponentDomains.coverage(host,module);
    }
    private int visualCursor;
    private int elapsed;
    private int automationTicks;
    private GhostDomainSettings settings=GhostDomainSettings.DEFAULT;
    private CompoundTag settingsTag;
    /** 分层是模块声明的能力，等级高并不意味着拥有多个独立层。 */
    @Override public boolean supportsLayering() { return geometry.layered(); }
    /** 配置只在变化时重新解码，边界检查不会为每个实体反复解析完整配置。 */
    private GhostDomainSettings settings() {
        var entry=host.getModules().stream().filter(e->e.id().equals(module)).findFirst().orElse(null);
        var selected=entry==null?new CompoundTag():entry.customDataKeys(GhostDomainSettings.KEY);
        var next=selected.getCompound(GhostDomainSettings.KEY);
        if(!next.equals(settingsTag)){settingsTag=next;settings=GhostDomainSettings.read(selected, geometry.defaultSettings());}
        return settings;
    }
    /** 来源自身不受自己鬼域的进出限制，其余实体由配置分类判断。 */
    @Override public boolean permitsCrossing(ServerLevel level,GhostDomain domain,Entity target,boolean entering) {
        if(target==GhostEnvironmentAdapters.bearer(host))return true;
        var process=GhostProcesses.dispatch(level.getServer(),new GhostProcess(target.getUUID(),GhostProcess.Stage.DOMAIN,
                definition.form().representation(),Math.max(1,domain.getStrength()),""));
        if(process.blocked())return true;
        var facts=GhostDomainTargetFacts.of(target);var access=entering?settings().enter():settings().leave();
        return access.allows(facts.group(),facts.name(),facts.type());
    }
    /** 每秒执行一次自动化；按列表顺序第一条匹配规则生效，避免多个分层规则反复争抢目标。 */
    private void automate(ServerLevel level, GhostDomain domain, Set<Entity> entities) {
        if(++automationTicks<20)return;automationTicks=0;
        var rules=settings().rules();if(rules.isEmpty())return;
        var definition=GhostModuleRegistry.get(module);if(definition==null)return;
        var allowed=(composed?GhostModuleComposition.panel(host,definition):definition.domainPanel()).automations();
        for(Entity entity:entities){
            if(!(entity instanceof LivingEntity target) || !target.isAlive() || target==GhostEnvironmentAdapters.bearer(host))continue;
            var facts=GhostDomainTargetFacts.of(target);
            for(var rule:rules){
                if(!rule.enabled() || allowed.stream().noneMatch(a->a.ability().equals(rule.ability()))
                        || !GhostDomainSettings.matches(rule.targets(),facts.group(),facts.name(),facts.type(),true))continue;
                if(!host.hasModule(module))return;
                GhostDomainInfluenceScope.run(GhostDomainManager.get(level).influence(domain,target), () ->
                        GhostAbilityExecutor.tryExecuteWithResult(new GhostAbilityContext(host,module,rule.ability(),
                        GhostAbilityContext.Source.CONTINUATION,null,()->{},new GhostTargetParameters(target))));
                break;
            }
        }
    }
    /** 每个鬼域拥有独立曝光周期；接触时间由宿主共享采样器统一维护。 */
    public ModuleGhostDomainBehavior(GhostModuleHost host, ResourceLocation module, GhostDomainDefinition definition) {
        this(host,module,definition,true);
    }
    /** 创建同一空间内的独立组件运行上下文。 */
    private ModuleGhostDomainBehavior(GhostModuleHost host,ResourceLocation module,GhostDomainDefinition definition,boolean composed){
        this.host=host;this.module=module;this.geometry=definition;
        this.definition=GhostModuleComposition.declaredDomain(GhostComponentDomains.root(host,module),module).orElse(definition);
        this.composed=composed;
    }
    /** 共享几何来源被拆出时重建空间；普通组件状态变化不重建鬼域。 */
    public boolean sameGeometry(GhostDomainDefinition other){
        return geometry!=null&&other!=null&&geometry.radius()==other.radius()&&geometry.shape().equals(other.shape())
                &&geometry.layered()==other.layered()
                &&geometry.defaultSettings().equals(other.defaultSettings());
    }
    /** 只匹配同一实际宿主上的模块实例。 */
    public boolean belongsTo(GhostModuleHost other) { return ModuleGhostDomains.same(host,other); }
    /** 统一检查载体和能力状态；方块来源不依赖实体 UUID 存在。 */
    @Override public boolean sourcePresent(ServerLevel level,GhostDomain domain) {
        // enabled 已检查主实例的承载、压制和暴露。组成只需另行确认仍在清单内。
        return ModuleGhostDomains.level(host)==level && (!(host instanceof GhostCompositionView)||host.hasModule(module))
                && ModuleGhostDomains.enabled(host,module);
    }
    /** 位置由宿主世界端口解释。 */
    @Override public Vec3 sourcePosition(ServerLevel level,GhostDomain domain) { return host.moduleWorld(module).position(); }
    /** 接触时间按 tick 采样；周期性曝光由模块声明的间隔控制。 */
    @Override public int getTickInterval() { return 1; }
    /** 对有效覆盖集合发出接触、看见及周期曝光，能力仍经过模块执行器。 */
    @Override public void onTick(ServerLevel level,GhostDomain domain,Set<Entity> entities) {
        if (!sourcePresent(level,domain)) { clearSuppression(domain); return; }
        refreshComponents(domain);
        if(composed){
            var currentEffects=areaEffects();
            if(!currentEffects.equals(sentEffects)){sentEffects=currentEffects;GhostDomainNetwork.sendUpdate(level,domain,false);}
        }
        var own=GhostModuleRegistry.get(module);
        if(own!=null&&GhostModuleComposition.declaredDomain(GhostComponentDomains.root(host,module),module).isPresent())tickComponent(level,domain,entities);
        else if(composed)automate(level,domain,entities);
        if(composed)for(var component:List.copyOf(components.values())){
            if(!sourcePresent(level,domain))break;
            component.onTick(level,domain,entities);
        }
        if(!sourcePresent(level,domain))clearSuppression(domain);
        else if(composed)visualCursor=GhostDomainTargetVisuals.emit(level,domain,entities,visualCursor);
    }
    /** 先查订阅索引，再检查真实宿主上的所有平铺组成，保留跨模块触碰联动。 */
    private boolean hasContactListener(){
        var listeners=GhostEventSubscriptions.subscribers(TouchEvent.class);
        for(var part:GhostModuleComposition.hosts(semanticHost()))
            for(var entry:part.getModules())
                for(var delivery:listeners)if(delivery.module().getId().equals(entry.id()))return true;
        return false;
    }
    /** 每个声明保持自己的曝光间隔、规则状态与媒介。 */
    private void tickComponent(ServerLevel level,GhostDomain domain,Set<Entity> entities){
        updateSuppression(level,domain,entities);
        if(!sourcePresent(level,domain))return;
        if(composed)automate(level,domain,entities);
        if(!sourcePresent(level,domain))return;
        var source=GhostEnvironmentAdapters.bearer(host);
        boolean exposure=definition.exposureInterval()>0 && ++elapsed>=definition.exposureInterval();
        if(exposure) elapsed=0;
        boolean touch=definition.touch()&&hasContactListener();
        boolean ticks=definition.program().accepts(ModuleTickEvent.class);
        // 压制和自动化已经维护完毕。没有后续消费者时省去整轮实体快照与逐目标许可查询。
        if(!touch&&!definition.sight()&&!exposure&&!ticks&&!GhostProcesses.hasInterceptors(level.getServer()))return;
        int limit=layerLimit(domain);
        double componentStrength=GhostComponentDomains.domainStrength(host,module);
        int componentGrade=GhostComponentDomains.grade(host,module);
        for(var entity : List.copyOf(entities)) {
            if(!(entity instanceof LivingEntity target) || !target.isAlive() || Math.max(1,GhostLayerHandler.getLayer(target))>limit) continue;
            if(!sourcePresent(level,domain)) break;

            double weight=GhostDomainManager.get(level).influence(domain,target);
            if(weight<=0)continue;
            var process=GhostProcesses.dispatch(level.getServer(),new GhostProcess(target.getUUID(),GhostProcess.Stage.DOMAIN,
                    definition.form().representation(),Math.max(0,componentStrength*weight),""));
            if(process.blocked())continue;
            final boolean exposeNow=exposure;
            GhostDomainInfluenceScope.run(weight,()->{
            if(!sourcePresent(level,domain))return;
            if(target != source) {
                if(touch){
                    GhostContactEvents.sample(semanticHost(), target);
                    if(!sourcePresent(level,domain))return;
                }
                if(definition.sight()) {
                    GhostModuleRuntime.dispatch(semanticHost(),new TargetSeenEvent(target));
                    if(!sourcePresent(level,domain))return;
                    // “我看见目标”也意味着目标“被我看见”；沿用已有感知语义，不能反转为我被看见。
                    if(source != null) {
                        GhostModuleHost targetHost=target instanceof Player player ? new PlayerGhostModuleHost(player)
                                : target instanceof GhostModuleHost modules ? modules : null;
                        if(targetHost!=null)GhostModuleRuntime.dispatch(targetHost, new SourceSeenEvent(source));
                    }
                }
            }
            if(!sourcePresent(level,domain))return;
            if(exposeNow) {
                var event=new GhostDomainExposureEvent(domain.getId(),target,componentStrength);
                if(definition.program().accepts(GhostDomainExposureEvent.class)&&componentRulesAvailable(level,domain))definition.program().dispatch(event,new GhostDomainAbilityContext(domain.getId(),target,componentGrade,componentStrength*weight,event,host.moduleWorld(module),ruleState(target)));
                if(!sourcePresent(level,domain))return;
                GhostModuleRuntime.dispatchLocal(host,event);
            }
            // 鬼雨曝光可能反噬来源并触发死亡清理；此处不能再构造旧模块的规则上下文。
            if(!ticks||!sourcePresent(level,domain))return;
            var tick=new ModuleTickEvent();
            if(componentRulesAvailable(level,domain))definition.program().dispatch(tick,new GhostDomainAbilityContext(domain.getId(),target,componentGrade,componentStrength*weight,tick,host.moduleWorld(module),ruleState(target)));
            });
        }
        if(!sourcePresent(level,domain))clearSuppression(domain);
    }
    /** 对无生命实体形体的宿主提供同一个声明查询，不执行任何来源能力。 */
    public GhostSuppression suppressionAt(GhostDomain domain,double weight){return suppressionAt(domain,weight,1);}
    /** 无生命载体默认位于外层；有层数的载体可以显式查询同一套压制声明。 */
    public GhostSuppression suppressionAt(GhostDomain domain,double weight,int layer){
        refreshComponents(domain);
        var own=GhostModuleRegistry.get(module);
        GhostSuppression strongest=own!=null&&GhostModuleComposition.declaredDomain(GhostComponentDomains.root(host,module),module).isPresent()&&Math.max(1,layer)<=layerLimit(domain)?definition.suppression().offer(GhostComponentDomains.grade(host,module),GhostComponentDomains.domainStrength(host,module)*weight):null;
        if(composed)for(var component:components.values()){
            // 此查询可能来自另一个静态宿主的压制判定，不能再次递归查询来源环境压制。
            if(!component.host.hasModule(component.module)||!component.host.carriesModule(component.module))continue;
            var offer=component.suppressionAt(domain,weight,layer);
            if(offer!=null&&(strongest==null||offer.kind()==GhostSuppression.Kind.ABSOLUTE
                    ||(strongest.kind()!=GhostSuppression.Kind.ABSOLUTE&&offer.strength()>strongest.strength())))strongest=offer;
        }
        return strongest;
    }
    /** 只读当前已建立的压制关系，区分组成，不重复遍历覆盖目标或执行裁决。 */
    public record AuraSnapshot(int targets, double aimedPressure) {}
    public AuraSnapshot auraSnapshot(GhostDomain domain, ResourceLocation id, LivingEntity aimed) {
        var part = module.equals(id) ? this : components.get(id);
        if (part == null) return new AuraSnapshot(0, 0);
        var relation = aimed != null && part.suppressed.contains(aimed)
                ? GhostPersistentSuppression.relations(aimed).get(part.relationId(domain)) : null;
        return new AuraSnapshot(part.suppressed.size(), relation == null ? 0 : relation.suppression().strength());
    }

    /** 利用管理器已算好的有效覆盖集合维护关系，离开、遮断、等级变化都会撤销旧来源。 */
    private void updateSuppression(ServerLevel level,GhostDomain domain,Set<Entity> entities){
        var current=new HashSet<LivingEntity>();
        var source=GhostEnvironmentAdapters.bearer(host);
        int limit=layerLimit(domain);
        double componentStrength=GhostComponentDomains.domainStrength(host,module);
        int componentGrade=GhostComponentDomains.grade(host,module);
        var aura=definition.suppression();
        if(componentGrade<aura.minimumGrade()||aura.multiplier()==0||componentStrength<=0){
            if(!suppressed.isEmpty()){
                var key=relationId(domain);
                for(var target:suppressed)GhostPersistentSuppression.remove(target,key);
                suppressed.clear();
            }
            return;
        }
        var relation=relationId(domain);
        var owner=new GhostSuppressionLedger.Source("domain",host instanceof GhostCompositionView view?view.rootId():module,GhostConflictDiagnostics.describe(host));
        for(var entity:entities)if(entity instanceof LivingEntity target && target!=source && target.isAlive() && Math.max(1,GhostLayerHandler.getLayer(target))<=limit){
            double weight=GhostDomainManager.get(level).influence(domain,target);
            var offer=definition.suppression().offer(componentGrade,componentStrength*weight);
            if(offer!=null && GhostPersistentSuppression.put(target,relation,offer,owner))current.add(target);
        }
        for(var target:suppressed)if(!current.contains(target))GhostPersistentSuppression.remove(target,relationId(domain));
        suppressed.clear();suppressed.addAll(current);
    }
    /** 鬼域关闭时立即解除来源关系，不等待目标下一次 tick。 */
    private void clearSuppression(GhostDomain domain){for(var target:suppressed)GhostPersistentSuppression.remove(target,relationId(domain));suppressed.clear();for(var component:components.values())component.clearSuppression(domain);}
    /** 世界管理器移除鬼域时同步撤销快速索引。 */
    @Override public void onRemove(ServerLevel level,GhostDomain domain) {
        clearSuppression(domain);
        if (domain.getBaseRadius() > 0 && domain.getRadius() == 0 && ModuleGhostDomains.current(host,module) == domain)
            ModuleGhostDomains.resetCrushed(host, module);
        ModuleGhostDomains.forget(host,module,domain);
    }
    /** 视觉与传送开关来自声明，层数运算保留框架默认实现。 */
    @Override public boolean hasEntityVision(ServerLevel level,GhostDomain domain) { return GhostModuleComposition.domain(host,module).map(GhostDomainDefinition::entityVision).orElse(false); }
    /** 是否允许框架化虹，不在这里实现某个厉鬼的技能。 */
    @Override public boolean canTeleport(ServerLevel level,GhostDomain domain,ServerPlayer player) { return GhostModuleComposition.domain(host,module).map(GhostDomainDefinition::teleport).orElse(false); }
}
