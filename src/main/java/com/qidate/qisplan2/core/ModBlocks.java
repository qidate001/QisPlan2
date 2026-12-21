package com.qidate.qisplan2.core;

import com.qidate.qisplan2.block.*;
import com.qidate.qisplan2.item.GhostPorcelainItem;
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

    public static final DeferredBlock<GhostPorcelainBlock> GHOST_PORCELAIN =
            BLOCKS.register("ghost_porcelain",()->new GhostPorcelainBlock(BlockBehaviour.Properties.of().strength(3.0F).noOcclusion().sound(SoundType.DECORATED_POT).pushReaction(PushReaction.BLOCK)));
    public static final DeferredHolder<BlockEntityType<?>,BlockEntityType<GhostPorcelainBlockEntity>> GHOST_PORCELAIN_BLOCK_ENTITY =
            BLOCK_ENTITY_TYPES.register("ghost_porcelain",()->BlockEntityType.Builder.of(GhostPorcelainBlockEntity::new,GHOST_PORCELAIN.get()).build(null));
    public static final DeferredItem<GhostPorcelainItem> GHOST_PORCELAIN_ITEM =
            ITEMS.register("ghost_porcelain",()->new GhostPorcelainItem(GHOST_PORCELAIN.get(),new Item.Properties().stacksTo(1)
                .component(ModDataComponents.GHOST_MODULES.get(),java.util.List.of(new GhostModuleData.Entry(GhostPorcelainModule.ID,30)))));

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


    // 鬼灶台
    public static final DeferredBlock<Block> GHOST_STOVE =
            BLOCKS.register(
                    "ghost_stove",
                    () -> new GhostStoveBlock(
                            BlockBehaviour.Properties.of()
                                    .strength(1.5F, 6.0F)
                    )
            );

    public static final DeferredHolder<
            BlockEntityType<?>,
            BlockEntityType<GhostStoveBlockEntity>
            > GHOST_STOVE_BLOCK_ENTITY =
            BLOCK_ENTITY_TYPES.register(
                    "ghost_stove",
                    () -> BlockEntityType.Builder.of(
                            GhostStoveBlockEntity::new,
                            GHOST_STOVE.get()
                    ).build(null)
            );

    public static final DeferredItem<BlockItem> GHOST_STOVE_ITEM =
            ITEMS.registerSimpleBlockItem(GHOST_STOVE);

    // 鬼门
    public static final DeferredBlock<Block> GHOST_DOOR =
            BLOCKS.register(
                    "ghost_door",
                    () -> new GhostDoorBlock(
                            BlockSetType.OAK,
                            BlockBehaviour.Properties.of()
                                    .strength(-1.0F, 3600000.0F)
                                    .noOcclusion()
                    )
            );

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<GhostDoorBlockEntity>> GHOST_DOOR_BLOCK_ENTITY =
            BLOCK_ENTITY_TYPES.register("ghost_door", () -> BlockEntityType.Builder.of(GhostDoorBlockEntity::new, GHOST_DOOR.get()).build(null));

    public static final DeferredItem<BlockItem> GHOST_DOOR_ITEM =
            ITEMS.registerSimpleBlockItem(GHOST_DOOR);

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

    // 鬼钢琴
    public static final DeferredHolder<Block, GhostPianoBlock> GHOST_PIANO_BLOCK =
            BLOCKS.register(
                    "ghost_piano",
                    () -> new GhostPianoBlock(
                            BlockBehaviour.Properties.of()
                                    .strength(2.0F)
                                    .noOcclusion()
                    )
            );

    public static final DeferredItem<BlockItem> GHOST_PIANO =
            ITEMS.register(
                    "ghost_piano",
                    () -> new BlockItem(
                            GHOST_PIANO_BLOCK.get(),
                            new Item.Properties()
                    )
            );

    public static final DeferredHolder<
            BlockEntityType<?>,
            BlockEntityType<GhostPianoBlockEntity>
            > GHOST_PIANO_BLOCK_ENTITY =
            BLOCK_ENTITY_TYPES.register(
                    "ghost_piano",
                    () -> BlockEntityType.Builder.of(
                            GhostPianoBlockEntity::new,
                            GHOST_PIANO_BLOCK.get()
                    ).build(null)
            );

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

    // 鬼门牌
    public static final DeferredBlock<GhostDoorPlateBlock>
            GHOST_DOOR_PLATE =
            BLOCKS.registerBlock(
                    "ghost_door_plate",
                    GhostDoorPlateBlock::new,
                    net.minecraft.world.level.block.state.BlockBehaviour.Properties
                            .of()
                            .strength(2.0F)
                            .noOcclusion()
            );

    public static final DeferredHolder<
            BlockEntityType<?>,
            BlockEntityType<GhostDoorPlateBlockEntity>
            > GHOST_DOOR_PLATE_BLOCK_ENTITY =
            BLOCK_ENTITY_TYPES.register(
                    "ghost_door_plate",
                    () ->
                            BlockEntityType.Builder.of(
                                    GhostDoorPlateBlockEntity::new,
                                    GHOST_DOOR_PLATE.get()
                            ).build(null)
            );

    public static final DeferredItem<BlockItem>
            GHOST_DOOR_PLATE_ITEM =
            ITEMS.registerSimpleBlockItem(
                    GHOST_DOOR_PLATE,
                    new Item.Properties()
            );

    // 鬼墓碑
    public static final DeferredHolder<Block, GhostTombstoneBlock>
            GHOST_TOMBSTONE =
            BLOCKS.register(
                    "ghost_tombstone",
                    () -> new GhostTombstoneBlock(
                            BlockBehaviour.Properties.of()
                                    .strength(2.0F, 6.0F)
                                    .sound(SoundType.DEEPSLATE)
                                    .noOcclusion()
                    )
            );

    public static final DeferredHolder<
            BlockEntityType<?>,
            BlockEntityType<GhostTombstoneBlockEntity>
            > GHOST_TOMBSTONE_BLOCK_ENTITY =
            BLOCK_ENTITY_TYPES.register(
                    "ghost_tombstone",
                    () ->
                            BlockEntityType.Builder.of(
                                    GhostTombstoneBlockEntity::new,
                                    GHOST_TOMBSTONE.get()
                            ).build(null)
            );

    public static final DeferredItem<BlockItem>
            GHOST_TOMBSTONE_ITEM =
            ITEMS.registerSimpleBlockItem(
                    GHOST_TOMBSTONE,
                    new Item.Properties()
            );
}
