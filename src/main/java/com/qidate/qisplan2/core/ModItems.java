package com.qidate.qisplan2.core;

import com.mojang.serialization.Codec;
import com.qidate.qisplan2.item.*;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.*;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;

import java.util.List;

import static com.qidate.qisplan2.QisPlan2.MODID;
import static com.qidate.qisplan2.core.ModEntities.*;
import static com.qidate.qisplan2.core.ModRegistries.*;

public class ModItems {

    private ModItems() {}

    public static void init() {
        /*
         * 故意留空。
         *
         * 调用这个方法本身，就会强制 JVM
         * 在正确的时机完成 ModItems 的静态初始化。
         */
    }

    public static final DeferredItem<GhostBlankSword> GHOST_BLANK_SWORD =
            ITEMS.register("ghost_blank_sword", GhostBlankSword::new);

    // 所有动态外壳共用同一物品注册名。
    public static final DeferredItem<ModularGhostItem> MODULAR_GHOST_ITEM =
            ITEMS.register("modular_ghost_item", () -> new ModularGhostItem(ModBlocks.MODULAR_GHOST_BLOCK.get(),new Item.Properties()));

    static {
        // 仅用于旧存档解析，不再为每个预设注册一个物品。
        for (var preset:GhostPreset.values()) if (preset!=GhostPreset.EMPTY && preset!=GhostPreset.EMPTY_BLOCK && preset.id().getNamespace().equals("qisplan2"))
            ITEMS.addAlias(preset.id(),MODULAR_GHOST_ITEM.getId());
    }

    // 鬼金币
    public static final DeferredItem<GhostCoin> GHOST_COIN =
            ITEMS.register(
                    "ghost_coin",
                    () -> new GhostCoin(new Item.Properties())
            );

    // 鬼石指
    public static final DeferredItem<Item> GHOST_STONE_FINGER =
            ITEMS.registerSimpleItem(
                    "ghost_stone_finger"
            );

    // 香火灰
    public static final DeferredItem<Item> INCENSE_ASH =
            ITEMS.registerSimpleItem(
                    "incense_ash"
            );

    // 黄金棍
    public static final DeferredItem<Item> GOLDEN_ROD =
            ITEMS.registerSimpleItem(
                    "golden_rod"
            );

    // 鬼伞
    public static final DeferredHolder<
            DataComponentType<?>,
            DataComponentType<Boolean>
            > GHOST_UMBRELLA_OPEN =
            DATA_COMPONENTS.register(
                    "ghost_umbrella_open",
                    () -> DataComponentType.<Boolean>builder()
                            .persistent(Codec.BOOL)
                            .networkSynchronized(
                                    ByteBufCodecs.BOOL
                            )
                            .build()
            );

    // 鬼白粥
    public static final DeferredItem<GhostWhitePorridgeItem>
            GHOST_WHITE_PORRIDGE =
            ITEMS.register(
                    "ghost_white_porridge",
                    () -> new GhostWhitePorridgeItem(
                            new Item.Properties()
                                    .stacksTo(1)
                    )
            );

    // 生签
    public static final DeferredItem<Item> LIFE_SIGN =
            ITEMS.register(
                    "life_sign",
                    () -> new Item(
                            new Item.Properties()
                                    .stacksTo(1)
                    )
            );

    // 死签
    public static final DeferredItem<Item> DEATH_SIGN =
            ITEMS.register(
                    "death_sign",
                    () -> new Item(
                            new Item.Properties()
                                    .stacksTo(1)
                    )
            );

    public static final DeferredItem<Item> GHOST_SIGN =
            ITEMS.register(
                    "ghost_sign",
                    () -> new Item(
                            new Item.Properties()
                                    .stacksTo(1)
                    )
            );

    /** 兼容旧物品 ID。实体数据和创造栏动态预设共用同一种通用宿主。 */
    private static DeferredItem<SpawnEggItem> legacyEgg(String path) {
        return ITEMS.register(path+"_spawn_egg", () -> {
            var id = ResourceLocation.fromNamespaceAndPath(MODID,path);
            var initial = com.qidate.qisplan2.ghost.module.GhostModuleRegistry.get(id).getInitialData();
            var entry = new com.qidate.qisplan2.ghost.module.data.GhostModuleData.Entry(id,initial.intensity(),initial.revival());
            var tag = com.qidate.qisplan2.entity.ModularGhostEntity.createSpawnData(List.of(entry));
            return new SpawnEggItem(MODULAR_GHOST.get(),0x666354,0x25231F,new Item.Properties().component(
                    net.minecraft.core.component.DataComponents.ENTITY_DATA,
                    net.minecraft.world.item.component.CustomData.of(tag)));
        });
    }
    public static final DeferredItem<SpawnEggItem> CALLING_GHOST_SPAWN_EGG = legacyEgg("calling_ghost");
    public static final DeferredItem<SpawnEggItem> KNOCKING_GHOST_SPAWN_EGG = legacyEgg("knocking_ghost");

    // 通用模块化厉鬼刷怪蛋
    public static final DeferredItem<SpawnEggItem> MODULAR_GHOST_SPAWN_EGG =
            ITEMS.register(
                    "modular_ghost_spawn_egg",
                    () -> new SpawnEggItem(
                            MODULAR_GHOST.get(),
                            0xFFFFFF, // 基础颜色
                            0x767474, // 斑点颜色
                            new Item.Properties()
                    )
            );
}
