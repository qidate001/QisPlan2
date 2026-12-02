package com.qidate.qisplan2.ghost.module;

import com.qidate.qisplan2.ghost.module.ability.flow.*;

import com.qidate.qisplan2.ghost.curse.*;
import com.qidate.qisplan2.ghost.module.implementation.divinationslip.GhostDivinationSlipModuleRevivalCurse.Source;
import com.qidate.qisplan2.ghost.module.component.*;
import com.qidate.qisplan2.ghost.module.domain.GhostDomainAbilityContext;
import com.qidate.qisplan2.ghost.module.event.GhostEvent;
import com.qidate.qisplan2.ghost.module.implementation.divinationslip.GhostDivinationSlipModuleRevivalCurse;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** 同一状态机定义用于真实诅咒／鬼域上下文，验证多入口、媒介、隔离和读档。 */
public final class ComponentStateMachineTest {
    private record Begin() implements GhostEvent {}
    private record Finish() implements GhostEvent {}
    private static void check(boolean value,String message){if(!value)throw new AssertionError(message);}
    public static void run(){
        var id=ResourceLocation.parse("qisplan2_test:component_state");
        boolean[] medium={false};int[] effects={0},inputs={0};
        var program=new GhostComponentProgram<GhostComponentContext>(
            List.of(new GhostComponentProgram.Ability<>(id,c->medium[0],new GhostAbilityFlow<>(GhostAbilityBehavior.instant(), c -> List.of(GhostAbilityFlow.LOCAL), (c, resolvedTarget, resolvedIntensity) -> {effects[0]++; return true;}))),
            List.of(new GhostComponentProgram.Rule<>(id,Set.of(Begin.class,Finish.class,GhostEvent.class),c->true,
                (execution,event)->{
                    inputs[0]++;
                    if(event instanceof Begin && execution.phase().equals("idle"))execution.transition("waiting");
                    else if(event instanceof Finish && execution.phase().equals("waiting") && execution.execute(id))execution.transition("done");
                },Set.of(id))));
        var type=new GhostDivinationSlipModuleRevivalCurse();var target=UUID.randomUUID();
        var curse=type.create(target,new Source(),new CompoundTag());
        CurseManager.restore(curse);
        var curseContext=new CurseAbilityContext(curse.getId(),target,10,null,null,()->{},null);
        program.dispatch(new Begin(),curseContext);
        check(inputs[0]==1,"parent and child subscriptions must deliver once");
        program.dispatch(new Finish(),curseContext);
        check(effects[0]==0 && curse.ruleState().read(id).getString("phase").equals("waiting"),"blocked ability must not complete state");
        var loaded=type.load(curse.save());CurseManager.clear();CurseManager.restore(loaded);
        check(loaded.ruleState().read(id).getString("phase").equals("waiting"),"curse phase must survive type load");
        medium[0]=true;program.dispatch(new Finish(),curseContext);
        check(effects[0]==1 && loaded.ruleState().read(id).getString("phase").equals("done"),"restored curse resumes next semantic entry");
        var firstTag=new CompoundTag[]{new CompoundTag()};var secondTag=new CompoundTag[]{new CompoundTag()};
        var domain=UUID.randomUUID();
        var first=new GhostDomainAbilityContext(domain,null,1,10,null,null,new GhostComponentState(()->firstTag[0],value->firstTag[0]=value));
        var second=new GhostDomainAbilityContext(domain,null,1,10,null,null,new GhostComponentState(()->secondTag[0],value->secondTag[0]=value));
        program.dispatch(new Begin(),first);program.dispatch(new Finish(),second);
        check(effects[0]==1,"domain targets must not share state");
        program.dispatch(new Finish(),first);check(effects[0]==2,"domain uses the same state machine contract");
        var extra=ResourceLocation.parse("qisplan2_test:other_rule");first.ruleState().write(extra,new CompoundTag());
        check(first.ruleState().read(id).getString("phase").equals("done"),"writing another rule must retain existing state");
        medium[0]=false;check(!program.execute(id,first),"direct component ability must still check its medium");
        CurseManager.clear();
        System.out.println("Component multiple-entry state machines, media, target isolation and curse persistence passed");
    }
}
