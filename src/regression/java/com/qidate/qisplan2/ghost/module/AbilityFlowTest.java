package com.qidate.qisplan2.ghost.module;

import com.qidate.qisplan2.ghost.module.ability.flow.*;
import java.util.*;

/** 验证三段顺序、身体互斥、干扰恢复、目标分流和异常释放，不依赖世界或具体厉鬼。 */
public final class AbilityFlowTest {
    private AbilityFlowTest(){}
    private static void check(boolean value,String message){if(!value)throw new AssertionError(message);}
    private record Target(String identity) implements GhostEffectTarget {public boolean available(){return true;}}
    public static void run(){
        Object scope=new Object(),owner=new Object();var events=new ArrayList<String>();
        var original=new Target("original");var substitute=new Target("substitute");
        var flow=new GhostAbilityFlow<String>(new GhostAbilityBehavior<>(){
            public boolean occupiesBody(){return true;}
            public Step advance(String context,GhostAbilityFlow.Progress progress){events.add("behavior");return progress.ticks()>=1?Step.READY:Step.RUNNING;}
            public void interrupted(String context,GhostAbilityFlow.Progress progress){events.add("interrupted");}
            public void finish(String context,boolean complete){events.add("finish");}
        },c->{events.add("targets");return List.of(original);},(c,t,strength)->{events.add(t.identity()+":"+strength);return true;},c->100);
        var unsubscribe=GhostAbilityTargetRouter.subscribe(scope,original.identity(),e->e.redirect(substitute,30));
        check(GhostAbilityActions.start(scope,owner,flow,"test",()->true,ok->events.add("settled"),true),"accepted async action");
        check(GhostAbilityActions.occupied(owner),"running behavior owns body");
        check(!GhostAbilityActions.start(scope,owner,flow,"test",()->true,ok->{},true),"second body action rejected");
        var progress=GhostAbilityActions.current(owner).getFirst();progress.interrupt(true);
        GhostAbilityActions.tick(scope);GhostAbilityActions.tick(scope);
        check(!events.contains("targets")&&progress.ticks()==1,"interrupted action cannot query target or advance");
        check(Collections.frequency(events,"interrupted")==1,"interruption presentation occurs on transition");
        progress.interrupt(false);GhostAbilityActions.tick(scope);
        check(events.indexOf("targets")>events.indexOf("behavior"),"target query follows behavior");
        check(events.contains("substitute:30.0")&&events.contains("original:70.0"),"partial redirect conserves intensity");
        check(!GhostAbilityActions.occupied(owner)&&Collections.frequency(events,"settled")==1,"complete releases body and settles once");
        unsubscribe.run();
        var crash=new GhostAbilityFlow<String>(new GhostAbilityBehavior<>(){
            public boolean occupiesBody(){return true;}
            public Step advance(String c,GhostAbilityFlow.Progress p){throw new IllegalStateException("expected");}
        },c->List.of(original),(c,t,i)->true);
        try{GhostAbilityActions.start(scope,owner,crash,"test",()->true,ok->{},false);throw new AssertionError("expected exception");}catch(IllegalStateException expected){}
        check(!GhostAbilityActions.occupied(owner),"exception releases body");
        double[] reserve={30},delivered={0};int[] received={0};
        var resource=new GhostEffectTarget(){
            public Object identity(){return "finite";}
            public boolean available(){return reserve[0]>0;}
            public boolean receive(double amount){check(amount<=reserve[0],"cannot overspend");reserve[0]-=amount;received[0]++;return true;}
        };
        var finiteSubscription=GhostAbilityTargetRouter.subscribe(scope,original.identity(),event->event.redirect(resource,Math.min(reserve[0],event.remaining())));
        var range=new GhostAbilityFlow<String>(GhostAbilityBehavior.instant(),c->List.of(original,substitute,original),
                (c,target,strength)->{delivered[0]+=strength;return true;},c->100);
        GhostAbilityActions.start(scope,owner,range,"test",()->true,ok->{},true);
        check(reserve[0]==0&&received[0]==1&&delivered[0]==170,"30 redirected, 70 original, other target 100, duplicate excluded");
        finiteSubscription.run();
        var empty=new GhostAbilityFlow<String>(GhostAbilityBehavior.instant(),c->List.of(),(c,target,strength)->{throw new AssertionError("empty target must not execute result");});
        check(!GhostAbilityActions.start(scope,owner,empty,"test",()->true,ok->{},true),"empty selection has no successful result");
        boolean[] alive={true};int[] cancelled={0};
        var waiting=new GhostAbilityFlow<String>(new GhostAbilityBehavior<>(){
            public boolean occupiesBody(){return true;}
            public Step advance(String c,GhostAbilityFlow.Progress progress){return Step.RUNNING;}
            public void finish(String c,boolean completed){check(!completed,"invalidated action cannot succeed");cancelled[0]++;}
        },c->{throw new AssertionError("cancelled behavior cannot select targets");},(c,t,i)->true);
        GhostAbilityActions.start(scope,owner,waiting,"test",()->alive[0],ok->{},true);
        alive[0]=false;GhostAbilityActions.tick(scope);
        check(cancelled[0]==1&&!GhostAbilityActions.occupied(owner),"lifecycle invalidation releases body once");
        GhostAbilityActions.start(scope,owner,waiting,"test",()->true,ok->{},true);
        GhostAbilityActions.clear(scope);
        check(cancelled[0]==2&&!GhostAbilityActions.occupied(owner),"server shutdown cancels pending body action");
        GhostAbilityActions.clear(scope);
        System.out.println("Ability behavior, interruption, ownership, target redirect and cleanup checks passed");
    }
}
