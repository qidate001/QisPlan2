package com.qidate.qisplan2.ghost.module.host;
import java.util.List;
import com.qidate.qisplan2.network.ghostdomain.GhostDomainNetwork;
import com.qidate.qisplan2.ghost.module.composition.GhostAreaEffectRef;
import com.qidate.qisplan2.ghost.module.composition.GhostAreaComposition;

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
        return entry!=null && GhostModuleCombatState.available(entry) && host.suppression(module).canRunRules();
    }
    /** 效果变化才增量同步；压制或移除子模块后及时撤下附着表现。 */
    private List<GhostAreaEffectRef> sentEffects;
    @Override public List<GhostAreaEffectRef> areaEffects(){
        return GhostAreaComposition.effects(host,module);
    }
    private int elapsed;
    private int automationTicks;
    private GhostDomainSettings settings=GhostDomainSettings.DEFAULT;
    private CompoundTag settingsTag;
    /** 管理器同样校验模块成长上限，命令不能绕过能力入口限制。 */
    @Override public int maxGrade(){return ModuleGhostDomains.maxGrade(host,module);}
    /** 默认等级不受成长门槛或强度降低影响。 */
    @Override public int minGrade(){return definition.minGrade();}
    /** 分层是模块声明的能力，等级高并不意味着拥有多个独立层。 */
    @Override public boolean supportsLayering() { return definition.layered(); }
    /** 配置只在变化时重新解码，边界检查不会为每个实体反复解析完整配置。 */
    private GhostDomainSettings settings() {
        var next=((GhostModuleCustomDataModifier)host).getModuleCustomData(module).getCompound(GhostDomainSettings.KEY);
        if(!next.equals(settingsTag)){settingsTag=next.copy();settings=GhostDomainSettings.read(((GhostModuleCustomDataModifier)host).getModuleCustomData(module), definition.defaultSettings());}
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
        var allowed=definition.domainPanel().automations();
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
        this.host=host;this.module=module;this.definition=definition;
    }
    /** 只匹配同一实际宿主上的模块实例。 */
    public boolean belongsTo(GhostModuleHost other) { return ModuleGhostDomains.same(host,other); }
    /** 统一检查载体和能力状态；方块来源不依赖实体 UUID 存在。 */
    @Override public boolean sourcePresent(ServerLevel level,GhostDomain domain) {
        return ModuleGhostDomains.level(host)==level && ModuleGhostDomains.enabled(host,module);
    }
    /** 位置由宿主世界端口解释。 */
    @Override public Vec3 sourcePosition(ServerLevel level,GhostDomain domain) { return host.moduleWorld(module).position(); }
    /** 接触时间按 tick 采样；周期性曝光由模块声明的间隔控制。 */
    @Override public int getTickInterval() { return 1; }
    /** 对有效覆盖集合发出接触、看见及周期曝光，能力仍经过模块执行器。 */
    @Override public void onTick(ServerLevel level,GhostDomain domain,Set<Entity> entities) {
        if (!sourcePresent(level,domain)) { clearSuppression(domain); return; }
        var currentEffects=areaEffects();
        if(!currentEffects.equals(sentEffects)){sentEffects=currentEffects;GhostDomainNetwork.sendUpdate(level,domain,false);}
        updateSuppression(level,domain,entities);
        if(!sourcePresent(level,domain))return;
        automate(level,domain,entities);
        if(!sourcePresent(level,domain))return;
        GhostAreaComposition.tick(host,module,level,domain,entities);
        if(!sourcePresent(level,domain))return;
        var source=GhostEnvironmentAdapters.bearer(host);
        boolean exposure=definition.exposureInterval()>0 && ++elapsed>=definition.exposureInterval();
        if(exposure) elapsed=0;
        for(var entity : List.copyOf(entities)) {
            if(!(entity instanceof LivingEntity target) || !target.isAlive()) continue;
            if(!sourcePresent(level,domain)) break;

            double weight=GhostDomainManager.get(level).influence(domain,target);
            if(weight<=0)continue;
            var process=GhostProcesses.dispatch(level.getServer(),new GhostProcess(target.getUUID(),GhostProcess.Stage.DOMAIN,
                    definition.form().representation(),Math.max(0,domain.getStrength()*weight),""));
            if(process.blocked())continue;
            final boolean exposeNow=exposure;
            GhostDomainInfluenceScope.run(weight,()->{
            if(!sourcePresent(level,domain))return;
            if(target != source) {
                if(definition.touch()) GhostContactEvents.sample(host, target);
                if(!sourcePresent(level,domain))return;
                if(definition.sight()) {
                    GhostModuleRuntime.dispatch(host,new TargetSeenEvent(target));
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
                var event=new GhostDomainExposureEvent(domain.getId(),target,domain.getStrength());
                if(componentRulesAvailable(level,domain))definition.program().dispatch(event,new GhostDomainAbilityContext(domain.getId(),target,domain.getLayer(),domain.getStrength()*weight,event,host.moduleWorld(module),ruleState(target)));
                if(!sourcePresent(level,domain))return;
                GhostModuleRuntime.dispatch(host,event);
            }
            // 鬼雨曝光可能反噬来源并触发死亡清理；此处不能再构造旧模块的规则上下文。
            if(!sourcePresent(level,domain))return;
            var tick=new ModuleTickEvent();
            if(componentRulesAvailable(level,domain))definition.program().dispatch(tick,new GhostDomainAbilityContext(domain.getId(),target,domain.getLayer(),domain.getStrength()*weight,tick,host.moduleWorld(module),ruleState(target)));
            });
        }
        if(!sourcePresent(level,domain))clearSuppression(domain);
    }
    /** 对无生命实体形体的宿主提供同一个声明查询，不执行任何来源能力。 */
    public GhostSuppression suppressionAt(GhostDomain domain,double weight){
        return definition.suppression().offer(domain.getLayer(),domain.getStrength()*weight);
    }
    /** 利用管理器已算好的有效覆盖集合维护关系，离开、遮断、等级变化都会撤销旧来源。 */
    private void updateSuppression(ServerLevel level,GhostDomain domain,Set<Entity> entities){
        var current=new HashSet<LivingEntity>();
        var source=GhostEnvironmentAdapters.bearer(host);
        for(var entity:entities)if(entity instanceof LivingEntity target && target!=source && target.isAlive()){
            double weight=GhostDomainManager.get(level).influence(domain,target);
            var offer=definition.suppression().offer(domain.getLayer(),domain.getStrength()*weight);
            if(offer!=null){current.add(target);GhostPersistentSuppression.put(target,domain.getId(),offer,
                    new GhostSuppressionLedger.Source("domain",module,GhostConflictDiagnostics.describe(host)));}
        }
        for(var target:suppressed)if(!current.contains(target))GhostPersistentSuppression.remove(target,domain.getId());
        suppressed.clear();suppressed.addAll(current);
    }
    /** 鬼域关闭时立即解除来源关系，不等待目标下一次 tick。 */
    private void clearSuppression(GhostDomain domain){for(var target:suppressed)GhostPersistentSuppression.remove(target,domain.getId());suppressed.clear();}
    /** 世界管理器移除鬼域时同步撤销快速索引。 */
    @Override public void onRemove(ServerLevel level,GhostDomain domain) { clearSuppression(domain); ModuleGhostDomains.forget(host,module,domain); }
    /** 通用层数变化写回模块，以便转移、跨维度与读档重建。 */
    @Override public void onDomainLayerChanged(ServerLevel level,GhostDomain domain) { ModuleGhostDomains.saveLayer(host,module,domain.getLayer()); }
    /** 视觉与传送开关来自声明，层数运算保留框架默认实现。 */
    @Override public boolean hasEntityVision(ServerLevel level,GhostDomain domain) { return definition.entityVision(); }
    /** 是否允许框架化虹，不在这里实现某个厉鬼的技能。 */
    @Override public boolean canTeleport(ServerLevel level,GhostDomain domain,ServerPlayer player) { return definition.teleport(); }
}
