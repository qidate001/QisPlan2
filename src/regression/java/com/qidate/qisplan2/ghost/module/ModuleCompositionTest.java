package com.qidate.qisplan2.ghost.module;
import com.qidate.qisplan2.ghost.module.implementation.eye.GhostEyeModule;
import com.qidate.qisplan2.ghost.module.implementation.mist.GhostMistModule;
import com.qidate.qisplan2.ghost.module.implementation.fire.GhostFireModule;
import com.qidate.qisplan2.ghost.module.implementation.fire.GhostFireModuleDomain.GhostDomainFlames;
import com.qidate.qisplan2.ghost.module.domain.GhostDomainDefinition;
import com.qidate.qisplan2.ghost.domain.shape.SphereDomainShape;
import com.qidate.qisplan2.ghost.domain.GhostDomain;
import com.qidate.qisplan2.ghost.domain.GhostDomainUpdateMode;
import net.minecraft.world.level.Level;
import com.qidate.qisplan2.ghost.module.implementation.umbrella.GhostUmbrellaModule;
import com.qidate.qisplan2.ghost.module.implementation.umbrella.GhostUmbrellaModuleDomain.GhostRainEffect;
import com.qidate.qisplan2.ghost.module.host.ModuleGhostDomainBehavior;
import com.qidate.qisplan2.ghost.module.host.ModuleGhostDomains;
import com.qidate.qisplan2.ghost.module.host.entity.GhostModuleGoals;

import com.qidate.qisplan2.ghost.module.ability.*;
import com.qidate.qisplan2.ghost.module.environment.GhostDomainAccess;
import com.qidate.qisplan2.ghost.module.environment.GhostWorldAccess;
import com.qidate.qisplan2.ghost.module.implementation.painting.GhostPaintingModule;
import com.qidate.qisplan2.ghost.module.influence.GhostInfluenceSession;
import com.qidate.qisplan2.ghost.module.ability.flow.*;
import com.qidate.qisplan2.ghost.module.composition.*;
import com.qidate.qisplan2.ghost.module.data.GhostModuleData;
import com.qidate.qisplan2.ghost.module.event.*;
import com.qidate.qisplan2.ghost.module.form.GhostPower;
import com.qidate.qisplan2.ghost.module.implementation.porcelain.GhostPorcelainModule;
import com.qidate.qisplan2.ghost.module.suppression.GhostSuppressionState;
import com.qidate.qisplan2.ghost.module.host.GhostAbilityHostAccess;
import net.minecraft.nbt.*;
import net.minecraft.resources.ResourceLocation;
import java.util.*;
import com.mojang.brigadier.CommandDispatcher;
import com.qidate.qisplan2.command.GhostCompositionCommands;
import net.minecraft.commands.Commands;
import net.minecraft.commands.CommandSourceStack;
import java.util.function.UnaryOperator;

/** 组合框架回归：使用无物理身份的测试宿主，不为任何具体厉鬼组合写规则。 */
public final class ModuleCompositionTest {
    private static final ResourceLocation PARENT=ResourceLocation.parse("qisplan2_test:composition_parent");
    private static final ResourceLocation CHILD=ResourceLocation.parse("qisplan2_test:composition_child");
    private static final ResourceLocation SKILL=ResourceLocation.parse("qisplan2_test:composition_action");
    private static int rules, effects, continuations;
    private static boolean medium=true;
    private record Fact() implements GhostEvent {}
    /** 可变数据宿主允许精确模拟拒绝删除和压制，不需要 Minecraft 世界。 */
    private static class Host implements GhostModuleDataModifier,GhostModuleCustomDataModifier {
        final Map<ResourceLocation,GhostModuleData.Entry> entries=new LinkedHashMap<>();
        GhostSuppressionState suppression=GhostSuppressionState.NONE;
        boolean rejectRemoval;
        double fraction=1;
        public double abilityStrengthFraction(ResourceLocation id) { return entries.containsKey(id)?fraction:1; }
        public List<GhostModuleData.Entry> getModules(){return List.copyOf(entries.values());}
        public boolean controlsIntrinsicModules(){return true;}
        public GhostSuppressionState suppression(ResourceLocation id){return suppression;}
        public boolean addModule(ResourceLocation id,double strength){return entries.putIfAbsent(id,new GhostModuleData.Entry(id,strength))==null;}
        public boolean removeModule(ResourceLocation id){return !rejectRemoval&&entries.remove(id)!=null;}
        private boolean change(ResourceLocation id,UnaryOperator<GhostModuleData.Entry> f){var e=entries.get(id);if(e==null)return false;entries.put(id,f.apply(e));return true;}
        public boolean setIntensity(ResourceLocation id,double value){return change(id,e->new GhostModuleData.Entry(id,value,e.revival(),e.sleeping(),e.deadlocked(),e.customData()));}
        public boolean setRevival(ResourceLocation id,double value){return change(id,e->new GhostModuleData.Entry(id,e.intensity(),value,e.sleeping(),e.deadlocked(),e.customData()));}
        public boolean setSleeping(ResourceLocation id,boolean value){return change(id,e->e.withSleeping(value));}
        public boolean setDeadlocked(ResourceLocation id,boolean value){return change(id,e->e.withDeadlocked(value));}
        public CompoundTag getModuleCustomData(ResourceLocation id){return entries.get(id).customData();}
        public boolean setModuleCustomData(ResourceLocation id,CompoundTag data){return change(id,e->e.withCustomData(data));}
    }
    private static void check(boolean value,String reason){if(!value)throw new AssertionError(reason);}
    /** 一条公开身体行为和一条私有能力；声明与真实模块走相同接口。 */
    private static GhostAbility ability(boolean visible){return new GhostAbility(){
        public ResourceLocation getId(){return visible?SKILL:SKILL.withPath("composition_private");}
        public boolean isPublicSkill(){return visible;}
        public List<GhostMedium> media(GhostAbilityContext c){return List.of(GhostMedium.of(SKILL,ignored->medium));}
        public boolean canExecute(GhostAbilityContext c){return true;}
        public GhostAbilityStimulation getStimulation(GhostAbilityContext c){return new GhostAbilityStimulation(2,GhostAbilityStimulation.Timing.ON_EFFECT_SUCCESS);}
        public GhostAbilityBehavior<GhostAbilityContext> behavior(){return new GhostAbilityBehavior<>(){
            public boolean occupiesBody(){return true;}
            public Step advance(GhostAbilityContext c,GhostAbilityFlow.Progress progress){return progress.ticks()<1?Step.RUNNING:Step.READY;}
        };}
        public List<GhostEffectTarget> targets(GhostAbilityContext c){return List.of(GhostAbilityFlow.LOCAL);}
        public boolean result(GhostAbilityContext c,GhostEffectTarget target,double intensity){effects++;c.getModuleContext().setCustomDouble("observed",c.getModuleContext().intensity());return true;}
    };}
    /** 连续融合已有组合只扩展平铺清单，鬼域、面板与视觉仍完整继承。 */
    private static void domainComposition() {
        layeredDomainComposition();
        for(var module:List.of(new GhostEyeModule(),new GhostUmbrellaModule()))
            if(GhostModuleRegistry.get(module.getId())==null)GhostModuleRegistry.register(module);
        var host=new Host();host.addModule(GhostUmbrellaModule.ID,50);host.addModule(GhostEyeModule.ID,100);
        check(GhostModuleComponents.fuse(host,GhostUmbrellaModule.ID,GhostEyeModule.ID),"domain fusion");
        var mirror=host.getModuleCustomData(GhostUmbrellaModule.ID);
        mirror.putInt("domainLayer",9);mirror.putDouble("domainStrength",999);
        host.setModuleCustomData(GhostUmbrellaModule.ID,mirror);
        host.addModule(PARENT,7);
        check(GhostModuleComponents.fuse(host,PARENT,GhostUmbrellaModule.ID),"absorb existing composition");
        check(host.entries.get(PARENT).intensity()==157,"add absorbed total once");
        check(GhostModuleComponents.read(host.entries.get(PARENT)).equals(List.of(GhostUmbrellaModule.ID,GhostEyeModule.ID)),"flat ordered definitions");
        host.setRevival(PARENT,100);
        var definition=GhostModuleComposition.domain(host,PARENT).orElseThrow();
        var behavior=new ModuleGhostDomainBehavior(host,PARENT,definition);
        check(definition.layered()&&definition.sight(),"composed domain capabilities retained");
        check(behavior.areaEffects().stream().anyMatch(ref->ref.effects().contains(GhostRainEffect.INSTANCE)),"rain declaration retained");
        check(GhostModuleComposition.panel(host,GhostModuleRegistry.get(PARENT)).controls().size()==10,"composed panel retained");
        var data=host.getModuleCustomData(PARENT);data.putInt("domainLayer",4);host.setModuleCustomData(PARENT,data);
        for(var view:GhostModuleComposition.components(host,PARENT)) {
            check(GhostComponentDomains.domainStrength(view,view.componentId())==view.entry().intensity(),"do not reimport shared geometry strength");
            check(view.parent()==host&&view.entry().intensity()==(view.componentId().equals(GhostEyeModule.ID)?100:50),"all definitions directly reference primary");
            check(GhostComponentDomains.grade(view,view.componentId())==1,"shared geometry does not overwrite component grades");
        }
    }
    /** 验证主次选择与真实压制查询，而不只检查视觉声明。 */
    private static void layeredDomainComposition(){
        var low=ResourceLocation.parse("qisplan2_test:fixed_low");
        var high=ResourceLocation.parse("qisplan2_test:fixed_high");
        for(var id:List.of(low,high))GhostModuleRegistry.register(new GhostModule(){
            public ResourceLocation getId(){return id;}
            public Optional<GhostDomainDefinition> domainDefinition(){return Optional.of(
                new GhostDomainDefinition(16,false,
                    SphereDomainShape::new,false,false,0,false,false,List.of()));}
        });
        var fixed=new Host();fixed.addModule(low,1);fixed.addModule(high,30000);
        fixed.setRevival(low,100);
        check(GhostModuleComponents.fuse(fixed,low,high),"fixed domains fuse");
        check(GhostModuleComposition.dominantDomain(fixed,low).orElseThrow().equals(high),"fixed domains compare declared grade, not universal command limit ten");

        for(var module:List.of(new GhostEyeModule(),new GhostFireModule()))
            if(GhostModuleRegistry.get(module.getId())==null)GhostModuleRegistry.register(module);
        var eye=new Host();
        eye.addModule(GhostEyeModule.ID,100);
        eye.setRevival(GhostEyeModule.ID,100);
        eye.fraction=.2;
        check(GhostModuleHosts.strength(eye,GhostEyeModule.ID)==200,"ability uses twenty percent of ten eyes");
        check(GhostHostProperties.totalActualStrength(eye)==1000,"resistance uses full actual strength");
        check(GhostComponentDomains.domainStrength(eye,GhostEyeModule.ID)==20,"one layer after allocation");
        check(GhostComponentDomains.setLayers(eye,GhostEyeModule.ID,3),"stack allocated eye");
        check(GhostComponentDomains.domainStrength(eye,GhostEyeModule.ID)==180,"apply budget before stacking");
        check(GhostComponentDomains.stats(eye,eye.entries.get(GhostEyeModule.ID)).orElseThrow().strength()==180,"panel matches runtime");
        var id = GhostEyeModule.ID;
        check(GhostHostProperties.totalActualStrength(eye)==1000,"closed domain ignores stored layers");
        eye.fraction=1;
        eye.setRevival(id,18);
        check(eye.entries.get(id).essence()==900 && GhostHostProperties.totalActualStrength(eye)==162,
                "nine eyes at 18 percent");
        var opened = eye.getModuleCustomData(id);
        opened.putBoolean("domainOpen",true);
        opened.putInt("domainLayer",2);
        eye.setModuleCustomData(id,opened);
        check(GhostComponentDomains.domainStrength(eye,id)==54 && GhostModuleHosts.strength(eye,id)==180,
                "two eyes stack, seven remain unstacked");
        eye.setRevival(id,100);
        check(GhostComponentDomains.domainStrength(eye,id)==300 && GhostModuleHosts.strength(eye,id)==1100,
                "300 domain plus 800 free");
        eye.fraction=.2;
        check(GhostComponentDomains.domainStrength(eye,id)==60 && GhostModuleHosts.strength(eye,id)==220
                && GhostHostProperties.totalActualStrength(eye)==1100, "budget applied exactly once");
        eye.fraction=1;
        for (int n=1;n<=10;n++) {
            check(GhostComponentDomains.setLayers(eye,id,n),"stack "+n);
            check(GhostModuleHosts.strength(eye,id)==100*(Math.pow(3,n-1)+10-n),"parts at layer "+n);
        }
        eye.setRevival(id,12);
        check(GhostModuleHosts.strength(eye,id)==12*243,"clamp to six eyes");
        eye.setRevival(id,10);
        check(GhostModuleHosts.strength(eye,id)==50,"no stacking below domain threshold");
        eye.setRevival(id,-1);
        check(GhostModuleHosts.strength(eye,id)==0,"dormancy");

        for(boolean reverse:List.of(false,true)){
            var root=reverse?GhostEyeModule.ID:GhostFireModule.ID;
            var other=reverse?GhostFireModule.ID:GhostEyeModule.ID;
            var host=new Host();host.addModule(GhostEyeModule.ID,100);host.addModule(GhostFireModule.ID,900);
            check(GhostModuleComponents.fuse(host,root,other),"fuse layer declarations");
            var data=host.getModuleCustomData(root);data.putInt("domainLayer",1);host.setModuleCustomData(root,data);
            check(GhostModuleComposition.dominantDomain(host,root).orElseThrow().equals(GhostEyeModule.ID),"eye reachable ten layers wins even when only one open, in either fusion order");
            var definition=GhostModuleComposition.domain(host,root).orElseThrow();
            check(definition.layered(),"geometry belongs to highest reachable declaration");
            check(!GhostComponentDomains.setLayers(host,root,3),"unawakened component must not stack");
            host.setRevival(root,12);
            check(!GhostComponentDomains.setLayers(host,root,7),"only six eyes at 12%");
            check(GhostComponentDomains.stats(host.entries.get(root)).orElseThrow().strength()==12,"one eye layer uses actual strength");
            check(GhostComponentDomains.setLayers(host,root,3),"stack at 12%");
            check(GhostComponentDomains.stats(host.entries.get(root)).orElseThrow().strength()==108,"scale before stacking");
            check(GhostEyeModule.ID.equals(GhostModuleComposition.dominantDomain(host,root).orElseThrow()),"eye remains dominant");
            var estimate = GhostModuleRegistry.get(GhostEyeModule.ID).domainEstimate(GhostDomainShortcut.TOGGLE);
            check(estimate.forComponent(host,root,GhostEyeModule.ID)==2916,"six unlocked layers at 12%");
            host.fraction=.5;
            check(estimate.forComponent(host,root,GhostEyeModule.ID)==1458,"estimate uses unassigned component strength");
            check(GhostComponentDomains.stats(host,host.entries.get(root)).orElseThrow().strength()==54,"fusion scales the eye once");
            var child=new GhostCompositionView(host,root,other);
            check(GhostComponentDomains.domainStrength(child,other)==54,"shared budget through component view");
            host.fraction=1;
            var partial = new ModuleGhostDomainBehavior(host,root,definition);
            var partialDomain = new GhostDomain(UUID.randomUUID(),UUID.randomUUID(),root,108,3,80,Level.OVERWORLD,
                    0,0,0,definition.shape().apply(80),GhostDomainUpdateMode.DISTANCE,0,partial);
            check(partial.suppressionAt(partialDomain,1,2).strength()==108 && partial.suppressionAt(partialDomain,1,3)==null,
                    "fire pressure and coverage follow current revival");
            host.setRevival(root,99);
            check(estimate.forComponent(host,root,GhostEyeModule.ID)==99*19683,"estimate updates with revival");
            host.setRevival(root,100);
            check(GhostComponentDomains.setLayers(host,root,3),"stack the dominant domain");
            var active = host.getModuleCustomData(root);
            active.putBoolean("domainOpen",true);
            host.setModuleCustomData(root,active);
            check(host.entries.get(root).essence()==1900 && host.entries.get(root).intensity()==1000,
                    "awakened essence does not change stored units");
            check(new GhostModuleContext(host,root).intensity()==1000,"permanent growth reads stored units");
            check(GhostModuleHosts.strength(host,root)==900+700+900,"fused fire only counted once");
            check(GhostModuleHosts.strength(child,other)==2500,"shared total for inherited ability");
            active.putBoolean("domainOpen",false);
            host.setModuleCustomData(root,active);
            check(GhostModuleHosts.strength(host,root)==1900,"closing restores plain sum");
            var stats=GhostComponentDomains.stats(host.entries.get(root)).orElseThrow();
            check(stats.strength()==900 && stats.layers()==3 && stats.grade()==3,"shared stats use eye strength in both orders");
            var behavior=new ModuleGhostDomainBehavior(host,root,definition);
            var refs=behavior.areaEffects();
            var fire=refs.stream().filter(ref->ref.module().equals(GhostFireModule.ID)).findFirst().orElseThrow();
            check(fire.maxLayer()==3 && fire.effectsAt(3).stream().anyMatch(GhostDomainFlames.class::isInstance)
                    && fire.effectsAt(4).isEmpty(),"third layer flame exists; fourth layer contains no flame or flame tint");
            var domain=new GhostDomain(UUID.randomUUID(),UUID.randomUUID(),root,60,4,80,Level.OVERWORLD,
                    0,0,0,definition.shape().apply(80),GhostDomainUpdateMode.DISTANCE,0,behavior);
            check(behavior.suppressionAt(domain,1,3)!=null,"third layer retains fire suppression");
            check(behavior.suppressionAt(domain,1,4)==null,"fourth layer loses fire suppression before eye unlocks its aura");
            domain.setLayer(5);
            check(GhostComponentDomains.setLayers(root.equals(GhostEyeModule.ID)?host:new GhostCompositionView(host,root,GhostEyeModule.ID),GhostEyeModule.ID,5),"upgrade eye locally");
            check(behavior.suppressionAt(domain,1,4)!=null,"fifth grade eye suppression still uses same aura implementation");
            var panel=GhostModuleComposition.panel(host,GhostModuleRegistry.get(root));
            check(panel.controls().size()==10,"dominant eye controls survive reversed fusion");
            var shortcuts=GhostModuleComposition.abilities(host,GhostModuleRegistry.get(root)).stream()
                    .filter(a->a.domainShortcut()!=null).collect(java.util.stream.Collectors.toMap(GhostAbility::domainShortcut,GhostAbility::getId));
            var toggle = new GhostAbilityContext(host, root, shortcuts.get(GhostDomainShortcut.TOGGLE),
                    GhostAbilityContext.Source.POSSESSION, null);
            check(GhostStrengthEstimate.forAbility(host,root,toggle.getAbility()) == 1968300,
                    "ten-layer estimate uses eye essence in either fusion order");
            check(shortcuts.size()==GhostDomainShortcut.values().length,"one set of shortcuts in either fusion order");
            check(panel.buttons().contains(shortcuts.get(GhostDomainShortcut.TELEPORT))
                    && shortcuts.get(GhostDomainShortcut.STACK).equals(panel.common().get("stack")),
                    "panel and wheel use the same dominant skill IDs");
            var fireHost=root.equals(GhostFireModule.ID)?host:new GhostCompositionView(host,root,GhostFireModule.ID);
            check(GhostModuleComponents.setStrength(host,root,GhostFireModule.ID,1000),"upgrade fire independently");
            check(behavior.areaEffects().stream().filter(ref->ref.module().equals(GhostFireModule.ID)).findFirst().orElseThrow().maxLayer()==4,"fire dynamically reaches fourth layer");
            check(host.entries.get(root).intensity()==1100,"fusion total includes both components");
            check(GhostComponentDomains.stats(host.entries.get(root)).orElseThrow().strength()==8100,"only the eye base stacks");
            check(behavior.suppressionAt(domain,1,4).strength()==8100,"stronger aura wins, fire does not add to eye");
            check(GhostComponentDomains.setLayers(host,root,4),"unstack to four");
            domain.setLayer(4);
            check(behavior.suppressionAt(domain,1,4).strength()==1000,"fire uses independent pressure");
            check(behavior.suppressionAt(domain,.5,4).strength()==500,"shared intersection scales actual pressure");
            var buffer=new net.minecraft.network.RegistryFriendlyByteBuf(io.netty.buffer.Unpooled.buffer(),net.minecraft.core.RegistryAccess.EMPTY);
            try {GhostAreaEffectRef.write(buffer,refs);check(GhostAreaEffectRef.read(buffer).equals(refs),"component layer limits survive network round trip");}
            finally {buffer.release();}
        }
    }

    /** 高强度主域不能自动提升鬼雾；等级由独立强度派生。 */
    private static void independentMist(){
        var mist=new GhostMistModule();
        if(GhostModuleRegistry.get(mist.getId())==null)GhostModuleRegistry.register(mist);
        var host=new Host();host.addModule(GhostEyeModule.ID,1000);host.addModule(mist.getId(),1);
        check(GhostModuleComponents.fuse(host,GhostEyeModule.ID,mist.getId()),"mist fusion");
        host.setRevival(GhostEyeModule.ID,100);
        var view=new GhostCompositionView(host,GhostEyeModule.ID,mist.getId());
        check(GhostComponentDomains.coverage(view,mist.getId())==1,"mist stays on layer one despite strong primary");
        check(view.setIntensity(mist.getId(),101),"local strength upgrade");
        check(GhostComponentDomains.coverage(view,mist.getId())==2,"local strength unlocks coverage");
        var entry=host.entries.get(GhostEyeModule.ID);
        var encoded=GhostModuleData.Entry.CODEC.encodeStart(NbtOps.INSTANCE,entry).getOrThrow();
        host.entries.put(entry.id(),GhostModuleData.Entry.CODEC.parse(NbtOps.INSTANCE,encoded).getOrThrow());
        check(GhostComponentDomains.coverage(view,mist.getId())==2&&view.entry().intensity()==101,"local state survives save and load");
        check(host.entries.get(entry.id()).intensity()==1101,"strength delta updates aggregate");
    }

    /** 构造真实旧格式，验证 UUID、贡献和子属性不进入新存档。 */
    private static void legacyMigration() {
        var inner=new CompoundTag();inner.putString("id",CHILD.toString());inner.putDouble("intensity",3);
        inner.putDouble("revival",99);inner.putBoolean("deadlocked",true);
        var business=new CompoundTag();business.putString("legacyMarker","migrated");business.putDouble("spiritualPower",1);inner.put("customData",business);
        var leaf=new CompoundTag();leaf.putUUID("instance",UUID.randomUUID());leaf.put("module",inner);
        var leaves=new ListTag();leaves.add(leaf);
        var middleData=new CompoundTag();middleData.put("qisplan2:children",leaves);
        var middle=new CompoundTag();middle.putString("id",GhostEyeModule.ID.toString());middle.put("customData",middleData);
        var branch=new CompoundTag();branch.putUUID("instance",UUID.randomUUID());branch.put("module",middle);
        var branches=new ListTag();branches.add(branch);
        var old=new CompoundTag();old.put("qisplan2:children",branches);old.putDouble("spiritualPower",500);
        var entry=new GhostModuleData.Entry(PARENT,77,8,false,false,old);
        check(GhostModuleComponents.read(entry).equals(List.of(GhostEyeModule.ID,CHILD)),"old nested tree flattened");
        check(entry.intensity()==77&&entry.revival()==8&&!entry.deadlocked(),"primary states authoritative during migration");
        var data=entry.customData();check(!data.contains("qisplan2:children")&&data.getDouble("spiritualPower")==500,"no nested instances or imported child budget");
        check(GhostModuleComponents.project(entry,CHILD).customData().getString("legacyMarker").equals("migrated"),"unique business data migrated to primary");
        var encoded=GhostModuleData.Entry.CODEC.encodeStart(NbtOps.INSTANCE,entry).getOrThrow();
        check(entry.equals(GhostModuleData.Entry.CODEC.parse(NbtOps.INSTANCE,encoded).getOrThrow()),"normalized storage round trip");
    }
    /** 校验宿主隔离、变革型影响门槛和两种强度来源。 */
    private static void transformations() {
        for (var type : List.of(GhostModuleContext.class, GhostRuleContext.class, GhostAbilityContext.class)) {
            for (var method : type.getMethods())
                check(!GhostModuleHost.class.isAssignableFrom(method.getReturnType()), "宿主不得从上下文泄露 " + method);
        }
        var target = new Host();
        target.addModule(PARENT, 1600);
        target.addModule(CHILD, 800);
        target.setRevival(PARENT, 50);
        target.setRevival(CHILD, 5); // 两个模块的复苏上限分别是 100 和 10
        check(GhostHostProperties.totalActualStrength(target) == 1200, "按各自主实例的实际强度求和");
        check(!GhostHostProperties.allowsTransformation(1000, target), "达到 1.2 倍即抵抗");
        check(GhostHostProperties.allowsTransformation(1001, target), "低于阈值可操作");
        target.setRevival(CHILD, -1);
        check(GhostHostProperties.allowsTransformation(1000, target), "休眠模块不提供强度");
        target.setRevival(CHILD, 5);
        check(GhostModuleComponents.fuse(target, PARENT, CHILD), "融合测试宿主");
        check(GhostHostProperties.totalActualStrength(target) == 1200, "融合组成只计一次");

        var source = new Host() {
            @Override public GhostWorldAccess moduleWorld(ResourceLocation id) {
                return (GhostWorldAccess) java.lang.reflect.Proxy.newProxyInstance(getClass().getClassLoader(),
                        new Class<?>[]{GhostWorldAccess.class}, (proxy, method, args) -> {
                            if (!method.getName().equals("domain")) throw new AssertionError(method);
                            return new GhostDomainAccess() {
                                public boolean exists() { return true; }
                                public double intensity() { return 200; }
                                public double activeStrength() { return 1000; }
                            };
                        });
            }
        };
        var painting = new GhostPaintingModule(server -> List.of());
        var id = painting.getId();
        if (GhostModuleRegistry.get(id) == null) GhostModuleRegistry.register(painting);
        source.addModule(id, 100);
        source.setRevival(id, 50);
        for (var ability : painting.getIntrinsicAbilities(source.entries.get(id))) {
            var context = new GhostAbilityContext(source, id, ability.getId(), GhostAbilityContext.Source.POSSESSION, null);
            var definition = new DefinedGhostAbility(ability.getId(), null, c -> true, ability(true).flow())
                    .boundToDomain().withMedia(List.of()).withUnlock(r -> true);
            check(definition.domainBound() && definition.flow().intensity().applyAsDouble(context) == 1000,
                    "声明式能力保留鬼域依附，替换原有的强度来源");
            double expected = ability.getId().equals(id.withSuffix("/capture")) ? 1000 : 50;
            check(ability.resultIntensity(context) == expected, "鬼域依附和普通技能应使用各自的强度 " + ability.getId());
        }
    }

    /** 单实例状态、平铺融合、失败回滚和原始能力流水线共同验证。 */
    public static void run() {
        var root=Commands.literal("qisplan2");root.then(Commands.literal("module").then(Commands.literal("list")));
        GhostCompositionCommands.register(root);var dispatcher=new CommandDispatcher<CommandSourceStack>();dispatcher.register(root);
        var commands=dispatcher.getRoot().getChild("qisplan2").getChild("module").getChild("player").getChild("composition").getChild("parent");
        check(commands.getChild("fuse")!=null&&commands.getChild("detach")==null,"no hidden detached instance recovery");
        GhostModuleRegistry.register(new GhostModule(){public ResourceLocation getId(){return PARENT;}});
        GhostModuleRegistry.register(new GhostModule(){
            public ResourceLocation getId(){return CHILD;}
            public double getMaxRevival(){return 10;}
            public List<GhostAbility> getIntrinsicAbilities(){return List.of(ability(true),ability(false));}
            public Set<Class<? extends GhostEvent>> abilityEventTypes(){return Set.of(Fact.class);}
            public void onAbilityEvent(GhostModuleContext c,GhostEvent e){continuations++;}
            public List<GhostRule> getRules(){return List.of(new GhostRule(){
                public ResourceLocation getId(){return CHILD;}
                public List<GhostRuleTask> createTasks(GhostRuleServices services){return List.of(new GhostRuleTask(){public boolean canUse(){return false;}});}
                public Set<Class<? extends GhostEvent>> eventTypes(){return Set.of(Fact.class);}
                public boolean canTrigger(GhostRuleContext c,GhostEvent e){return true;}
                public void onTrigger(GhostRuleContext c,GhostEvent e){rules++;}
            });}
        });
        transformations();
        var direct = new Host();
        direct.addModule(PARENT, 10);
        direct.rejectRemoval = true;
        check(!GhostModuleComponents.fuse(direct,PARENT,CHILD),"normal fusion still requires a real child");
        check(GhostModuleComponents.fuseDefinition(direct,PARENT,CHILD),"command fusion without an extra slot");
        check(direct.getModules().size()==1 && GhostModuleComponents.read(direct.entries.get(PARENT)).equals(List.of(CHILD))
                && direct.entries.get(PARENT).intensity()==10+GhostModuleRegistry.get(CHILD).getInitialData().intensity(),
                "direct fusion stores the default contribution once");
        direct.addModule(CHILD, 4);
        check(!GhostModuleComponents.fuseDefinition(direct,PARENT,CHILD),"never bypass an installed instance");
        var host=new Host();host.addModule(PARENT,1000);host.addModule(CHILD,37);
        var data=new CompoundTag();data.putString("marker","primary business");host.setModuleCustomData(CHILD,data);
        host.setRevival(CHILD,9);host.setDeadlocked(CHILD,true);
        host.rejectRemoval=true;check(!GhostModuleComponents.fuse(host,PARENT,CHILD),"failure rolls back");
        check(host.entries.get(PARENT).intensity()==1000&&GhostModuleComponents.read(host.entries.get(PARENT)).isEmpty(),"rollback restores entire primary");
        host.rejectRemoval=false;check(GhostModuleComponents.fuse(host,PARENT,CHILD),"fusion succeeds");
        var view=GhostModuleComposition.components(host,PARENT).getFirst();
        check(host.getModules().size()==1&&view.entry().intensity()==37&&host.entries.get(PARENT).intensity()==1037,"one instance and summed strength");
        check(view.entry().revival()==0&&!view.entry().deadlocked(),"absorbed properties do not survive");
        var session=new GhostInfluenceSession();
        check(session.getSourceId(host,PARENT).equals(session.getSourceId(view,CHILD)),"one adjudication source for whole ghost");
        check(view.entry()==view.entry(),"stable projection does not repeatedly copy NBT");
        // 根模块无权读取或伪造组成、旧版嵌套树和玩家私有字段。
        var raw = host.getModuleCustomData(PARENT);
        var privateState = new CompoundTag();
        privateState.putLong("lastAbilityUseTick",123);
        raw.put("qisplan2:player",privateState);
        raw.putString("domainGeometry",CHILD.toString());
        host.setModuleCustomData(PARENT,raw);
        var rootContext = new GhostModuleContext(host,PARENT);
        var visible = rootContext.getCustomData();
        check(rootContext.getData()==rootContext.getData(),"reuse sanitized snapshot");
        var protectedKeys = List.of(GhostModuleComponents.KEY,GhostModuleComponents.DATA,
                GhostModuleComponents.SHARED_STRENGTH,"qisplan2:player","qisplan2:children","domainGeometry");
        for (String key : protectedKeys) {
            check(!visible.contains(key) && !rootContext.getData().hasCustomKey(key),"hidden from module: "+key);
            visible.putString(key,"forged");
        }
        visible.putString("localMarker","ok");
        check(rootContext.setCustomData(visible),"write module business state");
        var stored = host.getModuleCustomData(PARENT);
        for (String key : protectedKeys) check(java.util.Objects.equals(raw.get(key),stored.get(key)),"preserve "+key);
        check("ok".equals(stored.getString("localMarker")) && view.entry()!=null,"keep composition on write");
        for (var type : List.of(com.qidate.qisplan2.ghost.module.environment.GhostActor.class,
                com.qidate.qisplan2.ghost.module.composition.InheritedGhostAbility.class,
                GhostModuleContext.class, GhostRuleContext.class, GhostAbilityContext.class)) {
            for (var method : type.getMethods()) {
                var result = method.getReturnType();
                check(!GhostModuleHost.class.isAssignableFrom(result)
                        && !net.minecraft.world.level.Level.class.isAssignableFrom(result)
                        && !net.minecraft.world.entity.ai.attributes.AttributeInstance.class.isAssignableFrom(result)
                        && !(type.getSimpleName().equals("GhostActor") && result == UUID.class),
                        "host escape: "+method);
            }
        }
        var context=new GhostModuleContext(view,CHILD);
        context.setCustomString("sharedMarker","one storage");
        check(context.getCustomData().getString("sharedMarker").equals("one storage"),"business writes use primary data");
        GhostModuleOperations.addRevivalReserve(host, 1);
        context.addRevival(1);
        check(context.revival()==0 && host.getModuleCustomData(PARENT).getDouble(GhostModuleOperations.REVIVAL_RESERVE)==0,"one shared reserve");
        context.setRevival(90);check(host.entries.get(PARENT).revival()==90,"revival routed to primary");
        context.addRevival(2);check(host.entries.get(PARENT).revival()==92,"primary revival maximum used");
        host.setRevival(PARENT,4.99);
        check(GhostAbilityCatalog.all(host).isEmpty(),"inherited ability locked below 5% of the shared maximum");
        host.setRevival(PARENT,5);
        var skills=GhostAbilityCatalog.all(host);check(skills.size()==1,"private ability remains private");
        var call=new GhostAbilityContext(host,PARENT,skills.getFirst().ability().getId(),GhostAbilityContext.Source.POSSESSION,null);
        medium=false;check(!GhostAbilityExecutor.tryExecuteWithResult(call),"media enforced");medium=true;
        check(GhostAbilityExecutor.tryExecuteWithResult(call)&&GhostAbilityActions.occupied(host),"shared body occupied");
        host.suppression=GhostSuppressionState.EXTERNAL_COMPLETE;GhostAbilityActions.tick(GhostAbilityHostAccess.scope(view));
        check(effects==0&&GhostAbilityActions.occupied(host),"complete suppression blocks composed behavior");
        host.suppression=GhostSuppressionState.NONE;GhostAbilityActions.tick(GhostAbilityHostAccess.scope(view));
        check(effects==1&&host.entries.get(PARENT).revival()==7&&view.entry().revival()==7,"single revival bill");
        view.setDeadlocked(CHILD,true);check(host.entries.get(PARENT).deadlocked(),"deadlock applies to entire ghost");
        GhostModuleRuntime.dispatch(host,new Fact());check(rules==0,"primary deadlock blocks composed rules");
        view.setDeadlocked(CHILD,false);GhostModuleRuntime.dispatch(host,new Fact());check(rules==1,"composed rule active once");
        host.addModule(CHILD,5);check(GhostModuleComponents.fuse(host,PARENT,CHILD),"repeat definition absorbed");
        check(GhostModuleComponents.read(host.entries.get(PARENT)).size()==1&&host.entries.get(PARENT).intensity()==1042,"definitions deduplicated, strength added");
        check(GhostAbilityCatalog.all(host).size()==1&&GhostModuleGoals.bindings(GhostModuleRegistry.get(PARENT),host).size()==1,"no duplicate skills or goals");
        new GhostModuleContext(host,PARENT).setCustomData(new CompoundTag());
        check(view.entry()!=null,"business replacement preserves composition metadata");
        if(GhostModuleRegistry.get(GhostPorcelainModule.ID)==null)GhostModuleRegistry.register(new GhostPorcelainModule());
        host.addModule(GhostPorcelainModule.ID,5);check(GhostModuleComponents.fuse(host,PARENT,GhostPorcelainModule.ID),"finite definition absorbed by source");
        var porcelain=GhostModuleComposition.components(host,PARENT).stream().filter(v->v.componentId().equals(GhostPorcelainModule.ID)).findFirst().orElseThrow();
        check(Double.isInfinite(new GhostModuleContext(porcelain,GhostPorcelainModule.ID).remainingPower()),"existence budget belongs to source primary");
        var finite=new Host();finite.addModule(GhostPorcelainModule.ID,5);finite.addModule(CHILD,3);
        check(GhostModuleComponents.fuse(finite,GhostPorcelainModule.ID,CHILD),"source declaration absorbed by finite primary");
        var finiteView=GhostModuleComposition.components(finite,GhostPorcelainModule.ID).getFirst();
        check(GhostPower.spend(new GhostModuleContext(finiteView,CHILD),1000)&&finite.getModules().isEmpty(),"exhaustion removes entire primary");
        check(!finiteView.setRevival(CHILD,10)&&finiteView.entry()==null,"stale view cannot restore removed ghost");
        domainComposition();independentMist();legacyMigration();GhostAbilityActions.clear(host);
        System.out.println("Flat composition, shared state/power, legacy migration, rules and ability routing checks passed");
    }
}
