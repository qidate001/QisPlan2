package com.qidate.qisplan2.ghost.module;

import com.qidate.qisplan2.block.entity.AbstractModularGhostBlockEntity;
import com.qidate.qisplan2.entity.ai.ModuleScheduledGoal;
import com.qidate.qisplan2.ghost.module.ability.GhostAbilityContext;
import com.qidate.qisplan2.ghost.module.ability.DoorKnockParameters;
import com.qidate.qisplan2.ghost.module.ability.GhostInvocationParameters;
import com.qidate.qisplan2.ghost.module.ability.flow.GhostAbilityActions;
import com.qidate.qisplan2.ghost.module.ability.flow.GhostEffectTarget;
import com.qidate.qisplan2.ghost.module.implementation.door.knock.KnockingGhostModule;
import net.minecraft.nbt.CompoundTag;
import com.qidate.qisplan2.ghost.module.ability.GhostAbilityExecutor;
import com.qidate.qisplan2.ghost.module.ability.GhostDomainShortcut;
import com.qidate.qisplan2.ghost.module.composition.GhostModuleComposition;
import com.qidate.qisplan2.ghost.module.host.item.GhostItemModuleHost;
import net.minecraft.world.entity.ai.goal.GoalSelector;
import net.minecraft.util.profiling.InactiveProfiler;
import com.qidate.qisplan2.ghost.module.data.GhostModuleData;
import com.qidate.qisplan2.ghost.module.environment.GhostDomainAccess;
import com.qidate.qisplan2.ghost.module.environment.GhostEnvironment;
import com.qidate.qisplan2.ghost.module.environment.GhostWorldAccess;
import com.qidate.qisplan2.ghost.module.event.ModuleTickEvent;
import com.qidate.qisplan2.ghost.module.implementation.door.GhostDoorModule;
import com.qidate.qisplan2.ghost.module.implementation.eye.GhostEyeModule;
import com.qidate.qisplan2.ghost.module.suppression.GhostSuppressionState;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntityType;

import java.lang.reflect.Proxy;
import java.util.List;

/** 注册表启动后使用真实方块宿主的模块容器和开域许可，模拟世界端口以免依赖游戏存档。 */
final class BlockDomainTest {
    private static final class BlockHost extends AbstractModularGhostBlockEntity {
        BlockHost() {
            super(BlockEntityType.CHEST, BlockPos.ZERO, Blocks.CHEST.defaultBlockState());
            getGhostModuleContainer().addModuleIfAbsent(GhostDoorModule.ID, 20);
            getGhostModuleContainer().addModuleIfAbsent(GhostEyeModule.ID, 100);
        }
    }

    /** 未加载区块的真实方块会被能力执行器拒绝。用接口宿主模拟已加载环境，保留真实规则和技能调用。 */
    private static final class Fixture implements GhostModuleHost, GhostDomainAccess {
        final BlockHost block = new BlockHost();
        GhostModuleHost storage = block;
        long tick;
        int layers;
        boolean controlled;
        boolean exposed = true;

        @Override public List<GhostModuleData.Entry> getModules() { return storage.getModules(); }
        @Override public boolean controlsIntrinsicModules() { return controlled; }
        @Override public GhostSuppressionState suppression(ResourceLocation id) { return GhostSuppressionState.NONE; }
        @Override public boolean exists() { return layers > 0; }
        @Override public int layer() { return layers; }
        @Override public double intensity() { return 12 * Math.pow(3, layers - 1); }
        @Override public boolean setLayer(int value) { layers = value; return true; }

        @Override public GhostEnvironment moduleEnvironment(ResourceLocation id) {
            return (GhostEnvironment) Proxy.newProxyInstance(getClass().getClassLoader(),
                    new Class<?>[]{GhostEnvironment.class}, (proxy, method, args) -> {
                        if (method.getName().equals("exposed")) return exposed;
                        throw new AssertionError(method.getName());
                    });
        }

        @Override public GhostWorldAccess moduleWorld(ResourceLocation id) {
            return (GhostWorldAccess) Proxy.newProxyInstance(getClass().getClassLoader(),
                    new Class<?>[]{GhostWorldAccess.class}, (proxy, method, args) -> switch (method.getName()) {
                        case "gameTime" -> tick;
                        case "domain" -> this;
                        case "canToggleDomain" -> exposed;
                        case "toggleDomain" -> setLayer(exists() ? 0 : 1);
                        default -> throw new AssertionError(method.getName());
                    });
        }

        void expect(long time, int expected) {
            tick = time;
            var session = new com.qidate.qisplan2.ghost.module.influence.GhostInfluenceSession();
            GhostRuleRuntime.dispatchModule(this, moduleEntry(GhostEyeModule.ID), new ModuleTickEvent(), session);
            session.resolveAndApply();
            if (layers != expected) throw new AssertionError("方块鬼眼在 " + tick + " tick 应为 " + expected + " 层，实际 " + layers);
        }
    }

    static void run(net.minecraft.world.item.ItemStack sword) {
        GhostModuleRegistry.register(new GhostDoorModule());
        GhostModuleRegistry.register(new GhostEyeModule());
        var host = new Fixture();
        host.block.setRevival(GhostEyeModule.ID, 11.99);
        host.expect(20, 0);
        host.block.setRevival(GhostEyeModule.ID, 12);
        host.expect(39, 0);
        host.expect(40, 1);
        for (int n = 2; n <= 6; n++) host.expect(20L * (n + 1), n);
        host.expect(160, 6);

        host.layers = 0;
        host.controlled = true;
        host.block.setSleeping(GhostEyeModule.ID, true);
        host.expect(180, 0);
        // 同一个开关，主动请求可用，沉睡规则不可用。
        var module = GhostModuleRegistry.get(GhostEyeModule.ID);
        var toggle = GhostModuleComposition.abilities(host,module).stream()
                .filter(skill -> skill.domainShortcut() == GhostDomainShortcut.TOGGLE).findFirst().orElseThrow();
        var manual = new GhostAbilityContext(host,GhostEyeModule.ID,toggle.getId(),
                GhostAbilityContext.Source.POSSESSION,null,()->{});
        if (!GhostAbilityExecutor.tryExecuteWithResult(manual)
                || host.layers != 1) throw new AssertionError("沉睡不应封锁主动开域");
        host.layers = 0;
        host.block.setSleeping(GhostEyeModule.ID, false);
        host.expect(180, 1);
        host.layers = 0;
        host.controlled = false;
        host.exposed = false;
        host.expect(200, 0);
        host.exposed = true;
        host.block.setSleeping(GhostEyeModule.ID, true);
        host.expect(220, 0);
        host.block.setSleeping(GhostEyeModule.ID, false);
        host.block.setDeadlocked(GhostEyeModule.ID, true);
        host.expect(240, 0);
        host.block.setDeadlocked(GhostEyeModule.ID, false);
        host.expect(260, 1);
        // 实际白板剑组件，世界暴露、时间和开域效果使用与方块相同的模拟端口。
        var item = new GhostItemModuleHost(sword);
        item.addModule(GhostEyeModule.ID,100);
        item.setRevival(GhostEyeModule.ID,12);
        host.storage = item;
        host.layers = 0;
        host.exposed = false;
        host.expect(280,0);
        host.exposed = true;
        host.expect(300,1);
        host.expect(320,2);
        item.setSleeping(GhostEyeModule.ID,true);
        host.expect(340,2);
        item.setSleeping(GhostEyeModule.ID,false);
        host.expect(360,3);
        checkGoalControl();
        checkKnock();
        System.out.println("Block, controlled and held sword domain rules and Goal control passed");
    }

    /** 所有入口都跑真实敲门前摇和结果。严格端口只接受敲击，任何额外的破门操作都会报错。 */
    private static void checkKnock() {
        GhostModuleRegistry.register(new KnockingGhostModule());
        for (var method : GhostAbilityContext.class.getMethods())
            if (method.getReturnType() == GhostAbilityContext.Source.class)
                throw new AssertionError("能力上下文不能公开调用来源");
        class DoorHost implements GhostModuleDataModifier, GhostModuleCustomDataModifier {
            final BlockHost storage = new BlockHost();
            int knocks;
            long time;
            public boolean addModule(ResourceLocation id, double value) { return storage.addModule(id,value); }
            public boolean removeModule(ResourceLocation id) { return storage.removeModule(id); }
            public boolean setIntensity(ResourceLocation id, double value) { return storage.setIntensity(id,value); }
            public boolean setRevival(ResourceLocation id, double value) { return storage.setRevival(id,value); }
            public boolean setSleeping(ResourceLocation id, boolean value) { return storage.setSleeping(id,value); }
            public boolean setDeadlocked(ResourceLocation id, boolean value) { return storage.setDeadlocked(id,value); }
            DoorHost() {
                storage.addModule(KnockingGhostModule.ID, 5);
                storage.setRevival(KnockingGhostModule.ID, 50);
            }
            public List<GhostModuleData.Entry> getModules() { return storage.getModules(); }
            public boolean controlsIntrinsicModules() { return true; }
            public GhostSuppressionState suppression(ResourceLocation id) { return GhostSuppressionState.NONE; }
            public CompoundTag getModuleCustomData(ResourceLocation id) { return storage.getModuleCustomData(id); }
            public boolean setModuleCustomData(ResourceLocation id, CompoundTag tag) { return storage.setModuleCustomData(id, tag); }

            final GhostEffectTarget door = (GhostEffectTarget) Proxy.newProxyInstance(getClass().getClassLoader(),
                    new Class<?>[]{GhostEffectTarget.class}, (proxy, method, args) -> switch (method.getName()) {
                        case "identity" -> BlockPos.ZERO;
                        case "available" -> true;
                        case "receive" -> false;
                        case "knock" -> { knocks++; yield true; }
                        default -> throw new AssertionError("意外门操作 " + method.getName());
                    });
            public GhostWorldAccess moduleWorld(ResourceLocation id) {
                return (GhostWorldAccess) Proxy.newProxyInstance(getClass().getClassLoader(),
                        new Class<?>[]{GhostWorldAccess.class}, (proxy, method, args) -> switch (method.getName()) {
                            case "present", "isDoor", "facePosition" -> true;
                            case "aimedBlock" -> BlockPos.ZERO;
                            case "normalizeDoor" -> args[0];
                            case "surfaceTarget" -> door;
                            case "immobilizeSource", "presentAction" -> null;
                            case "gameTime" -> time;
                            case "hearingTargets" -> 2;
                            default -> throw new AssertionError("意外世界操作 " + method.getName());
                        });
            }
        }
        var host = new DoorHost();
        var sources = GhostAbilityContext.Source.values();
        // 每个入口各测一次首用和一次跨入口连用，恰好 200 tick 时按首用计算。
        for (int i = 0; i < sources.length * 2; i++) {
            boolean reuse = i % 2 != 0;
            var source = sources[(i / 2 + (reuse ? 1 : 0)) % sources.length];
            host.time += reuse ? 199 : 200;
            host.setRevival(KnockingGhostModule.ID, 10);
            double expected = 10 + (reuse ? 30 : 10) + 2 * 2;
            boolean aimed = source == GhostAbilityContext.Source.POSSESSION;
            host.storage.setSleeping(KnockingGhostModule.ID, aimed);
            var c = new GhostAbilityContext(host, KnockingGhostModule.ID, KnockingGhostModule.KNOCK,
                    source, source == GhostAbilityContext.Source.RULE ? new ModuleTickEvent() : null,
                    () -> {}, aimed ? new GhostInvocationParameters(null) : new DoorKnockParameters(BlockPos.ZERO));
            if (aimed && c.parameters() != null) throw new AssertionError("敲门不应收到交互者参数");
            int before = host.knocks;
            var attack = new GhostAbilityContext(host, KnockingGhostModule.ID, KnockingGhostModule.ATTACK,
                    source, c.event());
            if (attack.getAbility().getStimulation(attack).revivalAmount() != 0.01)
                throw new AssertionError("一次性能力不能因为来源或事件变化而被折算成维持消耗 " + source);
            if (c.getAbility().getStimulation(c).revivalAmount() != expected - 10)
                throw new AssertionError("预览敲门代价错误 " + source);
            if (!GhostAbilityExecutor.tryExecute(c)) throw new AssertionError("敲门被拒绝 " + source);
            if (host.moduleEntry(KnockingGhostModule.ID).revival() != expected)
                throw new AssertionError("敲门应在接受时按同一公式结算 " + source);
            for (int tick = 0; tick < 9; tick++) GhostAbilityActions.tick(host);
            if (host.knocks != before) throw new AssertionError("前摇提前敲门");
            GhostAbilityActions.tick(host);
            if (host.moduleEntry(KnockingGhostModule.ID).revival() != expected)
                throw new AssertionError("敲门完成时重复结算 " + source);
            if (host.knocks != before + 1 || GhostAbilityActions.occupied(host))
                throw new AssertionError("应只敲一次并释放身体 " + source);
        }
        System.out.println("Knock isolation, wind-up and shared revival costs across all invocation paths passed");
    }

    /** 真实 GoalSelector 需要在活动窗口关闭时停止，重新可用后再启动。 */
    private static void checkGoalControl() {
        var host = new Fixture();
        host.controlled = true;
        host.block.setRevival(GhostEyeModule.ID,80);
        class Counter extends GhostRuleTask {
            int starts, ticks, stops, probes;
            public boolean canUse() { probes++; return true; }
            public void start() { starts++; }
            public void tick() { ticks++; }
            public void stop() { stops++; }
        }
        var task = new Counter();
        var selector = new GoalSelector(() -> InactiveProfiler.INSTANCE);
        var ruleId = ResourceLocation.parse("qisplan2:test/activity");
        task.bind(GhostRule.autonomous(ruleId, services -> List.of(task)));
        var goal = new ModuleScheduledGoal(host,GhostEyeModule.ID,0,task,
                List::of, () -> true, () -> host.tick);
        selector.addGoal(1, goal);
        if (goal.activity() != null) throw new AssertionError("未启动的任务不应显示为运行中");
        for (host.tick = 0; host.tick < 200; host.tick++) selector.tick();
        if (task.ticks != 20 || task.starts != 1) throw new AssertionError("80% 应有一个完整的行动窗口");
        host.block.setRevival(GhostEyeModule.ID,95);
        selector.tick();
        int probes = task.probes;
        var snapshot = goal.activity();
        if (snapshot == null || !ruleId.equals(snapshot.rule()) || !GhostEyeModule.ID.equals(snapshot.module())
                || !snapshot.equals(goal.activity()) || probes != task.probes)
            throw new AssertionError("F4 只读任务快照不得探测行为");
        host.block.setDeadlocked(GhostEyeModule.ID,true);
        host.tick++;
        selector.tick();
        if (goal.activity() != null || task.ticks != 21 || task.starts != task.stops) throw new AssertionError("死机须归还控制");
    }
}
