package com.qidate.qisplan2.ghost.module.ability.flow;

import java.util.*;
import java.util.function.*;

/** 模块、鬼域、诅咒共用的能力三段定义。目标查询与结果提交各自独立。 */
public record GhostAbilityFlow<C>(GhostAbilityBehavior<C> behavior,
        Function<C,List<GhostEffectTarget>> targets, Result<C> result, ToDoubleFunction<C> intensity) {
    public GhostAbilityFlow {
        Objects.requireNonNull(behavior);Objects.requireNonNull(targets);Objects.requireNonNull(result);Objects.requireNonNull(intensity);
    }
    /** 默认一单位强度，显式灵异效果应声明自身强度。 */
    public GhostAbilityFlow(GhostAbilityBehavior<C> behavior,Function<C,List<GhostEffectTarget>> targets,Result<C> result){this(behavior,targets,result,c->1);}
    /** 结果只收到已确定的目标，不负责再寻找或替换目标。 */
    @FunctionalInterface public interface Result<C> { boolean apply(C context, GhostEffectTarget target, double intensity); }
    /** 单次调用的状态；不放入共享能力定义。 */
    public static final class Progress {
        private long ticks;
        private boolean interrupted;
        private boolean suppressed;
        private boolean interruptionPresented;
        /** 已实际推进的行为 tick 数，干扰时不会增加。 */
        public long ticks(){return ticks;}
        /** 外部干扰是否阻止本次行为继续推进。 */
        public boolean interrupted(){return interrupted || suppressed;}
        /** 设置或解除干扰；不会丢弃行为和身体占用。 */
        public void interrupt(boolean value){interrupted=value;if(!interrupted())interruptionPresented=false;}
        /** 压制与其他干扰独立记录，解除其中一个不能清除另一个。 */
        private void suppress(boolean value){suppressed=value;if(!interrupted())interruptionPresented=false;}
    }
    /** 作用于调用自身而非世界对象的管理能力使用此目标。 */
    public static final GhostEffectTarget LOCAL = new GhostEffectTarget(){
        public Object identity(){return this;}
        public boolean available(){return true;}
    };
    /** 活跃会话是唯一可变运行对象；调用者负责安排推进和生命周期取消。 */
    public static final class Session<C> {
        private final GhostAbilityFlow<C> flow;
        private final C context;
        private final BooleanSupplier valid;
        private final BooleanSupplier resultValid;
        private final BooleanSupplier suppressed;
        private final Consumer<Boolean> completion;
        private final Progress progress=new Progress();
        private boolean closed, succeeded;
        private Object scope;
        public Session(GhostAbilityFlow<C> flow,C context,BooleanSupplier valid,Consumer<Boolean> completion){
            this(flow,context,valid,valid,completion);
        }
        /** 行为可以合法改变媒介（例如关门）；结果阶段仅复核来源生命周期。 */
        public Session(GhostAbilityFlow<C> flow,C context,BooleanSupplier valid,BooleanSupplier resultValid,Consumer<Boolean> completion){
            this(flow,context,valid,resultValid,()->false,completion);
        }
        /** 压制暂停会话；生命周期失效仍由 valid 独立取消。 */
        public Session(GhostAbilityFlow<C> flow,C context,BooleanSupplier valid,BooleanSupplier resultValid,
                BooleanSupplier suppressed,Consumer<Boolean> completion){
            this.flow=flow;this.context=context;this.valid=valid;this.resultValid=resultValid;this.suppressed=suppressed;this.completion=completion;
        }
        /** 绑定调度范围；无世界的纯逻辑测试可不绑定。 */
        public void scope(Object scope){this.scope=scope;}
        /** 诊断与干扰者只操作该调用的状态，不能修改共享定义。 */
        public Progress progress(){return progress;}
        C context() { return context; }
        /** 已结束会话不再推进或重放结果。 */
        public boolean closed(){return closed;}
        /** 是否至少成功提交了一个结果。 */
        public boolean succeeded(){return succeeded;}
        /** 一个步骤：行为完成才查询目标，查询完成才提交结果。 */
        public void advance(){
            if(closed)return;
            try {
                if(!valid.getAsBoolean()){close(false);return;}
                progress.suppress(suppressed.getAsBoolean());
                flow.behavior.maintain(context,progress);
                if(progress.interrupted()){if(!progress.interruptionPresented){progress.interruptionPresented=true;flow.behavior.interrupted(context,progress);}return;}
                var step=Objects.requireNonNull(flow.behavior.advance(context,progress));
                if(step==GhostAbilityBehavior.Step.CANCELLED){close(false);return;}
                if(step==GhostAbilityBehavior.Step.INTERRUPTED){progress.interrupt(true);progress.interruptionPresented=true;flow.behavior.interrupted(context,progress);return;}
                if(step==GhostAbilityBehavior.Step.RUNNING){progress.ticks++;return;}
                var selected=List.copyOf(flow.targets.apply(context));
                // 同一目标只提交一次；防止范围查询返回重复对象造成双重消耗。
                var seen=new HashSet<Object>();
                for(var target:selected){
                    if(!resultValid.getAsBoolean())break;
                    if(target.available()&&seen.add(target.identity())) {
                        double strength=flow.intensity.applyAsDouble(context);
                        if(target==LOCAL)succeeded|=flow.result.apply(context,target,strength);
                        else for(var share:GhostAbilityTargetRouter.route(scope,target,strength))
                            if(share.target().available())succeeded|=GhostAbilityTargetRouter.commit(share.target(),()->share.target().receive(share.intensity()) || flow.result.apply(context,share.target(),share.intensity()));
                    }
                }
                close(succeeded);
            } catch(RuntimeException|Error error){
                try {close(false);}catch(RuntimeException|Error cleanup){error.addSuppressed(cleanup);}
                throw error;
            }
        }
        /** 取消也必须解除占用，不能永久遗留一个失去宿主的行为。 */
        public void cancel(){close(false);}
        private void close(boolean success){
            if(closed)return;closed=true;succeeded=success;
            try {flow.behavior.finish(context,success);}finally{completion.accept(success);}
        }
    }
}
