package com.qidate.qisplan2.core;

import com.qidate.qisplan2.block.*;
import com.qidate.qisplan2.item.MonitoringPoleItem;
import com.qidate.qisplan2.item.StreetFixtureItem;
import java.util.EnumMap;
import com.qidate.qisplan2.ghost.module.data.GhostModuleData;
import com.qidate.qisplan2.ghost.module.implementation.porcelain.GhostPorcelainModule;
import com.qidate.qisplan2.block.entity.*;
import com.qidate.qisplan2.ghost.module.implementation.GhostStoneBricksModule;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.properties.BlockSetType;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;

import static com.qidate.qisplan2.core.ModRegistries.*;

public class ModBlocks {

    /** 都市沙滩半格地形；使用普通台阶的碰撞、合并与含水行为，不像沙块一样下落。 */
    public static final DeferredBlock<SlabBlock> SAND_SLAB = BLOCKS.register("sand_slab",
            () -> new SlabBlock(BlockBehaviour.Properties.ofFullCopy(Blocks.SAND)));
    public static final DeferredItem<BlockItem> SAND_SLAB_ITEM = ITEMS.register("sand_slab",
            () -> new BlockItem(SAND_SLAB.get(), new Item.Properties()));

    /** 沙砾岸与水底的半格坡面，普通台阶行为，不受重力影响。 */
    public static final DeferredBlock<SlabBlock> GRAVEL_SLAB = BLOCKS.register("gravel_slab",
            () -> new SlabBlock(BlockBehaviour.Properties.ofFullCopy(Blocks.GRAVEL)));
    public static final DeferredItem<BlockItem> GRAVEL_SLAB_ITEM = ITEMS.register("gravel_slab",
            () -> new BlockItem(GRAVEL_SLAB.get(), new Item.Properties()));

    private static BlockBehaviour.Properties poleProperties(){
        return BlockBehaviour.Properties.of().strength(2.5F).sound(SoundType.METAL).noOcclusion().pushReaction(PushReaction.BLOCK);
    }

    public static final DeferredBlock<MonitoringPoleBlock> MONITORING_POLE =
            BLOCKS.register("monitoring_pole",()->new MonitoringPoleBlock(poleProperties()));
    public static final DeferredBlock<MonitoringPoleBlock.Section> MONITORING_POLE_SECTION =
            BLOCKS.register("monitoring_pole_section",()->new MonitoringPoleBlock.Section(poleProperties().noLootTable()));
    public static final DeferredHolder<BlockEntityType<?>,BlockEntityType<MonitoringPoleBlockEntity>> MONITORING_POLE_BLOCK_ENTITY =
            BLOCK_ENTITY_TYPES.register("monitoring_pole",()->BlockEntityType.Builder.of(MonitoringPoleBlockEntity::new,MONITORING_POLE.get()).build(null));
    public static final DeferredItem<MonitoringPoleItem> MONITORING_POLE_ITEM =
            ITEMS.register("monitoring_pole",()->new MonitoringPoleItem(MONITORING_POLE.get(),new Item.Properties()));

    public static final DeferredBlock<StreetFixtureBlock.Section> STREET_FIXTURE_SECTION =
            BLOCKS.register("street_fixture_section",()->new StreetFixtureBlock.Section(
                    poleProperties().noLootTable().lightLevel(StreetFixtureBlock.Section::light)));
    public static final EnumMap<StreetFixture,DeferredBlock<StreetFixtureBlock>> STREET_FIXTURES=new EnumMap<>(StreetFixture.class);
    public static final EnumMap<StreetFixture,DeferredItem<StreetFixtureItem>> FIXTURE_ITEMS=new EnumMap<>(StreetFixture.class);
    public static final EnumMap<StreetFixture,DeferredHolder<BlockEntityType<?>,BlockEntityType<StreetFixtureBlockEntity>>> FIXTURE_ENTITIES=new EnumMap<>(StreetFixture.class);
    static {
        for(var kind:StreetFixture.values()){
            var block=BLOCKS.register(kind.id,()->new StreetFixtureBlock(poleProperties(),kind));
            STREET_FIXTURES.put(kind,block);
            FIXTURE_ITEMS.put(kind,ITEMS.register(kind.id,()->new StreetFixtureItem(block.get(),new Item.Properties())));
            FIXTURE_ENTITIES.put(kind,BLOCK_ENTITY_TYPES.register(kind.id,()->BlockEntityType.Builder.of(StreetFixtureBlockEntity::new,block.get()).build(null)));
        }
    }

    public static final DeferredBlock<ModularGhostBlock> MODULAR_GHOST_BLOCK =
            BLOCKS.register("modular_ghost_block", () -> new ModularGhostBlock(BlockBehaviour.Properties.of()
                    .strength(-1,3600000).noOcclusion().pushReaction(PushReaction.BLOCK)));
    public static final DeferredHolder<BlockEntityType<?>,BlockEntityType<ModularGhostBlockEntity>> MODULAR_GHOST_BLOCK_ENTITY =
            BLOCK_ENTITY_TYPES.register("modular_ghost_block", () -> BlockEntityType.Builder.of(
                    ModularGhostBlockEntity::new,MODULAR_GHOST_BLOCK.get()).build(null));

    static {
        for (var preset:com.qidate.qisplan2.item.GhostPreset.values()) {
            if (!preset.placeable() || preset==com.qidate.qisplan2.item.GhostPreset.EMPTY_BLOCK || !preset.id().getNamespace().equals("qisplan2")) continue;
            BLOCKS.addAlias(preset.id(),MODULAR_GHOST_BLOCK.getId());
            BLOCK_ENTITY_TYPES.addAlias(preset.id(),MODULAR_GHOST_BLOCK_ENTITY.getId());
        }
    }

    private ModBlocks() {}

    public static void init() {
        /*
         * 故意留空。
         *
         * 调用这个方法本身，就会强制 JVM
         * 在正确的时机完成 ModBlocks 的静态初始化。
         */
    }

    // 鬼庄园生成占位符方块
    public static final DeferredHolder<Block, GhostManorMarkerBlock>
            GHOST_MANOR_MARKER =
            BLOCKS.register(
                    "ghost_manor_marker",
                    () -> new GhostManorMarkerBlock(
                            BlockBehaviour.Properties.of()
                                    .noLootTable()
                                    .noOcclusion()
                                    .strength(-1.0F, 3600000.0F)
                    )
            );

    public static final DeferredHolder<
            BlockEntityType<?>,
            BlockEntityType<GhostManorMarkerBlockEntity>
            > GHOST_MANOR_MARKER_BLOCK_ENTITY =
            BLOCK_ENTITY_TYPES.register(
                    "ghost_manor_marker",
                    () -> BlockEntityType.Builder.of(
                            GhostManorMarkerBlockEntity::new,
                            GHOST_MANOR_MARKER.get()
                    ).build(null)
            );

    // 鬼湖生成占位符方块
    public static final DeferredHolder<
            Block,
            GhostLakeMarkerBlock
            > GHOST_LAKE_MARKER =
            BLOCKS.register(
                    "ghost_lake_marker",
                    () -> new GhostLakeMarkerBlock(
                            BlockBehaviour.Properties.of()
                                    .noLootTable()
                                    .noOcclusion()
                                    .strength(
                                            -1.0F,
                                            3600000.0F
                                    )
                    )
            );

    public static final DeferredHolder<
            BlockEntityType<?>,
            BlockEntityType<GhostLakeMarkerBlockEntity>
            > GHOST_LAKE_MARKER_BLOCK_ENTITY =
            BLOCK_ENTITY_TYPES.register(
                    "ghost_lake_marker",
                    () -> BlockEntityType.Builder.of(
                            GhostLakeMarkerBlockEntity::new,
                            GHOST_LAKE_MARKER.get()
                    ).build(null)
            );

    // 鬼坟场生成占位符方块
    public static final DeferredHolder<Block, GhostGraveyardMarkerBlock> GHOST_GRAVEYARD_MARKER =
            BLOCKS.register(
                    "ghost_graveyard_marker",
                    () -> new GhostGraveyardMarkerBlock(
                            BlockBehaviour.Properties.of()
                                    .noLootTable()
                                    .noOcclusion()
                                    .strength(
                                            -1.0F,
                                            3600000.0F
                                    )
                    )
            );

    public static final DeferredHolder<
            BlockEntityType<?>,
            BlockEntityType<GhostGraveyardMarkerBlockEntity>
            > GHOST_GRAVEYARD_MARKER_BLOCK_ENTITY =
            BLOCK_ENTITY_TYPES.register(
                    "ghost_graveyard_marker",
                    () -> BlockEntityType.Builder.of(
                            GhostGraveyardMarkerBlockEntity::new,
                            GHOST_GRAVEYARD_MARKER.get()
                    ).build(null)
            );

    // 分割维度离开方块
    public static final DeferredBlock<PartitionExitBlock>
            PARTITION_EXIT =
            BLOCKS.registerBlock(
                    "partition_exit",
                    PartitionExitBlock::new,
                    BlockBehaviour.Properties
                            .of()
                            .strength(2.0F)
                            .noOcclusion()
            );

    public static final DeferredItem<BlockItem>
            PARTITION_EXIT_ITEM =
            ITEMS.registerSimpleBlockItem(
                    PARTITION_EXIT,
                    new Item.Properties()
            );

    // 灵异隔绝检测标记方块
    public static final DeferredHolder<Block, GhostIsolationMarkerBlock>
            GHOST_ISOLATION_MARKER =
            BLOCKS.register(
                    "ghost_isolation_marker",
                    () -> new GhostIsolationMarkerBlock(
                            BlockBehaviour.Properties.of()
                                    .noLootTable()
                                    .noOcclusion()
                                    .strength(-1.0F, 3600000.0F)
                    )
            );

    public static final DeferredHolder<
            BlockEntityType<?>,
            BlockEntityType<GhostIsolationMarkerBlockEntity>
            > GHOST_ISOLATION_MARKER_BLOCK_ENTITY =
            BLOCK_ENTITY_TYPES.register(
                    "ghost_isolation_marker",
                    () -> BlockEntityType.Builder.of(
                            GhostIsolationMarkerBlockEntity::new,
                            GHOST_ISOLATION_MARKER.get()
                    ).build(null)
            );

    // 鬼地毯
    public static final DeferredBlock<GhostCarpetBlock> GHOST_CARPET =
            BLOCKS.registerBlock(
                    "ghost_carpet",
                    GhostCarpetBlock::new,
                    BlockBehaviour.Properties.of()
                            .mapColor(MapColor.COLOR_BLACK)
                            .destroyTime(0.1F)
                            .explosionResistance(0.1F)
                            .sound(SoundType.WOOL)
                            .noCollission()
                            .instabreak()
                            .pushReaction(PushReaction.BLOCK)
            );

    public static final DeferredItem<BlockItem> GHOST_CARPET_ITEM =
            ITEMS.registerSimpleBlockItem(GHOST_CARPET);

    // 鬼石砖
    public static final DeferredBlock<GhostStoneBlock> GHOST_STONE_BRICKS =
            BLOCKS.register(
                    "ghost_stone_bricks",
                    () -> new GhostStoneBlock(
                            BlockBehaviour.Properties.of()
                                    .strength(1.5F, 6.0F)
                                    .requiresCorrectToolForDrops(),
                            GhostStoneBricksModule.ID,
                            4.0D
                    )
            );

    public static final DeferredItem<BlockItem> GHOST_STONE_BRICKS_ITEM =
            ITEMS.registerSimpleBlockItem(GHOST_STONE_BRICKS);

    // 鬼石砖 PRIME
    public static final DeferredBlock<Block> GHOST_STONE_BRICKS_PRIME =
            BLOCKS.register(
                    "ghost_stone_bricks_prime",
                    () -> new Block(
                            BlockBehaviour.Properties.of()
                                    .strength(1.5F, 6.0F)
                                    .requiresCorrectToolForDrops()
                    )
            );

    public static final DeferredItem<BlockItem> GHOST_STONE_BRICKS_PRIME_ITEM =
            ITEMS.registerSimpleBlockItem(GHOST_STONE_BRICKS_PRIME);

    // 鬼坟土
    public static final DeferredBlock<GhostGraveSoilBlock> GHOST_GRAVE_SOIL =
            BLOCKS.registerBlock(
                    "ghost_grave_soil",
                    GhostGraveSoilBlock::new,
                    BlockBehaviour.Properties.of()
                            .mapColor(MapColor.DIRT)
                            .strength(0.5F)
                            .sound(SoundType.ROOTED_DIRT)
            );

    public static final DeferredItem<BlockItem> GHOST_GRAVE_SOIL_ITEM =
            ITEMS.registerSimpleBlockItem(
                    GHOST_GRAVE_SOIL
            );


    // 鬼草丛
    public static final DeferredBlock<GhostGrassBlock> GHOST_GRASS =
            BLOCKS.registerBlock(
                    "ghost_grass",
                    GhostGrassBlock::new,
                    BlockBehaviour.Properties.of()
                            .noCollission()
                            .noOcclusion()
                            .instabreak()
                            .sound(SoundType.GRASS)
            );

    public static final DeferredItem<BlockItem> GHOST_GRASS_ITEM =
            ITEMS.registerSimpleBlockItem(GHOST_GRASS);

    // 鬼皮箱
    public static final DeferredBlock<GhostLeatherBoxBlock>
            GHOST_LEATHER_BOX =
            BLOCKS.registerBlock(
                    "ghost_leather_box",
                    GhostLeatherBoxBlock::new,
                    net.minecraft.world.level.block.state.BlockBehaviour.Properties
                            .of()
                            .strength(2.0F)
                            .noOcclusion()
            );

    public static final DeferredHolder<
            BlockEntityType<?>,
            BlockEntityType<GhostLeatherBoxBlockEntity>
            > GHOST_LEATHER_BOX_BLOCK_ENTITY =
            BLOCK_ENTITY_TYPES.register(
                    "ghost_leather_box",
                    () ->
                            BlockEntityType.Builder.of(
                                    GhostLeatherBoxBlockEntity::new,
                                    GHOST_LEATHER_BOX.get()
                            ).build(null)
            );

    public static final DeferredItem<BlockItem>
            GHOST_LEATHER_BOX_ITEM =
            ITEMS.registerSimpleBlockItem(
                    GHOST_LEATHER_BOX,
                    new Item.Properties()
            );

    // 鬼皮墙
    public static final DeferredBlock<GhostLeatherWallBlock>
            GHOST_LEATHER_WALL =
            BLOCKS.registerBlock(
                    "ghost_leather_wall",
                    GhostLeatherWallBlock::new,
                    BlockBehaviour.Properties
                            .of()
                            .mapColor(MapColor.COLOR_BLACK)
                            .strength(-1.0F, 3600000.0F)
                            .noLootTable()
                            .pushReaction(
                                    PushReaction.BLOCK
                            )
                            .sound(
                                    SoundType.STONE
                            )
            );

    public static final DeferredItem<BlockItem>
            GHOST_LEATHER_WALL_ITEM =
            ITEMS.registerSimpleBlockItem(
                    GHOST_LEATHER_WALL,
                    new Item.Properties()
            );


}
