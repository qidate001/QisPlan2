package com.qidate.qisplan2.ghost.module;
import net.minecraft.nbt.CompoundTag;
import com.qidate.qisplan2.ghost.module.form.GhostParts;
import java.util.function.Consumer;
import com.qidate.qisplan2.ghost.module.host.painting.PaintingWorlds;
import com.qidate.qisplan2.ghost.module.implementation.painting.GhostPaintingModule;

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
import com.qidate.qisplan2.ghost.module.form.GhostPhysicalForm;

/**
 * 厉鬼模块注册表。
 *
 * 负责将模块 ID 映射到对应的模块实现。
 */
public final class GhostModuleRegistry {

    private static final Map<ResourceLocation, GhostModule> MODULES =
            new LinkedHashMap<>();

    // 原版方块的状态集合在构造时确定。所有外壳消费者共用同一份有序快照。
    private static Map<ResourceLocation,GhostPhysicalForm> physicalForms;

    public static synchronized Map<ResourceLocation,GhostPhysicalForm> freezePhysicalForms() {
        if (physicalForms == null) {
            var forms = new TreeMap<ResourceLocation,GhostPhysicalForm>();
            for (var module : MODULES.values()) {
                var physical = module.form().physical();
                if (physical.listing() != GhostPhysicalForm.Listing.NONE) forms.put(module.getId(),physical);
            }
            physicalForms = Collections.unmodifiableMap(forms);
        }
        return physicalForms;
    }

    // 形态是不可变声明，强度热路径不重复构造外观和资源列表。
    private static final Map<ResourceLocation, GhostParts> MULTIPART = new HashMap<>();

    public static GhostParts parts(ResourceLocation id) {
        return MULTIPART.getOrDefault(id, GhostParts.SINGLE);
    }

    private record Migration(ResourceLocation id,Consumer<CompoundTag> convert){}
    private static final Map<ResourceLocation,Migration> LEGACY=new HashMap<>();
    private static final Set<String> LEGACY_KEYS=new HashSet<>();

    /** 旧编号仅在读取实例时转换，不参与模块列表、订阅、技能和命令补全。 */
    public static void migrateFrom(ResourceLocation oldId,ResourceLocation id,Consumer<CompoundTag> convert){
        LEGACY.put(oldId,new Migration(id,convert));
        LEGACY_KEYS.add(oldId.toString());
    }
    public static boolean isLegacy(String id){return LEGACY_KEYS.contains(id);}
    public static ResourceLocation migrate(ResourceLocation oldId,CompoundTag data){
        var migration=LEGACY.get(oldId);
        if(migration==null)return oldId;
        migration.convert().accept(data);
        return migration.id();
    }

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
    public static synchronized void register(GhostModule module) {
        Objects.requireNonNull(module, "module");

        ResourceLocation id = Objects.requireNonNull(
                module.getId(),
                "module id"
        );

        if (physicalForms != null && module.form().physical().listing() != GhostPhysicalForm.Listing.NONE)
            throw new IllegalStateException("Physical forms already frozen, register before host initialization: " + id);
        if (MODULES.containsKey(id)) {
            throw new IllegalStateException(
                    "Duplicate ghost module ID: " + id
            );
        }

        if (!Double.isFinite(module.unlockPercent()) || module.unlockPercent() < 0 || module.unlockPercent() > 100
                || !Double.isFinite(module.getMaxRevival()) || module.getMaxRevival() <= 0
                || !Double.isFinite(module.suppressedRevivalLossPerSecond()) || module.suppressedRevivalLossPerSecond() < 0
                || !Double.isFinite(module.dormantRecoveryPerSecond()) || module.dormantRecoveryPerSecond() <= 0
                || !Double.isFinite(module.getNaturalRevivalRate()) || module.getNaturalRevivalRate() < 0)
            throw new IllegalArgumentException("Invalid revival settings for " + id);
        CurseRegistry.validate(module);
        GhostEventSubscriptions.register(module);
        var parts = module.form().parts();
        if (parts != GhostParts.SINGLE) MULTIPART.put(id, parts);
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
        register(new GhostPaintingModule(PaintingWorlds::derivatives));
        GhostPaintingModule.registerMigration();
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
