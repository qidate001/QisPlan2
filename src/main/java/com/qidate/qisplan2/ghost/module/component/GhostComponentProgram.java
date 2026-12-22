package com.qidate.qisplan2.ghost.module.component;

import java.util.*;
import com.qidate.qisplan2.ghost.module.ability.flow.*;
import java.util.function.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.nbt.CompoundTag;
import com.qidate.qisplan2.ghost.module.event.GhostEvent;

/** 模块所属鬼域／诅咒的行为程序；多语义入口和逐刻推进共用各实例的规则状态。 */
public final class GhostComponentProgram<C> {
    /** 媒介直接属于能力，所有调用渠道执行同一个硬性检查。 */
    public record Ability<C>(ResourceLocation id, Predicate<C> medium, GhostAbilityFlow<C> flow) {
        public Ability { Objects.requireNonNull(id);Objects.requireNonNull(medium);Objects.requireNonNull(flow); }

    }
    /**
     * 一条规则可以订阅多个入口，自行决定阶段转移及调用哪些能力。
     * 定义不可存放实例目标或进度；使用 Execution.state/phase/transition 访问当前实例。
     */
    public record Rule<C>(ResourceLocation id, Set<Class<? extends GhostEvent>> events,
            Predicate<C> condition, BiConsumer<Execution<C>,GhostEvent> behavior, Set<ResourceLocation> abilities) {
        public Rule {
            Objects.requireNonNull(id);events=Set.copyOf(events);Objects.requireNonNull(condition);
            Objects.requireNonNull(behavior);abilities=Set.copyOf(abilities);
            if(events.isEmpty())throw new IllegalArgumentException("Component rule requires an input, including tick for ongoing behavior");
        }
        /** 单入口、瞬时调用能力的简写；与状态机规则走同一分发与执行路径。 */
        public Rule(Class<? extends GhostEvent> event,Predicate<C> condition,ResourceLocation ability) {
            this(ResourceLocation.fromNamespaceAndPath(ability.getNamespace(),ability.getPath()+"/on_"+event.getSimpleName().toLowerCase(Locale.ROOT)),
                    Set.of(event),condition,(execution,input)->execution.execute(ability),Set.of(ability));
        }
    }
    /** 当前规则执行端口，不给模块任何来源宿主引用。 */
    public static final class Execution<C> {
        private final GhostComponentProgram<C> program;
        private final Rule<C> rule;
        private final C context;
        private Execution(GhostComponentProgram<C> program,Rule<C> rule,C context){this.program=program;this.rule=rule;this.context=context;}
        /** 本次输入的事实与世界操作接口。 */
        public C context(){return context;}
        /** 只允许调用规则声明使用的能力，媒介仍由能力独立检查。 */
        public boolean execute(ResourceLocation id){
            if(!rule.abilities().contains(id))throw new IllegalArgumentException("Rule did not declare ability: "+id);
            return program.execute(id,context);
        }
        /** 无状态上下文可以执行瞬时规则，但不能偷偷把状态写入全局定义。 */
        private GhostComponentState storage(){
            if(context instanceof GhostComponentContext component)return component.ruleState();
            throw new IllegalStateException("Stateful component rule requires instance storage");
        }
        /** 读取本规则的独立状态。 */
        public CompoundTag state(){return storage().read(rule.id());}
        /** 保存本规则状态。 */
        public void save(CompoundTag state){storage().write(rule.id(),state);}
        /** 未保存阶段时使用 idle，声明者也可以自行从 state 读取不同的初始值。 */
        public String phase(){var state=state();return state.contains("phase")?state.getString("phase"):"idle";}
        /** 在行为程序中显式转换阶段，后续输入读取新阶段；不会绕过能力媒介。 */
        public void transition(String phase){
            if(phase==null||phase.isBlank())throw new IllegalArgumentException("Empty rule phase");
            var state=state();state.putString("phase",phase);save(state);
        }
    }
    private final Map<ResourceLocation,Ability<C>> abilities;
    private final List<Rule<C>> definitions;
    private final Map<Class<?>,List<Rule<C>>> rules;
    private final Map<Class<?>,List<Rule<C>>> routes=new HashMap<>();
    /** 建立订阅索引，校验规则 ID 和能力引用，不为具体厉鬼增加特殊判断。 */
    public GhostComponentProgram(List<Ability<C>> abilities,List<Rule<C>> rules){
        var indexed=new LinkedHashMap<ResourceLocation,Ability<C>>();
        for(var ability:abilities)if(indexed.putIfAbsent(ability.id(),ability)!=null)throw new IllegalArgumentException("Duplicate component ability");
        this.abilities=Collections.unmodifiableMap(indexed);this.definitions=List.copyOf(rules);
        var subscriptions=new HashMap<Class<?>,List<Rule<C>>>();var ids=new HashSet<ResourceLocation>();
        for(var rule:rules){
            if(!ids.add(rule.id()))throw new IllegalArgumentException("Duplicate component rule: "+rule.id());
            if(!indexed.keySet().containsAll(rule.abilities()))throw new IllegalArgumentException("Undeclared component ability");
            for(var event:rule.events())subscriptions.computeIfAbsent(event,k->new ArrayList<>()).add(rule);
        }
        subscriptions.replaceAll((k,v)->List.copyOf(v));this.rules=Map.copyOf(subscriptions);
    }
    /** 空组件没有监听或效果。 */
    public static <C> GhostComponentProgram<C> empty(){return new GhostComponentProgram<>(List.of(),List.of());}
    /** 只读能力声明，媒介包含在各能力内。 */
    public Collection<Ability<C>> abilities(){return abilities.values();}
    /** 只读规则声明，供工具和诊断使用。 */
    public List<Rule<C>> rules(){return definitions;}
    /** 主动调用、规则调用和持续推进均检查所调用能力的媒介。 */
    public boolean execute(ResourceLocation id,C context){
        var ability=abilities.get(id);if(ability==null||!ability.medium().test(context))return false;
        if(context instanceof GhostComponentContext component && (!component.actionAvailable()||component.actionSuppressed()))return false;
        Object owner=context instanceof GhostComponentContext component?component.actionOwner():context;
        Object scope=context instanceof GhostComponentContext component?component.actionScope():context;
        return GhostAbilityActions.start(scope,owner,ability.flow(),context,
                ()->(!(context instanceof GhostComponentContext component)||component.actionAvailable())
                        && ((context instanceof GhostComponentContext component && component.actionSuppressed())||ability.medium().test(context)),
                ()->!(context instanceof GhostComponentContext component)||(component.actionAvailable()&&!component.actionSuppressed()),
                ()->context instanceof GhostComponentContext component && component.actionSuppressed(),success -> {
                    if (success && context instanceof GhostComponentContext component) component.abilitySucceeded();
                },false);
    }
    /** 只查询匹配订阅；同一规则被多个父接口命中时只执行一次，并保持声明顺序。 */
    public void dispatch(GhostEvent event,C context){
        for(var rule:listeners(event.getClass()))if(rule.condition().test(context))rule.behavior().accept(new Execution<>(this,rule,context),event);
    }
    /** 未订阅时无需创建目标上下文或查询宿主压制状态。 */
    public boolean accepts(Class<? extends GhostEvent> type){return !listeners(type).isEmpty();}
    /** 按事件类型缓存路由，不反复扫描声明。 */
    private List<Rule<C>> listeners(Class<?> eventType){
        return routes.computeIfAbsent(eventType,type->{
            var selected=new HashSet<Rule<C>>();var seen=new HashSet<Class<?>>();var pending=new ArrayDeque<Class<?>>();pending.add(type);
            while(!pending.isEmpty()){var next=pending.remove();if(!seen.add(next))continue;selected.addAll(rules.getOrDefault(next,List.of()));if(next.getSuperclass()!=null)pending.add(next.getSuperclass());pending.addAll(List.of(next.getInterfaces()));}
            return definitions.stream().filter(selected::contains).toList();
        });
    }
}
