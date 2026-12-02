package com.qidate.qisplan2.ghost.module.ability.flow;

import com.qidate.qisplan2.ghost.module.event.AbilityAffectEvent;
import java.util.*;
import java.util.function.Consumer;
import java.util.function.DoublePredicate;
import java.util.function.BooleanSupplier;

/** 按世界范围和目标身份直接查询订阅；不遍历所有厉鬼。订阅由所有者显式关闭。 */
public final class GhostAbilityTargetRouter {
    private record Key(Object scope,Object target) {
        @Override public int hashCode(){return 31*System.identityHashCode(scope)+Objects.hashCode(target);}
        @Override public boolean equals(Object other){return other instanceof Key key && scope==key.scope && Objects.equals(target,key.target);}
    }
    private static final Map<Key,List<Consumer<AbilityAffectEvent>>> LISTENERS=new HashMap<>();
    private static final ThreadLocal<Set<Key>> ACTIVE=ThreadLocal.withInitial(HashSet::new);
    private static final ThreadLocal<Set<Object>> DELIVERING=ThreadLocal.withInitial(HashSet::new);
    private GhostAbilityTargetRouter(){}
    /** 结果落地期间不再次执行同一目标的旧保护桥，避免双重扣款。 */
    public static boolean delivering(Object target){return DELIVERING.get().contains(target);}
    /** 已确定目标的结果提交域，嵌套桥不会再抵挡一次。 */
    public static boolean commit(GhostEffectTarget target,BooleanSupplier result){
        boolean added=DELIVERING.get().add(target.identity());
        try{return result.getAsBoolean();}finally{if(added)DELIVERING.get().remove(target.identity());}
    }
    /** 旧世界操作也经目标分配后再落地，保留未被顶替部分的既有效果。 */
    public static boolean deliver(Object scope,GhostEffectTarget target,double intensity,DoublePredicate original){
        if(delivering(target.identity()))return original.test(intensity);
        boolean success=false;
        for(var share:route(scope,target,intensity)){
            if(!share.target().available())continue;
            if(share.target().identity().equals(target.identity())){
                DELIVERING.get().add(target.identity());
                try{success|=original.test(share.intensity());}finally{DELIVERING.get().remove(target.identity());}
            }else success|=share.target().receive(share.intensity());
        }
        return success;
    }

    /** 返回幂等撤销句柄，卸载、重新认证或耗尽时须撤销。 */
    public static Runnable subscribe(Object scope,Object target,Consumer<AbilityAffectEvent> listener){
        var key=new Key(scope,target);LISTENERS.computeIfAbsent(key,k->new ArrayList<>()).add(listener);
        return ()->{var list=LISTENERS.get(key);if(list!=null){list.remove(listener);if(list.isEmpty())LISTENERS.remove(key);}};
    }
    /** 只分配本目标的强度。替代目标不在本次路由递归触发，避免保护者互相顶替。 */
    public static List<AbilityAffectEvent.Share> route(Object scope,GhostEffectTarget target,double intensity){
        var key=new Key(scope,target.identity());var event=new AbilityAffectEvent(target,intensity);
        if(!ACTIVE.get().add(key))return event.shares();
        try {for(var listener:List.copyOf(LISTENERS.getOrDefault(key,List.of()))){
            if(event.remaining()<=0)break;listener.accept(event);
        }}finally{ACTIVE.get().remove(key);}
        return event.shares();
    }
    /** 世界关闭时释放引用，订阅不能泄漏到下一次进入存档。 */
    public static void clear(Object scope){LISTENERS.keySet().removeIf(k->k.scope==scope);}
}
