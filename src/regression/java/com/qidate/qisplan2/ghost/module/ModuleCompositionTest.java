package com.qidate.qisplan2.ghost.module;

import com.qidate.qisplan2.ghost.module.ability.*;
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
    private static final class Host implements GhostModuleDataModifier,GhostModuleCustomDataModifier {
        final Map<ResourceLocation,GhostModuleData.Entry> entries=new LinkedHashMap<>();
        GhostSuppressionState suppression=GhostSuppressionState.NONE;
        boolean rejectRemoval;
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
    public static void run(){
        var root=Commands.literal("qisplan2");root.then(Commands.literal("module").then(Commands.literal("list")));
        GhostCompositionCommands.register(root);var dispatcher=new CommandDispatcher<CommandSourceStack>();dispatcher.register(root);
        var tree=dispatcher.getRoot().getChild("qisplan2").getChild("module");
        check(tree.getChild("list")!=null&&tree.getChild("player").getChild("composition").getChild("parent").getChild("fuse")!=null,"composition command merges with existing module tree");
        GhostModuleRegistry.register(new GhostModule(){public ResourceLocation getId(){return PARENT;}});
        GhostModuleRegistry.register(new GhostModule(){
            public ResourceLocation getId(){return CHILD;}
            public List<GhostAbility> getIntrinsicAbilities(){return List.of(ability(true),ability(false));}
            public Set<Class<? extends GhostEvent>> abilityEventTypes(){return Set.of(Fact.class);}
            public void onAbilityEvent(GhostModuleContext c,GhostEvent e){continuations++;}
            public List<GhostRule> getRules(){return List.of(new GhostRule(){
                public ResourceLocation getId(){return CHILD;}
                public Set<Class<? extends GhostEvent>> eventTypes(){return Set.of(Fact.class);}
                public boolean canTrigger(GhostRuleContext c,GhostEvent e){return true;}
                public void onTrigger(GhostRuleContext c,GhostEvent e){rules++;}
            });}
        });
        var host=new Host();host.addModule(PARENT,1000);host.addModule(CHILD,37);
        var data=new CompoundTag();data.putString("marker","保留完整数据");host.setModuleCustomData(CHILD,data);host.setRevival(CHILD,13);host.setDeadlocked(CHILD,true);
        var original=host.entries.get(CHILD);
        host.rejectRemoval=true;check(!GhostModuleChildren.fuse(host,PARENT,CHILD),"failed removal rolls back parent");
        check(GhostModuleChildren.read(host.entries.get(PARENT)).isEmpty()&&host.hasModule(CHILD),"no duplicate on failure");
        host.rejectRemoval=false;check(GhostModuleChildren.fuse(host,PARENT,CHILD),"fusion succeeds");
        check(!host.hasModule(CHILD)&&host.getModules().size()==1,"child is not a root module");
        var encoded=GhostModuleData.CODEC.encodeStart(NbtOps.INSTANCE,host.getModules()).getOrThrow();
        var restored=GhostModuleData.CODEC.parse(NbtOps.INSTANCE,encoded).getOrThrow().getFirst();host.entries.put(PARENT,restored);
        var child=GhostModuleComposition.children(host,PARENT).getFirst();check(original.equals(child.entry()),"all child fields survive serialization");
        var skills=GhostAbilityCatalog.all(host);check(skills.size()==1&&skills.getFirst().ability().translationKey().equals(ability(true).translationKey()),"only public skill inherited with original name");
        var call=new GhostAbilityContext(host,PARENT,skills.getFirst().ability().getId(),GhostAbilityContext.Source.POSSESSION,null);
        medium=false;check(!GhostAbilityExecutor.tryExecuteWithResult(call),"child media cannot be bypassed");medium=true;
        check(GhostAbilityExecutor.tryExecuteWithResult(call),"deadlocked child still permits direct skills");
        check(GhostAbilityActions.occupied(host),"child reserves physical parent's body");
        host.suppression=GhostSuppressionState.EXTERNAL_COMPLETE;GhostAbilityActions.tick(GhostAbilityHostAccess.scope(child));
        check(effects==0&&GhostAbilityActions.occupied(host),"parent complete suppression pauses child behavior");
        host.suppression=GhostSuppressionState.NONE;GhostAbilityActions.tick(GhostAbilityHostAccess.scope(child));
        check(effects==1&&child.entry().revival()==15&&host.entries.get(PARENT).revival()==0,"stimulation paid by child only");
        check(child.entry().customData().getDouble("observed")==37,"child strength is not parent strength");
        check(!GhostAbilityActions.occupied(host),"body released after completion");
        child.setDeadlocked(CHILD,false);GhostModuleRuntime.dispatch(host,new Fact());GhostModuleRuntime.dispatch(child,new Fact());
        check(rules==0&&continuations==2,"continuations allowed but child rules never execute");
        var parentContext=new GhostModuleContext(host,PARENT);parentContext.setCustomData(new CompoundTag());
        check(child.entry()!=null,"ordinary custom data cannot erase framework tree");
        var instance=child.path().getLast();var before=child.entry();
        check(GhostModuleChildren.detach(host,PARENT,instance)&&before.equals(host.entries.get(CHILD)),"detach restores complete instance");
        check(child.entry()==null,"old view cannot resurrect detached instance");
        check(!child.setIntensity(CHILD,99),"stale writes rejected");
        check(GhostModuleChildren.fuse(host,PARENT,CHILD),"repeated fusion remains explicit");
        host.addModule(CHILD,50);check(GhostModuleChildren.fuse(host,PARENT,CHILD),"same definition may appear as distinct instances");
        check(GhostAbilityCatalog.all(host).stream().map(e->e.ability().getId()).distinct().count()==2,"same ability across children has unique path");
        if(GhostModuleRegistry.get(GhostPorcelainModule.ID)==null)GhostModuleRegistry.register(new GhostPorcelainModule());
        host.addModule(GhostPorcelainModule.ID,5);check(GhostModuleChildren.fuse(host,PARENT,GhostPorcelainModule.ID),"finite child can be attached");
        var finite=GhostModuleComposition.children(host,PARENT).stream().filter(h->h.entry().id().equals(GhostPorcelainModule.ID)).findFirst().orElseThrow();
        check(GhostPower.spend(new GhostModuleContext(finite,GhostPorcelainModule.ID),1000)&&finite.entry()==null&&host.hasModule(PARENT),"depletion only removes the exhausted child");
        var deep=new GhostModuleData.Entry(CHILD,1);
        for(int i=0;i<=GhostModuleChildren.MAX_DEPTH;i++)deep=GhostModuleChildren.write(new GhostModuleData.Entry(CHILD,1),List.of(new GhostModuleChildren.Child(UUID.randomUUID(),deep)));
        check(!GhostModuleChildren.valid(deep),"excessively deep trees rejected");
        GhostAbilityActions.clear(host);
        System.out.println("Module composition persistence, ability routing, rule isolation and suppression checks passed");
    }
}
