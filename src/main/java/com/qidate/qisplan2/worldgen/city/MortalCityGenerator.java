package com.qidate.qisplan2.worldgen.city;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtAccounter;
import java.io.IOException;
import net.minecraft.util.GsonHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.FlatLevelSource;
import net.minecraft.world.level.levelgen.flat.FlatLevelGeneratorSettings;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import java.util.*;

/** 人间都市生成器：确定性道路规划、临街摆放和旋转切片，只写当前区块。 */
public final class MortalCityGenerator extends FlatLevelSource {
    public record Building(ResourceLocation template,int groundY){
        public static final Codec<Building> CODEC=RecordCodecBuilder.create(i->i.group(
                ResourceLocation.CODEC.fieldOf("template").forGetter(Building::template),
                Codec.INT.optionalFieldOf("ground_y",1).forGetter(Building::groundY)).apply(i,Building::new));
    }
    public static final MapCodec<MortalCityGenerator> CODEC=RecordCodecBuilder.mapCodec(i->i.group(
            FlatLevelGeneratorSettings.CODEC.fieldOf("settings").forGetter(MortalCityGenerator::settings),
            Building.CODEC.listOf().fieldOf("buildings").forGetter(g->g.buildings)).apply(i,MortalCityGenerator::new));
    private final List<Building> buildings;
    private List<Prepared> activeTemplates;
    private record Prepared(int groundY, int width, int depth, int front, List<MortalCityEntrances.Entrance> entrances, Map<Long,StructureTemplate> slices) {}
    /** 仅缓存最近的大街区规划；探索无限城市不会无限增长规划缓存。 */
    private final Map<Long, MortalCityLayout.Plan> plans = new LinkedHashMap<>(128, 0.75f, true);
    private static final Rotation[] ROTATIONS = {Rotation.NONE, Rotation.CLOCKWISE_90, Rotation.CLOCKWISE_180, Rotation.COUNTERCLOCKWISE_90};
    private final Map<ResourceLocation,Prepared> slices=new HashMap<>();

    /** 配置随世界生成设置保存；模板列表为空时拒绝创建错误维度。 */
    public MortalCityGenerator(FlatLevelGeneratorSettings settings,List<Building> buildings){
        super(settings);if(buildings.isEmpty())throw new IllegalArgumentException("City requires buildings");this.buildings=List.copyOf(buildings);
    }
    @Override protected MapCodec<? extends ChunkGenerator> codec(){return CODEC;}

    /** 规划读取不依赖邻区块；地表和建筑都仅写入当前区块的包围盒。 */
    @Override public void applyBiomeDecoration(WorldGenLevel level, ChunkAccess chunk, StructureManager structures) {
        int x0 = chunk.getPos().getMinBlockX(), z0 = chunk.getPos().getMinBlockZ();
        List<Prepared> prepared = activeTemplates(level);
        MortalCityLayout.Plan plan = plan(level.getSeed(), Math.floorDiv(x0, MortalCityLayout.REGION_SIZE),
                Math.floorDiv(z0, MortalCityLayout.REGION_SIZE), prepared);
        // 主干道支路口同时查询道路两侧的规划，避免相邻区域分别生成造成半个路口或花坛断缝。
        List<MortalCityLayout.Road> roads = new ArrayList<>();
        for (int rx = Math.floorDiv(x0 - 80, MortalCityLayout.REGION_SIZE); rx <= Math.floorDiv(x0 + 95, MortalCityLayout.REGION_SIZE); rx++)
            for (int rz = Math.floorDiv(z0 - 80, MortalCityLayout.REGION_SIZE); rz <= Math.floorDiv(z0 + 95, MortalCityLayout.REGION_SIZE); rz++)
                roads.addAll(plan(level.getSeed(), rx, rz, prepared).roads());
        var paths = entrancePaths(plan, prepared);
        for (int x = x0; x < x0 + 16; x++) for (int z = z0; z < z0 + 16; z++) {
            var surface = MortalCityRoadStyle.sample(roads, x, z);
            var base = switch (surface) {
                case ROAD -> Blocks.CYAN_TERRACOTTA;
                case MARKING -> Blocks.SMOOTH_QUARTZ;
                case MEDIAN -> Blocks.GRASS_BLOCK;
                default -> Blocks.SMOOTH_STONE;
            };
            if (surface == MortalCityRoadStyle.Surface.PAVING)
                for (var path : paths) if (path.contains(x, z)) { base = Blocks.SMOOTH_QUARTZ; break; }
            level.setBlock(new BlockPos(x, 63, z), base.defaultBlockState(), 2);
            // 路面顶面是 Y=64，底半砖放在 Y=64，行走高度恰好提高半格。
            if (surface == MortalCityRoadStyle.Surface.SIDEWALK)
                level.setBlock(new BlockPos(x, 64, z), Blocks.BRICK_SLAB.defaultBlockState(), 2);
            else if (surface == MortalCityRoadStyle.Surface.MEDIAN_EDGE)
                level.setBlock(new BlockPos(x, 64, z), Blocks.SMOOTH_STONE_SLAB.defaultBlockState(), 2);
            else if (surface == MortalCityRoadStyle.Surface.MEDIAN) {
                long decoration = level.getSeed() ^ ((long) x * 341873128712L) ^ ((long) z * 132897987541L);
                int choice = Math.floorMod(decoration, 29);
                var plant = switch (choice) { case 0 -> Blocks.POPPY; case 1 -> Blocks.DANDELION;
                    case 2 -> Blocks.OXEYE_DAISY; case 3, 4, 5, 6 -> Blocks.SHORT_GRASS; default -> null; };
                if (plant != null) level.setBlock(new BlockPos(x, 64, z), plant.defaultBlockState(), 2);
            }
        }
        var chunkRect = new MortalCityLayout.Rect(x0, z0, x0 + 16, z0 + 16);
        var box = new BoundingBox(x0, level.getMinBuildHeight(), z0, x0 + 15, level.getMaxBuildHeight() - 1, z0 + 15);
        for (var placement : plan.buildings()) {
            if (placement.bounds().intersects(chunkRect)) place(level, prepared.get(placement.template()), placement, box);
        }
    }

    /** 将所有入口旋转到世界空间，再将模板边界与地块边界之间的铺装余量接通。 */
    private List<MortalCityLayout.Rect> entrancePaths(MortalCityLayout.Plan plan, List<Prepared> prepared) {
        List<MortalCityLayout.Rect> result = new ArrayList<>();
        for (var placement : plan.buildings()) {
            var data = prepared.get(placement.template());
            var b = placement.bounds();
            var lot = plan.blocks().stream().filter(r -> r.contains(b.x(), b.z()) && r.contains(b.maxX() - 1, b.maxZ() - 1)).findFirst().orElseThrow();
            var origin = MortalCityTemplateTransform.templateOrigin(placement, data.width(), data.depth(), data.groundY());
            for (var entrance : data.entrances()) {
                int lx = entrance.side() % 2 == 0 ? (int) Math.round(entrance.offset() * (data.width() - 1)) : entrance.side() == 1 ? 0 : data.width() - 1;
                int lz = entrance.side() % 2 == 1 ? (int) Math.round(entrance.offset() * (data.depth() - 1)) : entrance.side() == 2 ? 0 : data.depth() - 1;
                var point = StructureTemplate.transform(new BlockPos(lx, 0, lz), Mirror.NONE, ROTATIONS[placement.rotation()], BlockPos.ZERO).offset(origin);
                int startX = Math.max(lot.x(), point.getX() - entrance.width() / 2), endX = Math.min(lot.maxX(), point.getX() - entrance.width() / 2 + entrance.width());
                int startZ = Math.max(lot.z(), point.getZ() - entrance.width() / 2), endZ = Math.min(lot.maxZ(), point.getZ() - entrance.width() / 2 + entrance.width());
                result.add(switch (entrance.worldSide(placement.rotation())) {
                    case 0 -> new MortalCityLayout.Rect(startX, b.maxZ(), endX, lot.maxZ());
                    case 1 -> new MortalCityLayout.Rect(lot.x(), startZ, b.x(), endZ);
                    case 2 -> new MortalCityLayout.Rect(startX, lot.z(), endX, b.z());
                    default -> new MortalCityLayout.Rect(b.maxX(), startZ, lot.maxX(), endZ);
                });
            }
        }
        return result;
    }

    /**
     * 首次生成时发现当前数据包内的建筑声明，并与存档的生成器列表合并。
     * 这样旧存档也能使用后来添加的模板；固定 ID 排序确保资源枚举顺序不影响布局。
     * 每次服务器启动只加载一次，运行中更换模板后应重启并重置测试维度。
     */
    private synchronized List<Prepared> activeTemplates(WorldGenLevel level) {
        if (activeTemplates != null) return activeTemplates;
        Map<ResourceLocation, Building> catalog = new TreeMap<>(Comparator.comparing(ResourceLocation::toString));
        for (Building building : buildings) catalog.put(building.template(), building);
        var resources = level.getLevel().getServer().getResourceManager();
        String prefix = "city/buildings/";
        for (var id : resources.listResources(prefix + "the_mortal_city", id -> id.getPath().endsWith(".json")).keySet()) {
            String path = id.getPath().substring(prefix.length(), id.getPath().length() - 5);
            var template = ResourceLocation.fromNamespaceAndPath(id.getNamespace(), path);
            catalog.putIfAbsent(template, new Building(template, 1));
        }
        activeTemplates = catalog.values().stream().map(b -> templates(level, b)).toList();
        return activeTemplates;
    }

    /** 模板元数据与种子固定时，同一街区在任意生成顺序下都有相同规划。 */
    private synchronized MortalCityLayout.Plan plan(long seed, int x, int z, List<Prepared> prepared) {
        long key = key(x, z);
        var cached = plans.get(key);
        if (cached != null) return cached;
        var footprints = prepared.stream().map(p -> new MortalCityLayout.Footprint(p.width(), p.depth(), p.front())).toList();
        cached = MortalCityLayout.plan(seed, x, z, footprints);
        plans.put(key, cached);
        if (plans.size() > 128) plans.remove(plans.keySet().iterator().next());
        return cached;
    }

    /**
     * 将当前区块反变换到模板空间，仅查询相交的 16×16 切片。
     * 原点可以不对齐区块，旋转后的方块状态和方块实体仍由原版结构放置器处理。
     */
    private void place(WorldGenLevel level, Prepared prepared, MortalCityLayout.Placement placement, BoundingBox box) {
        int turn = placement.rotation();
        var origin = MortalCityTemplateTransform.templateOrigin(placement, prepared.width(), prepared.depth(), prepared.groundY());
        var local = MortalCityTemplateTransform.localBounds(box, origin, turn);
        var settings = new StructurePlaceSettings().setBoundingBox(box).setRotation(ROTATIONS[turn])
                .setIgnoreEntities(true).setKnownShape(true);
        for (int sx = Math.floorDiv(Math.max(0, local.x()), 16); sx <= Math.floorDiv(Math.min(prepared.width() - 1, local.maxX() - 1), 16); sx++)
            for (int sz = Math.floorDiv(Math.max(0, local.z()), 16); sz <= Math.floorDiv(Math.min(prepared.depth() - 1, local.maxZ() - 1), 16); sz++) {
                var slice = prepared.slices().get(key(sx, sz));
                if (slice != null) slice.placeInWorld(level, origin, origin, settings, RandomSource.create(placement.seed()), 2);
            }
    }

    /** 首次使用时按水平区块建立模板切片；以后每区块只遍历自己那部分建筑。 */
    private synchronized Prepared templates(WorldGenLevel level,Building building){
        var cached=slices.get(building.template());if(cached!=null)return cached;
        // 两个模板解压后分别约 58/78 MiB，直接拆 NBT，避免同时保留完整模板和 save 副本。
        CompoundTag data;
        var resource=ResourceLocation.fromNamespaceAndPath(building.template().getNamespace(),
                "structure/"+building.template().getPath()+".nbt");
        try(var input=level.getLevel().getServer().getResourceManager().getResourceOrThrow(resource).open()){
            data=NbtIo.readCompressed(input,NbtAccounter.unlimitedHeap());
        }catch(IOException error){throw new IllegalStateException("Cannot read city template: "+building.template(),error);}
        // 布局配置从当前数据包读取，旧存档中序列化的生成器参数也能获得高度修正。
        int groundY=building.groundY();
        int front=0;
        List<MortalCityEntrances.Entrance> entrances = List.of(new MortalCityEntrances.Entrance(0, MortalCityEntrances.Role.MAIN, 0.5, 5));
        var configId=ResourceLocation.fromNamespaceAndPath(building.template().getNamespace(),
                "city/buildings/"+building.template().getPath()+".json");
        var config=level.getLevel().getServer().getResourceManager().getResource(configId);
        if(config.isPresent())try(var reader=config.get().openAsReader()){
            var json = GsonHelper.parse(reader);
            groundY=GsonHelper.getAsInt(json,"ground_y",groundY);
            entrances = MortalCityEntrances.read(json);
            front = entrances.stream().filter(e -> e.role() == MortalCityEntrances.Role.MAIN).findFirst().orElseThrow().side();
        }catch(IOException error){throw new IllegalStateException("Cannot read city building settings: "+configId,error);}
        var size=data.getList("size",3);
        if(64-groundY<level.getMinBuildHeight() || size.size()!=3 || size.getInt(0)<=0 || size.getInt(2)<=0 || size.getInt(1)<=0
                || size.getInt(0)>512 || size.getInt(2)>512
                || 64-groundY+size.getInt(1)>level.getMaxBuildHeight())
            throw new IllegalArgumentException("City template exceeds lot or height: "+building.template());
        var blocks=data.getList("blocks",10);
        Map<Long,ListTag> groups=new HashMap<>();
        for(int i=0;i<blocks.size();i++){
            var block=blocks.getCompound(i);var pos=block.getList("pos",3);
            groups.computeIfAbsent(key(Math.floorDiv(pos.getInt(0),16),Math.floorDiv(pos.getInt(2),16)),k->new ListTag()).add(block);
        }
        Map<Long,StructureTemplate> result=new HashMap<>();
        for(var entry:groups.entrySet()){
            var part=new CompoundTag();part.put("size",data.get("size").copy());
            if(data.contains("palette"))part.put("palette",data.get("palette").copy());
            if(data.contains("palettes"))part.put("palettes",data.get("palettes").copy());
            part.put("blocks",entry.getValue());part.put("entities",new ListTag());
            var template=new StructureTemplate();template.load(level.registryAccess().lookupOrThrow(Registries.BLOCK),part);result.put(entry.getKey(),template);
        }
        cached=new Prepared(groundY,size.getInt(0),size.getInt(2),front,entrances,Map.copyOf(result));slices.put(building.template(),cached);return cached;
    }
    /** 有符号坐标无碰撞编码，负坐标区域与正坐标使用相同规则。 */
    private static long key(int x,int z) { return ((long) x << 32) ^ (z & 0xffffffffL); }
}
