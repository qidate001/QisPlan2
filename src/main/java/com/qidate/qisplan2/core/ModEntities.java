package com.qidate.qisplan2.core;

import com.qidate.qisplan2.entity.CityNpc;
import com.qidate.qisplan2.entity.ModularGhostEntity;
import com.qidate.qisplan2.entity.CallingGhostEntity;
import com.qidate.qisplan2.entity.KnockingGhostEntity;
import com.qidate.qisplan2.entity.TestGeckoEntity;
import com.qidate.qisplan2.entity.painting.GhostPaintingEntity;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.neoforged.neoforge.registries.DeferredHolder;

import java.util.function.Supplier;

import static com.qidate.qisplan2.QisPlan2.MODID;
import static com.qidate.qisplan2.core.ModRegistries.ENTITY_TYPES;

public class ModEntities {

    /** 人间都市的普通路人，由街道补充逻辑生成。 */
    public static final DeferredHolder<EntityType<?>, EntityType<CityNpc>> NPC =
            ENTITY_TYPES.register("npc", () -> EntityType.Builder.<CityNpc>of(CityNpc::new, MobCategory.CREATURE)
                    .sized(0.6F, 1.8F).clientTrackingRange(8)
                    .build(ResourceLocation.fromNamespaceAndPath(MODID, "npc").toString()));

    private ModEntities(){}

    public static void init() {
        /*
         * 故意留空。
         *
         * 调用这个方法本身，就会强制 JVM
         * 在正确的时机完成 ModEntities 的静态初始化。
         */
    }

    // 所有已迁移的实体厉鬼共用此实体类型，具体身份与行为由其模块决定。
    public static final DeferredHolder<EntityType<?>, EntityType<ModularGhostEntity>> MODULAR_GHOST =
            ENTITY_TYPES.register(
                    "modular_ghost",
                    () -> EntityType.Builder
                            .of(
                                    ModularGhostEntity::new,
                                    MobCategory.MONSTER
                            )
                            .sized(
                                    0.6F,
                                    1.95F
                            )
                            .clientTrackingRange(8)
                            .updateInterval(3)
                            .build(
                                    ResourceLocation
                                            .fromNamespaceAndPath(
                                                    MODID,
                                                    "modular_ghost"
                                            )
                                            .toString()
                            )
            );

    /** 独特外观类型只决定模型与默认模块，不替代通用 modular_ghost 宿主。 */
    public static final DeferredHolder<EntityType<?>,EntityType<CallingGhostEntity>> CALLING_GHOST =
            ENTITY_TYPES.register("calling_ghost", () -> EntityType.Builder.<CallingGhostEntity>of(
                    CallingGhostEntity::new, MobCategory.MONSTER)
                    .sized(0.6F,1.95F).clientTrackingRange(8).updateInterval(3)
                    .build(ResourceLocation.fromNamespaceAndPath(MODID,"calling_ghost").toString()));

    public static final DeferredHolder<EntityType<?>,EntityType<KnockingGhostEntity>> KNOCKING_GHOST =
            ENTITY_TYPES.register("knocking_ghost", () -> EntityType.Builder.<KnockingGhostEntity>of(
                    KnockingGhostEntity::new, MobCategory.MONSTER)
                    .sized(0.6F,1.95F).clientTrackingRange(8).updateInterval(3)
                    .build(ResourceLocation.fromNamespaceAndPath(MODID,"knocking_ghost").toString()));

    // 鬼画
    public static final DeferredHolder<EntityType<?>, EntityType<GhostPaintingEntity>> GHOST_PAINTING =
            ENTITY_TYPES.register(
                    "ghost_painting",
                    () -> EntityType.Builder.<GhostPaintingEntity>of(
                                    GhostPaintingEntity::new,
                                    MobCategory.MISC
                            )
                            .clientTrackingRange(10)
                            .updateInterval(1)
                            .build(
                                    "qisplan2:ghost_painting"
                            )
            );

    // GeckoLib 测试实体
    public static final DeferredHolder<EntityType<?>, EntityType<TestGeckoEntity>> TEST_GECKO =
            ENTITY_TYPES.register(
                    "test_gecko",
                    () -> EntityType.Builder
                            .of(TestGeckoEntity::new, MobCategory.MISC)
                            .sized(0.6F, 1.8F)
                            .clientTrackingRange(8)
                            .updateInterval(3)
                            .build(
                                    ResourceLocation.fromNamespaceAndPath(
                                            MODID,
                                            "test_gecko"
                                    ).toString()
                            )
            );
}
