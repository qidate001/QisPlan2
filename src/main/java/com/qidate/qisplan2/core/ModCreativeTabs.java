package com.qidate.qisplan2.core;
import com.qidate.qisplan2.item.GhostPreset;
import com.qidate.qisplan2.ghost.module.host.painting.PaintingService;

import com.qidate.qisplan2.ghost.module.data.GhostModuleData;
import com.qidate.qisplan2.QisPlan2;
import com.qidate.qisplan2.entity.painting.GhostPaintingVariants;
import com.qidate.qisplan2.entity.ModularGhostEntity;
import com.qidate.qisplan2.ghost.module.GhostModule;
import com.qidate.qisplan2.ghost.module.GhostModuleRegistry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemLore;
import net.neoforged.neoforge.registries.DeferredHolder;

import java.util.List;

import static com.qidate.qisplan2.core.ModBlocks.*;

import static com.qidate.qisplan2.core.ModBlocks.GHOST_GRASS_ITEM;
import static com.qidate.qisplan2.core.ModBlocks.GHOST_LEATHER_BOX_ITEM;
import static com.qidate.qisplan2.core.ModBlocks.GHOST_LEATHER_WALL_ITEM;

import static com.qidate.qisplan2.core.ModItems.*;
import static com.qidate.qisplan2.core.ModItems.INCENSE_ASH;
import static com.qidate.qisplan2.core.ModRegistries.CREATIVE_MODE_TABS;

public class ModCreativeTabs {

    private ModCreativeTabs() {}

    public static void init() {
        /*
         * 故意留空。
         *
         * 调用这个方法本身，就会强制 JVM
         * 在正确的时机完成 ModCreativeTabs 的静态初始化。
         */
    }

    /** 人间都市的建筑与地形材料统一放在独立分类中。 */
    public static final DeferredHolder<CreativeModeTab, CreativeModeTab> MORTAL_CITY_TAB =
            CREATIVE_MODE_TABS.register("mortal_city", () -> CreativeModeTab.builder()
                    .title(Component.translatable("itemGroup.qisplan2.mortal_city"))
                    .icon(() -> SAND_SLAB_ITEM.get().getDefaultInstance())
                    .displayItems((parameters, output) -> { output.accept(SAND_SLAB_ITEM); output.accept(GRAVEL_SLAB_ITEM); output.accept(MONITORING_POLE_ITEM); FIXTURE_ITEMS.values().forEach(output::accept); })
                    .build());

    // 创造物品栏（齐计划2：鬼）
    public static final DeferredHolder<CreativeModeTab, CreativeModeTab> QIS_PLAN_GHOST_TAB =
            CREATIVE_MODE_TABS.register("qis_plan_ghost", () -> CreativeModeTab.builder()
                    .title(Component.translatable("itemGroup.qisplan2.qis_plan_ghost"))
                    .icon(() -> GHOST_CARPET_ITEM.get().getDefaultInstance())
                    .displayItems((parameters, output) -> {
                        output.accept(MODULAR_GHOST_ITEM);
                        output.accept(GhostPreset.EMPTY_BLOCK.stack());
                        output.accept(new net.minecraft.world.item.ItemStack(ModItems.GHOST_BLANK_SWORD.get()));
                        output.accept(GhostPreset.DEATH_CURSE_SWORD.stack());
                        output.accept(GHOST_CARPET_ITEM);
                        output.accept(GHOST_STONE_BRICKS_ITEM);
                        output.accept(GHOST_GRAVE_SOIL_ITEM);
                        output.accept(GhostPreset.GHOST_STOVE.stack());
                        output.accept(GhostPreset.GHOST_DOOR.stack());
                        output.accept(GhostPreset.GHOST_DOOR_PLATE.stack());
                        output.accept(GHOST_GRASS_ITEM);
                        output.accept(GhostPreset.GHOST_SHROUD.stack());
                        output.accept(GhostPreset.GHOST_BOOK.stack());
                        output.accept(GhostPreset.GHOST_PIANO.stack());
                        output.accept(GHOST_WHITE_PORRIDGE);
                        output.accept(GhostPreset.GHOST_UMBRELLA.stack());
                        output.accept(GHOST_LEATHER_BOX_ITEM);
                        output.accept(GHOST_LEATHER_WALL_ITEM);
                        output.accept(GhostPreset.COFFIN_NAIL.stack());
                        output.accept(GhostPreset.GHOST_DIVINATION_SLIP.stack());
                        output.accept(GhostPreset.WHITE_GHOST_CANDLE.stack());
                        output.accept(GhostPreset.RED_GHOST_CANDLE.stack());
                        output.accept(GhostPreset.GHOST_TOMBSTONE.stack());
                        output.accept(GhostPreset.GHOST_PORCELAIN.stack());
                    })
                    .build()
            );

    /** 物品注册表在启动后冻结，动态画册使用带世界编号和画幅的物品栈。 */
    public static final DeferredHolder<CreativeModeTab, CreativeModeTab> PAINTINGS =
            CREATIVE_MODE_TABS.register("paintings", () -> CreativeModeTab.builder()
                    .title(Component.translatable("itemGroup.qisplan2.paintings"))
                    .icon(() -> GhostPreset.GHOST_PAINTING.stack())
                    .displayItems((parameters,output) -> {
                        for(var row:GhostPaintingVariants.gallery()) {
                            boolean source=row.key().equals("core");
                            output.accept(PaintingService.item(row.key(),0,false,source));
                            output.accept(PaintingService.item(row.key(),0,true,source));
                        }
                    }).build());

    // 创造物品栏（齐计划2：灵异材料）
    public static final DeferredHolder<CreativeModeTab, CreativeModeTab> QIS_PLAN_GHOST_ITEM_TAB =
            CREATIVE_MODE_TABS.register("qis_plan_ghost_items", () -> CreativeModeTab.builder()
                    .title(Component.translatable("itemGroup.qisplan2.qis_plan_ghost_items"))
                    .icon(() -> GHOST_COIN.get().getDefaultInstance())
                    .displayItems((parameters, output) -> {
                        output.accept(GHOST_COIN);
                        output.accept(GHOST_STONE_FINGER);
                        output.accept(INCENSE_ASH);
                        output.accept(GOLDEN_ROD);
                    })
                    .build()
            );

    // 创造物品栏（齐计划2：实体厉鬼）
    public static final DeferredHolder<CreativeModeTab, CreativeModeTab> QIS_PLAN_GHOST_ENTITIES_TAB =
            CREATIVE_MODE_TABS.register("qis_plan_ghost_entities", () -> CreativeModeTab.builder()
                    .title(Component.translatable("itemGroup.qisplan2.qis_plan_ghost_entities"))
                    .icon(() -> MODULAR_GHOST_SPAWN_EGG.get().getDefaultInstance())
                    .displayItems((parameters, output) -> {
                        // 通用模块化厉鬼刷怪蛋：不预设模块。
                        output.accept(MODULAR_GHOST_SPAWN_EGG);

                        // 为每个已注册模块生成一个带名称和描述的刷怪蛋。
                        for (GhostModule module : GhostModuleRegistry.getAll()) {
                            ItemStack stack = MODULAR_GHOST_SPAWN_EGG.get()
                                    .getDefaultInstance();

                            // 保存预设模块 ID，保留现有刷怪蛋的识别逻辑。
                            CompoundTag tag = new CompoundTag();
                            tag.putString("GhostModule", module.getId().toString());

                            stack.set(
                                    DataComponents.CUSTOM_DATA,
                                    CustomData.of(tag)
                            );

                            // 模块属于将要生成的实体，刷怪蛋本身不安装物品模块。
                            // 只使用 ENTITY_DATA，避免手持模板参与身体加成、规则和压制。
                            var initial = module.getInitialData();
                            var modules = List.of(new GhostModuleData.Entry(
                                    module.getId(), initial.intensity(), initial.revival()));
                            stack.set(DataComponents.ENTITY_DATA,
                                    CustomData.of(ModularGhostEntity.createSpawnData(modules)));

                            // 根据模块 ID 生成对应的翻译键。
                            ResourceLocation moduleId = module.getId();
                            String moduleNameKey = "module."
                                    + moduleId.getNamespace()
                                    + "."
                                    + moduleId.getPath();

                            Component moduleName = Component.translatable(moduleNameKey);

                            // 动态物品名称
                            stack.set(
                                    DataComponents.ITEM_NAME,
                                    Component.translatable(
                                            "item.qisplan2.modular_ghost_spawn_egg.module",
                                            moduleName
                                    ).withStyle(style -> style.withColor(0xAA0000))
                            );

                            // 名称下方的描述
                            stack.set(
                                    DataComponents.LORE,
                                    new ItemLore(List.of(
                                            Component.translatable(
                                                    "item.qisplan2.modular_ghost_spawn_egg.loaded_module",
                                                    moduleName
                                            )
                                    ))
                            );

                            output.accept(stack);
                        }
                    })
                    .build()
            );
}
