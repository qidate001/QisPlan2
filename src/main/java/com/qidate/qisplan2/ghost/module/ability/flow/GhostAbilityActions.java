package com.qidate.qisplan2.ghost.module.ability.flow;

import java.util.*;
import java.util.function.*;

/** 只调度仍在运行的能力。身体占用以实际宿主身份为键，与模块种类无关。 */
public final class GhostAbilityActions {
    private record Running(Object scope,Object owner,boolean body,GhostAbilityFlow.Session<?> session) {}
    private static final List<Running> ACTIVE=new ArrayList<>();
    private GhostAbilityActions(){}
    /** 只有调度器能取回原始身份，用于共享占用和按服务器推进。 */
    private static final class Key {
        private final Object value;
        private Key(Object value){this.value=value;}
        @Override public int hashCode(){return Objects.hashCode(value);}
        @Override public boolean equals(Object other){return other instanceof Key key && Objects.equals(value,key.value);}
    }
    public static Object opaqueKey(Object value){return new Key(value);}
    private static Object unwrap(Object value){return value instanceof Key key?key.value:value;}

    /** 同一宿主的占用能力互斥；不占身体的能力可以并行。 */
    public static boolean occupied(Object owner){return ACTIVE.stream().anyMatch(a->a.owner.equals(owner)&&a.body&&!a.session.closed());}
    /** 返回只读当前会话，供统一诊断与干扰入口使用。 */
    public static List<GhostAbilityFlow.Progress> current(Object owner){return ACTIVE.stream().filter(a->a.owner.equals(owner)&&!a.session.closed()).map(a->a.session.progress()).toList();}
    /** 仅投影活跃行为的诊断值，不把可变会话交给界面。 */
    public record Activity(String ability, boolean body, boolean interrupted, long ticks) {}
    public static List<Activity> activities(Object owner) {
        var result = new ArrayList<Activity>();
        for (var action : ACTIVE) {
            if (!action.owner.equals(owner) || action.session.closed()) continue;
            var progress = action.session.progress();
            String id = action.session.context() instanceof com.qidate.qisplan2.ghost.module.ability.GhostAbilityContext c
                    ? c.abilityId().toString() : "-";
            result.add(new Activity(id, action.body, progress.interrupted(), progress.ticks()));
        }
        return List.copyOf(result);
    }

    /** 接受调用后立即推进首步；尚未结束的会话才保留在活动队列。 */
    public static <C> boolean start(Object scope,Object owner,GhostAbilityFlow<C> flow,C context,
            BooleanSupplier valid,Consumer<Boolean> completion,boolean requireSuccess){
        return start(scope, owner, flow, context, valid, valid, completion, requireSuccess);
    }
    /** 行为完成后可能改变媒介（例如已关门），提交时只复核仍需成立的条件。 */
    public static <C> boolean start(Object scope,Object owner,GhostAbilityFlow<C> flow,C context,
            BooleanSupplier valid,BooleanSupplier resultValid,Consumer<Boolean> completion,boolean requireSuccess){
        return start(scope,owner,flow,context,valid,resultValid,()->false,completion,requireSuccess);
    }
    /** 压制许可只暂停已开始的行为，不释放身体或重新收取启动代价。 */
    public static <C> boolean start(Object scope,Object owner,GhostAbilityFlow<C> flow,C context,
            BooleanSupplier valid,BooleanSupplier resultValid,BooleanSupplier suppressed,Consumer<Boolean> completion,boolean requireSuccess){
        owner=unwrap(owner);
        scope=unwrap(scope);
        if (flow.behavior().occupiesBody()&&occupied(owner))return false;
        var session = new GhostAbilityFlow.Session<>(flow,context,valid,resultValid,suppressed,completion);
        session.scope(scope);
        var running = new Running(scope,owner,flow.behavior().occupiesBody(),session);
        ACTIVE.add(running);
        try {session.advance(); return !session.closed() || !requireSuccess || session.succeeded();}
        finally {if(session.closed())ACTIVE.remove(running);}
    }
    /** 每服务器仅推进活动队列；空闲宿主没有额外遍历。 */
    public static void tick(Object scope){
        for(var action:List.copyOf(ACTIVE))if(action.scope==scope){
            try {action.session.advance();}finally{if(action.session.closed())ACTIVE.remove(action);}
        }
    }
    /** 服务器退出时取消全部未完成行为，不执行尚未提交的结果。 */
    public static void clear(Object scope){
        GhostAbilityTargetRouter.clear(scope);
        RuntimeException failure=null;
        for(var action:List.copyOf(ACTIVE))if(action.scope==scope){
            try{action.session.cancel();}
            catch(RuntimeException error){if(failure==null)failure=error;else failure.addSuppressed(error);}
            finally{ACTIVE.remove(action);}
        }
        if(failure!=null)throw failure;
    }
}
