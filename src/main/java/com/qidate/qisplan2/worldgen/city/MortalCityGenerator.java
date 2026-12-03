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
    private record Prepared(int groundY, int width, int depth, int front, Map<Long,StructureTemplate> slices) {}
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
        for (int x = x0; x < x0 + 16; x++) for (int z = z0; z < z0 + 16; z++) {
            var block = switch (MortalCityLayout.surface(plan, x, z)) {
                case 1 -> Blocks.GRAY_CONCRETE;
                case 2 -> Blocks.SMOOTH_STONE;
                case 3 -> Blocks.YELLOW_CONCRETE;
                case 4 -> Blocks.LIGHT_GRAY_CONCRETE;
                default -> Blocks.SMOOTH_STONE;
            };
            level.setBlock(new BlockPos(x, 63, z), block.defaultBlockState(), 2);
        }
        var chunkRect = new MortalCityLayout.Rect(x0, z0, x0 + 16, z0 + 16);
        var box = new BoundingBox(x0, level.getMinBuildHeight(), z0, x0 + 15, level.getMaxBuildHeight() - 1, z0 + 15);
        for (var placement : plan.buildings()) {
            if (placement.bounds().intersects(chunkRect)) place(level, prepared.get(placement.template()), placement, box);
        }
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
        var configId=ResourceLocation.fromNamespaceAndPath(building.template().getNamespace(),
                "city/buildings/"+building.template().getPath()+".json");
        var config=level.getLevel().getServer().getResourceManager().getResource(configId);
        if(config.isPresent())try(var reader=config.get().openAsReader()){
            var json = GsonHelper.parse(reader);
            groundY=GsonHelper.getAsInt(json,"ground_y",groundY);
            // 当前以完整 NBT 边界作为地块边界，前院随模板保存，公共人行道在边界外生成。
            front = switch (GsonHelper.getAsString(json, "front", "south")) {
                case "south" -> 0; case "west" -> 1; case "north" -> 2; case "east" -> 3;
                default -> throw new IllegalArgumentException("Invalid building front: " + configId);
            };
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
        cached=new Prepared(groundY,size.getInt(0),size.getInt(2),front,Map.copyOf(result));slices.put(building.template(),cached);return cached;
    }
    /** 有符号坐标无碰撞编码，负坐标区域与正坐标使用相同规则。 */
    private static long key(int x,int z) { return ((long) x << 32) ^ (z & 0xffffffffL); }
}
