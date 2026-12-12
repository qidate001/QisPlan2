package com.qidate.qisplan2.ghost.module;

import com.qidate.qisplan2.ghost.module.implementation.porcelain.GhostPorcelainModule;
import com.qidate.qisplan2.ghost.module.implementation.tombstone.GhostTombstoneModule;
import com.qidate.qisplan2.ghost.curse.CurseRegistry;

import com.qidate.qisplan2.ghost.module.implementation.*;
import com.qidate.qisplan2.ghost.module.implementation.candle.RedGhostCandleModule;
import com.qidate.qisplan2.ghost.module.implementation.candle.WhiteGhostCandleModule;
import com.qidate.qisplan2.ghost.module.implementation.calling.CallingGhostModule;
import com.qidate.qisplan2.ghost.module.implementation.divinationslip.GhostDivinationSlipModule;
import com.qidate.qisplan2.ghost.module.implementation.door.close.ClosingGhostModule;
import com.qidate.qisplan2.ghost.module.implementation.door.GhostDoorModule;
import com.qidate.qisplan2.ghost.module.implementation.door.GhostDoorPlateModule;
import com.qidate.qisplan2.ghost.module.implementation.door.open.OpeningGhostModule;
import com.qidate.qisplan2.ghost.module.implementation.eye.GhostEyeModule;
import com.qidate.qisplan2.ghost.module.implementation.door.knock.KnockingGhostModule;
import com.qidate.qisplan2.ghost.module.implementation.mist.GhostMistModule;
import com.qidate.qisplan2.ghost.module.implementation.fire.GhostFireModule;
import com.qidate.qisplan2.ghost.module.implementation.nightwanderer.NightWandererModule;
import java.util.*;

import com.qidate.qisplan2.ghost.module.implementation.umbrella.GhostUmbrellaModule;
import net.minecraft.resources.ResourceLocation;

/**
 * 厉鬼模块注册表。
 *
 * 负责将模块 ID 映射到对应的模块实现。
 */
public final class GhostModuleRegistry {

    private static final Map<ResourceLocation, GhostModule> MODULES =
            new LinkedHashMap<>();

    public static Set<ResourceLocation> ids() {
        return Collections.unmodifiableSet(MODULES.keySet());
    }

    private GhostModuleRegistry() {
    }

    /**
     * 注册一个厉鬼模块。
     *
     * 同一个 ID 不允许重复注册。
     */
    public static void register(GhostModule module) {
        Objects.requireNonNull(module, "module");

        ResourceLocation id = Objects.requireNonNull(
                module.getId(),
                "module id"
        );

        if (MODULES.containsKey(id)) {
            throw new IllegalStateException(
                    "Duplicate ghost module ID: " + id
            );
        }

        CurseRegistry.validate(module);
        GhostEventSubscriptions.register(module);
        MODULES.put(id, module);
    }

    /**
     * 根据 ID 获取模块。
     *
     * 未注册时返回 null。
     */
    public static GhostModule get(ResourceLocation id) {
        return MODULES.get(id);
    }

    /**
     * 判断指定 ID 是否已经注册。
     */
    public static boolean contains(ResourceLocation id) {
        return MODULES.containsKey(id);
    }

    /**
     * 获取所有已注册模块的只读视图。
     */
    public static Collection<GhostModule> getAll() {
        return Collections.unmodifiableCollection(
                MODULES.values()
        );
    }

    /**
     * 注册内置厉鬼模块。
     *
     * 在模组初始化阶段调用一次。
     */
    public static void bootstrap() {
        register(new UntouchableGhostModule());
        register(new OpeningGhostModule());
        register(new ClosingGhostModule());
        register(new KnockingGhostModule());
        register(new NightWandererModule());
        register(new CallingGhostModule());
        register(new GhostMistModule());
        register(new GhostFireModule());
        register(new GhostEyeModule());
        register(new GhostUmbrellaModule());
        register(new RedGhostCandleModule());
        register(new WhiteGhostCandleModule());
        register(new GhostStoneBricksModule());
        register(new GhostCarpetModule());
        register(new GhostDoorModule());
        register(new GhostStoveModule());
        register(new GhostBookModule());
        register(new CoffinNailModule());
        register(new DeathCurseSwordModule());
        register(new GhostDoorPlateModule());
        register(new GhostGrassModule());
        register(new GhostShroudModule());
        register(new InvisibleGhostModule());
        register(new GhostTombstoneModule());
        register(new GhostPorcelainModule());
        register(new GhostDivinationSlipModule());
        register(new GhostPianoModule());
    }
}
