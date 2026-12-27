package com.qidate.qisplan2.ghost.module;

import com.qidate.qisplan2.block.entity.AbstractModularGhostBlockEntity;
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
        long tick;
        int layers;
        boolean controlled;
        boolean exposed = true;

        @Override public List<GhostModuleData.Entry> getModules() { return block.getModules(); }
        @Override public boolean autonomousDomains() { return block.autonomousDomains(); }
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

    static void run() {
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
        host.expect(180, 0);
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
        System.out.println("Block domain automatic opening and stacking checks passed");
    }
}
