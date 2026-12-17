package com.qidate.qisplan2.worldgen.city;

import net.minecraft.server.level.ServerLevel;
import java.util.IdentityHashMap;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.core.registries.Registries;
import java.io.IOException;
import com.google.gson.JsonObject;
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
import java.util.concurrent.CompletableFuture;
import net.minecraft.core.HolderLookup;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.NoiseColumn;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;
import net.minecraft.world.level.levelgen.structure.StructureSet;

/** 人间都市生成器：确定性道路规划、临街摆放和旋转切片，只写当前区块。 */
public final class MortalCityGenerator extends FlatLevelSource {
    public record Building(ResourceLocation template,int groundY){
        public static final Codec<Building> CODEC=RecordCodecBuilder.create(i->i.group(
                ResourceLocation.CODEC.fieldOf("template").forGetter(Building::template),
                Codec.INT.optionalFieldOf("ground_y",1).forGetter(Building::groundY)).apply(i,Building::new));
    }
    public static final MapCodec<MortalCityGenerator> CODEC=RecordCodecBuilder.mapCodec(i->i.group(
            FlatLevelGeneratorSettings.CODEC.fieldOf("settings").forGetter(MortalCityGenerator::settings),
            Building.CODEC.listOf().optionalFieldOf("buildings", List.of()).forGetter(g->g.legacyBuildings)).apply(i,MortalCityGenerator::new));
    /** 仅兼容旧存档保存的建筑列表；新维度通过独立资源声明发现建筑。 */
    private final List<Building> legacyBuildings;
    private List<Prepared> activeTemplates;
    private record Generation(double weight, double chance, int minDistance, String group, int variant,int minimum) {
        private Generation {if(minimum<0||minimum>8)throw new IllegalArgumentException("min_per_city must be between 0 and 8: "+group);}
    }
    private record Piece(Prepared template, MortalCityLayout.Rect bounds) {}
    private record Prepared(int groundY, int width, int depth, int front, List<MortalCityEntrances.Entrance> entrances,
                            LazyTemplate source, Generation generation, List<Piece> pieces, MortalCityRoadAlignment.Alignment alignment) {}
    private record Widget(Prepared template, MortalCityWidgets.Spec spec) {}
    private final Map<ResourceLocation, JsonObject> definitions = new TreeMap<>(Comparator.comparing(ResourceLocation::toString));
    private final Map<Prepared, ResourceLocation> buildingIds = new IdentityHashMap<>();
    private List<Widget> widgets = List.of();
    private List<Widget> beachWidgets = List.of();
    private record Streetlight(Prepared template,MortalCityStreetlights.Spec spec) {}
    private List<Streetlight> streetlights=List.of();
    private record ParkWidget(Prepared template,MortalCityParks.Spec spec) {}
    private List<ParkWidget> parkWidgets=List.of();
    private final Map<Long,MortalCityParks.Plan> parkPlans=new LinkedHashMap<>(128,0.75f,true);
    /** createState 在生成任务启动前提供种子；所有地形查询使用同一份种子。 */
    private volatile long terrainSeed;
    private final Map<Long, List<MortalCityLayout.Placement>> widgetPlans = new LinkedHashMap<>(128, 0.75f, true);
    /** 仅缓存最近的大街区规划；探索无限城市不会无限增长规划缓存。 */
    private final Map<Long, MortalCityLayout.Plan> plans = new LinkedHashMap<>(128, 0.75f, true);
    private static final Rotation[] ROTATIONS = {Rotation.NONE, Rotation.CLOCKWISE_90, Rotation.CLOCKWISE_180, Rotation.COUNTERCLOCKWISE_90};
    private final Map<ResourceLocation,Prepared> metadata=new HashMap<>();

    /** 保留旧生成器参数的读取能力；新配置允许省略列表，在首次生成时加载资源目录。 */
    public MortalCityGenerator(FlatLevelGeneratorSettings settings,List<Building> buildings){
        super(settings);this.legacyBuildings=List.copyOf(buildings);
    }
    @Override protected MapCodec<? extends ChunkGenerator> codec(){return CODEC;}

    /** 在世界生成初始化时记录种子，避免高度查询与实际区块地形使用不同随机源。 */
    @Override public ChunkGeneratorStructureState createState(HolderLookup<StructureSet> lookup, RandomState random, long seed) {
        terrainSeed = seed;
        return super.createState(lookup, random, seed);
    }

    /** 直接在地形阶段写入海底、河床与岸坡，后续装饰不会再把平地挖成水坑。 */
    @Override public CompletableFuture<ChunkAccess> fillFromNoise(Blender blender, RandomState random,
            StructureManager structures, ChunkAccess chunk) {
        var floor = chunk.getOrCreateHeightmapUnprimed(Heightmap.Types.OCEAN_FLOOR_WG);
        var surface = chunk.getOrCreateHeightmapUnprimed(Heightmap.Types.WORLD_SURFACE_WG);
        var pos = new BlockPos.MutableBlockPos();
        for (int x=0;x<16;x++) for(int z=0;z<16;z++) {
            var column = MortalCityTerrain.sample(terrainSeed,chunk.getPos().getMinBlockX()+x,chunk.getPos().getMinBlockZ()+z);
            for (int y=chunk.getMinBuildHeight();y<Math.min(chunk.getMaxBuildHeight(),Math.max(MortalCityTerrain.SEA_LEVEL,(column.halfHeight()+1)/2));y++) {
                var state = MortalCityTerrainBlocks.at(column,y,chunk.getMinBuildHeight());
                if (state.isAir()) continue;
                chunk.setBlockState(pos.set(x,y,z),state,false);
                floor.update(x,y,z,state); surface.update(x,y,z,state);
            }
        }
        return CompletableFuture.completedFuture(chunk);
    }

    /** 高度查询与地层写入共享采样，水面和海底高度按请求的高度图类型区分。 */
    @Override public int getBaseHeight(int x,int z,Heightmap.Types type,LevelHeightAccessor level,RandomState random) {
        var column=MortalCityTerrain.sample(terrainSeed,x,z);
        for(int y=Math.min(level.getMaxBuildHeight(),Math.max(MortalCityTerrain.SEA_LEVEL,(column.halfHeight()+1)/2))-1;y>=level.getMinBuildHeight();y--)
            if(type.isOpaque().test(MortalCityTerrainBlocks.at(column,y,level.getMinBuildHeight())))return y+1;
        return level.getMinBuildHeight();
    }

    /** 结构查询获得的地层与实际海岸地形一致。 */
    @Override public NoiseColumn getBaseColumn(int x,int z,LevelHeightAccessor level,RandomState random) {
        var column=MortalCityTerrain.sample(terrainSeed,x,z);
        BlockState[] states=new BlockState[level.getHeight()];
        for(int i=0;i<states.length;i++)states[i]=MortalCityTerrainBlocks.at(column,level.getMinBuildHeight()+i,level.getMinBuildHeight());
        return new NoiseColumn(level.getMinBuildHeight(),states);
    }
    /** 水面顶面采用统一高度。 */
    @Override public int getSeaLevel(){return MortalCityTerrain.SEA_LEVEL;}
    /** 都市地下下界保持 -64；上界由维度类型声明，目前最高可放置方块为 Y=511。 */
    @Override public int getMinY(){return -64;}

    /** 规划读取不依赖邻区块；地表和建筑都仅写入当前区块的包围盒。 */
    @Override public void applyBiomeDecoration(WorldGenLevel level, ChunkAccess chunk, StructureManager structures) {
        int x0 = chunk.getPos().getMinBlockX(), z0 = chunk.getPos().getMinBlockZ();
        List<Prepared> prepared = activeTemplates(level);
        // 世界区块反查道路坐标范围。建筑跨越原规划区域边界后仍由每个区块写入自己的切片。
        List<MortalCityLayout.Road> roads=new ArrayList<>(),backbone=new ArrayList<>();
        List<MortalCityLayout.Rect> blocks=new ArrayList<>();
        List<MortalCityLayout.Placement> buildings=new ArrayList<>(),decorations=new ArrayList<>();
        // 野外和沙滩只需要地形、城际交通和海滩组件。按真实轮廓排除整个区块，
        // 不在城外触发相邻城区的街区装箱、公园采样和建筑入口寻路。
        var district=MortalCityAtlas.district(level.getSeed(),x0,z0);
        boolean urbanChunk=false;
        for(int x=x0;!urbanChunk && x<x0+16;x++)for(int z=z0;z<z0+16;z++)
            if(district.contains(x+0.5,z+0.5)){urbanChunk=true;break;}
        int minRX=Math.floorDiv(x0-234,768);
        int maxRX=Math.floorDiv(x0+96,768);
        for(int rx=minRX;urbanChunk && rx<=maxRX;rx++)for(int rz=Math.floorDiv(z0-234,768);rz<=Math.floorDiv(z0+95,768);rz++) {
            var neighbor=plan(level.getSeed(),rx,rz,prepared);
            roads.addAll(neighbor.roads());backbone.addAll(neighbor.networkRoads());blocks.addAll(neighbor.blocks());buildings.addAll(neighbor.buildings());
            decorations.addAll(widgetPlan(level.getSeed(),rx*48,rz*48,neighbor,entrancePaths(level.getSeed(),neighbor,prepared)));
        }
        var plan=new MortalCityLayout.Plan(List.copyOf(roads),List.copyOf(blocks),List.copyOf(buildings),List.copyOf(backbone));
        var paths=entrancePaths(level.getSeed(),plan,prepared);
        var cityWindow=new MortalCityAtlas.Window(level.getSeed(),x0,z0);
        var lawns = new ArrayList<>(MortalCityOpenSpace.lawns(plan));
        for (int x = x0; x < x0 + 16; x++) for (int z = z0; z < z0 + 16; z++) {
            var terrain = MortalCityTerrain.sample(level.getSeed(),x,z);
            var city=cityWindow.at(x,z);
            var transport=cityWindow.road(x,z);
            var highway=cityWindow.highway(x,z);
            // 高速具有独立净空及桥隧断面；环城交会处在城内保留平面开口，不设阻挡护栏。
            if(highway!=null&&highway.distance()<MortalCityHighways.HALF_WIDTH && city==null){
                MortalCityHighwayRenderer.column(level,x,z,highway,terrain);continue;
            }
            if(city==null && transport==null){
                if(terrain.riverDistance()>32 && terrain.halfHeight()>120 && MortalCityTerrain.boardwalk(level.getSeed(),x,z)){
                    int y=terrain.halfHeight()/2;
                    level.setBlock(new BlockPos(x,y-1,z),Blocks.SPRUCE_PLANKS.defaultBlockState(),2);
                    if((terrain.halfHeight()&1)!=0)
                        level.setBlock(new BlockPos(x,y,z),Blocks.SPRUCE_SLAB.defaultBlockState(),2);
                }
                continue;
            }
            boolean bridge = !terrain.urban() && (transport!=null || city!=null && onArterial(level.getSeed(),x,z));
            // 海岸不铺路；河道保留主干道桥面，桥下仍是真实河床与水体。
            if (!terrain.urban() && !bridge) continue;
            var logical=MortalCityRoadNetwork.logical(level.getSeed(),x+0.5,z+0.5);
            var surface = city==null?transport:MortalCityRoadNetwork.surface(level.getSeed(),backbone,roads,x,z);
            if(transport!=null) {
                // 原有街道碰到环城路时打通步道，所有车辆开口均不放栅栏或绿篱。
                boolean junction=city!=null && surface!=MortalCityRoadStyle.Surface.PAVING && surface!=MortalCityRoadStyle.Surface.SIDEWALK;
                surface=junction?MortalCityRoadStyle.Surface.ROAD:transport;
            }
            if (bridge && (surface == MortalCityRoadStyle.Surface.MEDIAN || surface == MortalCityRoadStyle.Surface.MEDIAN_EDGE || surface == MortalCityRoadStyle.Surface.MEDIAN_WALK))
                surface = MortalCityRoadStyle.Surface.ROAD;
            var base = switch (surface) {
                case ROAD, HEDGE_EDGE -> Blocks.CYAN_TERRACOTTA;
                case MARKING, MEDIAN_WALK -> Blocks.SMOOTH_QUARTZ;
                case CENTER -> Blocks.YELLOW_CONCRETE;
                case MEDIAN -> Blocks.GRASS_BLOCK;
                default -> Blocks.SMOOTH_STONE;
            };
            if (surface == MortalCityRoadStyle.Surface.PAVING)
                for (var path : paths) if (path.contains(x, z)) { base = Blocks.SMOOTH_QUARTZ; break; }
            boolean lawn = surface == MortalCityRoadStyle.Surface.PAVING && MortalCityOpenSpace.lawnAt(x,z,lawns,paths,decorations);
            boolean occupiedLot = false;
            for (var lot : plan.blocks()) if (lot.contains(x,z)) { occupiedLot=true;break; }
            // 因海岸退让而取消的地块恢复为自然绿地，不留下大片水泥空地。
            if (surface == MortalCityRoadStyle.Surface.PAVING && !occupiedLot) base = Blocks.GRASS_BLOCK;
            if (lawn) base = Blocks.GRASS_BLOCK;
            level.setBlock(new BlockPos(x, 63, z), base.defaultBlockState(), 2);
            // 桥面加一层承重底板与外侧栏杆；不填平桥下河床。
            if (bridge) {
                level.setBlock(new BlockPos(x,62,z),Blocks.STONE_BRICKS.defaultBlockState(),2);
                int dx=Math.floorMod((int)Math.floor(logical.x())+384,768)-384, dz=Math.floorMod((int)Math.floor(logical.z())+384,768)-384;
                boolean outerEdge=transport!=null && transport==MortalCityRoadStyle.Surface.SIDEWALK
                        && (cityWindow.road(x-1,z)==null||cityWindow.road(x+1,z)==null||cityWindow.road(x,z-1)==null||cityWindow.road(x,z+1)==null);
                if (outerEdge || transport==null && ((dx==-38 || dx==37) && Math.abs(dz+0.5)>=38
                        || (dz==-38 || dz==37) && Math.abs(dx+0.5)>=38))
                    level.setBlock(new BlockPos(x,65,z),Blocks.STONE_BRICK_WALL.defaultBlockState(),2);
            }
            if (lawn && Math.floorMod(level.getSeed() ^ ((long)x*341873128712L) ^ ((long)z*132897987541L),31)==0)
                level.setBlock(new BlockPos(x,64,z),Blocks.SHORT_GRASS.defaultBlockState(),2);
            // 路面顶面是 Y=64，底半砖放在 Y=64，行走高度恰好提高半格。
            if(surface==MortalCityRoadStyle.Surface.HEDGE)
                level.setBlock(new BlockPos(x,64,z),Blocks.SPRUCE_LEAVES.defaultBlockState().setValue(BlockStateProperties.PERSISTENT,true),2);
            else if(surface==MortalCityRoadStyle.Surface.HEDGE_EDGE) {
                // 打开的活板门位于朝向的反侧；反转朝向，薄板才会贴住邻格树叶。
                Direction facing=Direction.NORTH;
                for(var direction:Direction.Plane.HORIZONTAL)if(MortalCityRoadNetwork.surface(level.getSeed(),backbone,roads,x+direction.getStepX(),z+direction.getStepZ())==MortalCityRoadStyle.Surface.HEDGE){facing=direction.getOpposite();break;}
                level.setBlock(new BlockPos(x,64,z),Blocks.IRON_TRAPDOOR.defaultBlockState()
                        .setValue(BlockStateProperties.OPEN,true).setValue(BlockStateProperties.HORIZONTAL_FACING,facing),2);
            } else if(surface==MortalCityRoadStyle.Surface.CENTER) {
                var fence=Blocks.BIRCH_FENCE.defaultBlockState();
                for(var direction:Direction.Plane.HORIZONTAL) {
                    var property=switch(direction){case NORTH->BlockStateProperties.NORTH;case SOUTH->BlockStateProperties.SOUTH;case EAST->BlockStateProperties.EAST;default->BlockStateProperties.WEST;};
                    boolean connected=MortalCityRoadNetwork.surface(level.getSeed(),backbone,roads,x+direction.getStepX(),z+direction.getStepZ())==MortalCityRoadStyle.Surface.CENTER;
                    fence=fence.setValue(property,connected);
                }
                level.setBlock(new BlockPos(x,64,z),fence,2);
            } else if (surface == MortalCityRoadStyle.Surface.SIDEWALK)
                level.setBlock(new BlockPos(x, 64, z), Blocks.BRICK_SLAB.defaultBlockState(), 2);
            else if (surface == MortalCityRoadStyle.Surface.MEDIAN_EDGE)
                level.setBlock(new BlockPos(x, 64, z), Blocks.SMOOTH_STONE_SLAB.defaultBlockState(), 2);
            else if(surface==MortalCityRoadStyle.Surface.MEDIAN_WALK)
                level.setBlock(new BlockPos(x,64,z),Blocks.SMOOTH_STONE_SLAB.defaultBlockState(),2);
            else if(surface==MortalCityRoadStyle.Surface.MEDIAN)
                MortalCityMedianGarden.renderColumn(level,backbone,x,z,(int)Math.floor(logical.x()),(int)Math.floor(logical.z()));
        }
        var chunkRect = new MortalCityLayout.Rect(x0, z0, x0 + 16, z0 + 16);
        var box = new BoundingBox(x0, level.getMinBuildHeight(), z0, x0 + 15, level.getMaxBuildHeight() - 1, z0 + 15);
        if(urbanChunk){
            var park=parkPlan(level.getSeed(),Math.floorDiv(x0,MortalCityParks.SIZE),Math.floorDiv(z0,MortalCityParks.SIZE),prepared);
            MortalCityParkRenderer.render(level,box,park);
            for(var facility:park.facilities)if(facility.bounds().intersects(chunkRect))
                place(level,parkWidgets.get(facility.template()).template(),facility,box);
            for (var placement : plan.buildings()) {
                if (placement.bounds().intersects(chunkRect)) place(level, prepared.get(placement.template()), placement, box);
            }
            for (var placement : decorations) {
                if (placement.bounds().intersects(chunkRect)) place(level, widgets.get(placement.template()).template(), placement, box);
            }
            var lampSpecs=streetlights.stream().map(Streetlight::spec).toList();
            for(var lamp:MortalCityStreetlights.plan(level.getSeed(),plan,chunkRect,lampSpecs))
                if(MortalCityAtlas.buildable(level.getSeed(),lamp.bounds()))place(level,streetlights.get(lamp.template()).template(),lamp,box);
        }
        var beachSpecs=beachWidgets.stream().map(w -> new MortalCityBeachWidgets.Spec(
                w.template().width(),w.template().depth(),w.spec().chance())).toList();
        for(var decoration:MortalCityBeachWidgets.plan(level.getSeed(),chunkRect,beachSpecs)) {
            var placement=decoration.placement();
            if(clearOfTransport(cityWindow,placement.bounds()))
                place(level,beachWidgets.get(placement.template()).template(),placement,box,decoration.groundHeight()-64);
        }
        MortalCityWilderness.render(level,box,cityWindow);
    }

    /** 小组件完整避让新增城际路权，避免沙滩伞生成在高速桥面上。 */
    private static boolean clearOfTransport(MortalCityAtlas.Window roads,MortalCityLayout.Rect r){
        for(int x=r.x();x<r.maxX();x++)for(int z=r.z();z<r.maxZ();z++)if(roads.road(x,z)!=null)return false;
        return true;
    }

    /** 公园按固定空间片区缓存，并独立收集完整邻域规划，结果不受区块生成顺序影响。 */
    private synchronized MortalCityParks.Plan parkPlan(long seed,int tileX,int tileZ,List<Prepared> prepared) {
        long id=key(tileX,tileZ);var cached=parkPlans.get(id);if(cached!=null)return cached;
        int x=tileX*MortalCityParks.SIZE,z=tileZ*MortalCityParks.SIZE;
        List<MortalCityLayout.Road> roads=new ArrayList<>(),backbone=new ArrayList<>();
        List<MortalCityLayout.Rect> forbidden=new ArrayList<>();
        for(int rx=Math.floorDiv(x-234,768);rx<=Math.floorDiv(x+MortalCityParks.SIZE+96,768);rx++)
            for(int rz=Math.floorDiv(z-234,768);rz<=Math.floorDiv(z+MortalCityParks.SIZE+96,768);rz++) {
                var region=plan(seed,rx,rz,prepared);roads.addAll(region.roads());backbone.addAll(region.networkRoads());
                var paths=entrancePaths(seed,region,prepared);forbidden.addAll(paths);
                for(var b:region.buildings())forbidden.add(b.bounds());
                for(var w:widgetPlan(seed,rx*48,rz*48,region,paths))forbidden.add(w.bounds());
            }
        // 预先裁切禁入矩形，避免每个采样点遍历远处整座城区的建筑。
        var tile=new MortalCityLayout.Rect(x-4,z-4,x+MortalCityParks.SIZE+4,z+MortalCityParks.SIZE+4);
        var obstacles=forbidden.stream().map(r->new MortalCityLayout.Rect(r.x()-2,r.z()-2,r.maxX()+2,r.maxZ()+2)).filter(tile::intersects).toList();
        var cityWindow=new MortalCityAtlas.Window(seed,x,z);
        cached=MortalCityParks.plan(seed,tileX,tileZ,(wx,wz)-> {
            for(var r:obstacles)if(r.contains(wx,wz))return false;
            if(cityWindow.at(wx,wz)==null || cityWindow.road(wx,wz)!=null || !MortalCityTerrain.sample(seed,wx,wz).urban())return false;
            return MortalCityRoadNetwork.surface(seed,backbone,roads,wx,wz)==MortalCityRoadStyle.Surface.PAVING;
        },parkWidgets.stream().map(ParkWidget::spec).toList());
        parkPlans.put(id,cached);if(parkPlans.size()>128)parkPlans.remove(parkPlans.keySet().iterator().next());return cached;
    }

    /** 主干道的路权范围；河流穿越时保持连续桥面。 */
    private static boolean onArterial(long seed,int x,int z) {
        var logical = MortalCityRoadNetwork.logical(seed, x + 0.5,z + 0.5);
        int dx = Math.floorMod((int)Math.floor(logical.x()) + 384, 768) - 384, dz = Math.floorMod((int)Math.floor(logical.z()) + 384, 768) - 384;
        return Math.abs(dx + 0.5) < MortalCityRoadStyle.HALF_WIDTH || Math.abs(dz + 0.5) < MortalCityRoadStyle.HALF_WIDTH;
    }

    /** 组件规划按区域缓存；所有区块共用同一排组件，不会在区块边界重复或增加数量。 */
    private synchronized List<MortalCityLayout.Placement> widgetPlan(long seed, int chunkX, int chunkZ, MortalCityLayout.Plan plan, List<MortalCityLayout.Rect> paths) {
        long key = key(Math.floorDiv(chunkX, MortalCityLayout.REGION_SIZE / 16), Math.floorDiv(chunkZ, MortalCityLayout.REGION_SIZE / 16));
        var result = widgetPlans.get(key);
        if (result != null) return result;
        result = MortalCityWidgets.plan(seed, plan, paths, widgets.stream().map(Widget::spec).toList())
                .stream().filter(p -> MortalCityAtlas.buildable(seed,p.bounds()) && MortalCityTerrain.buildable(seed,p.bounds()) && clearOfRoads(seed,p.bounds(),plan)).toList();
        widgetPlans.put(key, result);
        if (widgetPlans.size() > 128) widgetPlans.remove(widgetPlans.keySet().iterator().next());
        return result;
    }

    /** 世界包围盒包含斜地块的三角余量，组件落点必须逐格避让真实路权。 */
    private static boolean clearOfRoads(long seed,MortalCityLayout.Rect rect,MortalCityLayout.Plan plan) {
        for(int x = rect.x() - 2; x < rect.maxX() + 2; x++)
            for(int z = rect.z() - 2; z < rect.maxZ() + 2; z++)
                if (MortalCityRoadNetwork.surface(seed, plan.networkRoads(), plan.roads(), x, z) != MortalCityRoadStyle.Surface.PAVING)
                    return false;
        return true;
    }

    /** 将所有入口旋转到世界空间，再沿入口方向连接真实路网边缘。 */
    private List<MortalCityLayout.Rect> entrancePaths(long seed,MortalCityLayout.Plan plan, List<Prepared> prepared) {
        List<MortalCityLayout.Rect> result = new ArrayList<>();
        for (var placement : plan.buildings()) {
            var data = prepared.get(placement.template());
            var origin = MortalCityTemplateTransform.templateOrigin(placement, data.width(), data.depth(), data.groundY());
            for (var entrance : data.entrances()) {
                int lx = entrance.side() % 2 == 0 ? (int) Math.round(entrance.offset() * (data.width() - 1)) : entrance.side() == 1 ? 0 : data.width() - 1;
                int lz = entrance.side() % 2 == 1 ? (int) Math.round(entrance.offset() * (data.depth() - 1)) : entrance.side() == 2 ? 0 : data.depth() - 1;
                var point = StructureTemplate.transform(new BlockPos(lx, 0, lz), Mirror.NONE, ROTATIONS[placement.rotation()], BlockPos.ZERO).offset(origin);
                int side=entrance.worldSide(placement.rotation());
                int dx=side==1?-1:side==3?1:0,dz=side==2?-1:side==0?1:0;
                int endX=point.getX(),endZ=point.getZ();
                // 从真实入口走向所属街道，穿过三角余量；遇到步道即止，不贯穿邻居地块。
                for(int step=0;step<384;step++) {
                    endX+=dx;endZ+=dz;
                    if(MortalCityRoadNetwork.surface(seed,plan.networkRoads(),plan.roads(),endX,endZ)!=MortalCityRoadStyle.Surface.PAVING)break;
                }
                int half=entrance.width()/2;
                result.add(dx != 0
                        ? new MortalCityLayout.Rect(Math.min(point.getX(),endX),point.getZ()-half,Math.max(point.getX(),endX)+1,point.getZ()-half+entrance.width())
                        : new MortalCityLayout.Rect(point.getX()-half,Math.min(point.getZ(),endZ),point.getX()-half+entrance.width(),Math.max(point.getZ(),endZ)+1)
                );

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
        for (Building building : legacyBuildings) catalog.put(building.template(), building);
        var resources = level.getLevel().getServer().getResourceManager();
        // 兼容旧声明目录；新目录通过显式 template 解耦配置分类和资源 ID。
        for (String prefix : List.of("city/buildings/the_mortal_city", "city/the_mortal_city")) {
            var entries = resources.listResources(prefix, id -> id.getPath().endsWith(".json"));
            for (var entry : entries.entrySet()) try (var reader = entry.getValue().openAsReader()) {
                var json = GsonHelper.parse(reader);
                String fallback = entry.getKey().getNamespace() + ":" + entry.getKey().getPath().replace("city/buildings/", "").replace(".json", "");
                var template = ResourceLocation.parse(GsonHelper.getAsString(json, "template", fallback));
                definitions.put(template, json);
                if (json.has("legacy_templates")) for (var legacy : json.getAsJsonArray("legacy_templates")) catalog.remove(ResourceLocation.parse(legacy.getAsString()));
                String kind = GsonHelper.getAsString(json, "kind", "building");
                if (kind.equals("building")) catalog.put(template, new Building(template, GsonHelper.getAsInt(json, "ground_y", 1)));
                else if (kind.equals("part") || kind.equals("widget")) catalog.remove(template);
                else throw new IllegalArgumentException("Unknown city asset kind: " + kind);
            // 将资源 ID 一并写入异常，避免入口数组等配置错误只显示行号而无法定位文件。
            } catch (IOException | RuntimeException error) { throw new IllegalStateException("Cannot read city definition: " + entry.getKey(), error); }
        }
        if (catalog.isEmpty()) throw new IllegalStateException("City requires building definitions under city/the_mortal_city");
        List<Prepared> result = new ArrayList<>();
        for (Building building : catalog.values()) {
            int firstVariant = result.size();
            Prepared main = templates(level, building);
            var json = definitions.get(building.template());
            if (json != null && json.has("parts")) {
                var parts = json.getAsJsonArray("parts");
                if (parts.size() != 1) throw new IllegalArgumentException("City assembly currently requires exactly one attached part: " + building.template());
                var part = parts.get(0).getAsJsonObject();
                var id = ResourceLocation.parse(GsonHelper.getAsString(part, "template"));
                Prepared addition = templates(level, new Building(id, main.groundY()));
                result.add(assemble(main, addition, GsonHelper.getAsString(part, "attach", "north")));
                if (GsonHelper.getAsBoolean(part, "optional", false)) result.add(main);
            } else result.add(main);
            for (int i=firstVariant;i<result.size();i++) buildingIds.put(result.get(i),building.template());
        }
        List<Widget> decorations = new ArrayList<>();
        List<Widget> beachDecorations = new ArrayList<>();
        List<Streetlight> traffic=new ArrayList<>();
        List<ParkWidget> parkDecorations=new ArrayList<>();
        for (var entry : definitions.entrySet()) if (GsonHelper.getAsString(entry.getValue(), "kind", "building").equals("widget")) {
            var settings = GsonHelper.getAsJsonObject(entry.getValue(), "placement", new JsonObject());
            // 允许先登记尚未接入专用摆放流程的组件，避免交通设施误入空地装饰池。
            if (!GsonHelper.getAsBoolean(settings, "enabled", true)) continue;
            var data = templates(level, new Building(entry.getKey(), 1));
            if(entry.getValue().has("road_attachment")) {
                var attachment=entry.getValue().getAsJsonObject("road_attachment");
                var anchor=attachment.getAsJsonArray("anchor");
                if(anchor==null || anchor.size()!=3)throw new IllegalArgumentException("Streetlight requires local anchor: "+entry.getKey());
                int ax=anchor.get(0).getAsInt(),az=anchor.get(2).getAsInt();
                int spacing=GsonHelper.getAsInt(settings,"spacing",48);
                String usage=GsonHelper.getAsString(attachment,"usage");
                if(ax<0||ax>=data.width()||az<0||az>=data.depth()||spacing<16||spacing>256
                        ||!Set.of("road","small_road","corner").contains(usage))throw new IllegalArgumentException("Invalid streetlight placement: "+entry.getKey());
                traffic.add(new Streetlight(data,new MortalCityStreetlights.Spec(data.width(),data.depth(),ax,az,data.front(),usage,spacing)));
                continue;
            }
            String habitat=GsonHelper.getAsString(settings,"habitat","city");
            if(habitat.equals("park")) {
                String role=GsonHelper.getAsString(settings,"role");
                if(!Set.of("table_tennis","horizontal_bar").contains(role))throw new IllegalArgumentException("Unknown park role: "+role);
                parkDecorations.add(new ParkWidget(data,new MortalCityParks.Spec(data.width(),data.depth(),role)));
                continue;
            }
            if (!habitat.equals("city") && !habitat.equals("beach")) throw new IllegalArgumentException("Unknown widget habitat: "+habitat);
            (habitat.equals("beach") ? beachDecorations : decorations).add(new Widget(data, new MortalCityWidgets.Spec(data.width(), data.depth(),
                    GsonHelper.getAsDouble(settings, "chance", 0.45), GsonHelper.getAsInt(settings, "min_count", 4),
                    GsonHelper.getAsInt(settings, "max_count", 5), GsonHelper.getAsInt(settings, "gap", 3), GsonHelper.getAsInt(settings, "clearance", 2))));
        }
        parkWidgets=List.copyOf(parkDecorations);
        streetlights=List.copyOf(traffic);
        widgets = List.copyOf(decorations);
        beachWidgets = List.copyOf(beachDecorations);
        activeTemplates = List.copyOf(result);
        return activeTemplates;
    }

    /** 把主段和附属段组成一个规划候选；底层切片保持共享，不复制整栋 NBT。 */
    private Prepared assemble(Prepared main, Prepared addition, String side) {
        var geometry = MortalCityAssembly.attach(main.width(), main.depth(), addition.width(), addition.depth(), side);
        var pieces = List.of(new Piece(main, geometry.main()), new Piece(addition, geometry.addition()));
        List<MortalCityEntrances.Entrance> entrances = new ArrayList<>();
        for (Piece piece : pieces) for (var e : piece.template().entrances()) {
            var r = piece.bounds();
            boolean external = switch (e.side()) { case 0 -> r.maxZ() == geometry.depth(); case 1 -> r.x() == 0;
                case 2 -> r.z() == 0; default -> r.maxX() == geometry.width(); };
            if (!external) continue;
            double offset = e.side() % 2 == 0 ? (r.x() + e.offset() * (r.width() - 1)) / Math.max(1, geometry.width() - 1)
                    : (r.z() + e.offset() * (r.depth() - 1)) / Math.max(1, geometry.depth() - 1);
            entrances.add(new MortalCityEntrances.Entrance(e.side(), e.role(), offset, e.width()));
        }
        var g = main.generation();
        return new Prepared(main.groundY(), geometry.width(), geometry.depth(), main.front(), List.copyOf(entrances), null,
                new Generation(g.weight(), g.chance(), g.minDistance(), g.group(), 1,g.minimum()), pieces, main.alignment());
    }

    /** 查询最近城市的最终建筑规划，不加载或生成新区块；结果是模板中心的地面坐标。 */
    public BlockPos locateBuilding(ServerLevel level, String name, int x, int z) {
        var prepared=activeTemplates(level);
        var city=MortalCityAtlas.nearest(level.getSeed(),x,z);
        BlockPos best=null; double distance=Double.POSITIVE_INFINITY;
        int radius=MortalCityAtlas.MAX_RADIUS+234;
        for(int rx=Math.floorDiv(city.x()-radius,768);rx<=Math.floorDiv(city.x()+radius,768);rx++)
            for(int rz=Math.floorDiv(city.z()-radius,768);rz<=Math.floorDiv(city.z()+radius,768);rz++)
                for(var b:plan(level.getSeed(),rx,rz,prepared).buildings()) {
                    var id=buildingIds.get(prepared.get(b.template()));
                    if(!id.toString().equals(name)&&!id.getPath().endsWith("/"+name))continue;
                    int bx=(b.bounds().x()+b.bounds().maxX())/2,bz=(b.bounds().z()+b.bounds().maxZ())/2;
                    if(!city.contains(bx,bz))continue;
                    double d=Math.hypot(bx-x,bz-z);
                    if(d<distance){distance=d;best=new BlockPos(bx,64,bz);}
                }
        return best;
    }

    private synchronized MortalCityLayout.Plan plan(long seed, int x, int z, List<Prepared> prepared) {
        long key = key(x, z);
        var cached = plans.get(key);
        if (cached != null) return cached;
        List<MortalCityLayout.Footprint> footprints=new ArrayList<>();
        var metric=MortalCityRoadNetwork.metric(seed,x,z);
        for(var p:prepared) {
            var g=p.generation();var alignment=p.alignment();
            int parity=alignment==null?-1:MortalCityRoadNetwork.preferredParity(seed,x,z,alignment.slope());
            boolean matches=parity>=0;
            double weight=alignment!=null&&!matches&&!alignment.fallback()?0:g.weight();
            footprints.add(new MortalCityLayout.Footprint(p.width(),p.depth(),p.front(),weight,g.chance(),g.minDistance(),
                    g.group(),g.variant(),metric,parity));
        }
        if(!MortalCityAtlas.intersects(seed,new MortalCityLayout.Rect(x*768-234,z*768-234,x*768+1002,z*768+1002)))
            return new MortalCityLayout.Plan(List.of(),List.of(),List.of(),List.of());
        var civicSpecs=new ArrayList<MortalCityCivicSites.Spec>();
        for(int i=0;i<prepared.size();i++){
            var p=prepared.get(i);if(p.generation().minimum()>0)civicSpecs.add(new MortalCityCivicSites.Spec(i,p.width(),p.depth(),p.generation().minimum(),p.generation().group()));
        }
        var civic=MortalCityCivicSites.near(seed,x,z,civicSpecs);
        var original=MortalCityLayout.plan(seed,x,z,footprints);
        List<MortalCityLayout.Placement> buildings=new ArrayList<>();
        List<MortalCityLayout.Rect> lots=new ArrayList<>();
        for(var candidate:original.buildings()) {
            var data=prepared.get(candidate.template());
            var mapped=candidate;
            if(civic.stream().anyMatch(site->site.reserve().intersects(mapped.bounds())))continue;
            if(!MortalCityAtlas.buildable(seed,mapped.bounds()) || !MortalCityTerrain.buildable(seed,mapped.bounds()))continue;
            var lot=original.blocks().stream().filter(r->r.contains(candidate.bounds().x(),candidate.bounds().z())
                    &&r.contains(candidate.bounds().maxX()-1,candidate.bounds().maxZ()-1)).findFirst().orElseThrow();
            buildings.add(mapped);lots.add(lot);
        }
        var roads=new ArrayList<>(MortalCityCivicSites.clip(original.roads(),civic));
        for(var site:civic)if(site.regionX()==x&&site.regionZ()==z){
            buildings.add(site.building());lots.add(site.building().bounds());roads.addAll(site.roads());
        }
        cached=new MortalCityLayout.Plan(List.copyOf(roads),List.copyOf(lots),List.copyOf(buildings),original.networkRoads());
        plans.put(key, cached);
        if (plans.size() > 128) plans.remove(plans.keySet().iterator().next());
        return cached;
    }

    /**
     * 将当前区块反变换到模板空间，仅查询相交的 16×16 切片。
     * 原点可以不对齐区块，旋转后的方块状态和方块实体仍由原版结构放置器处理。
     */
    private void place(WorldGenLevel level, Prepared prepared, MortalCityLayout.Placement placement, BoundingBox box) {
        place(level,prepared,placement,box,0);
    }

    /** 沙滩组件使用实际地表高度；所有切片共享相同的垂直偏移，跨区块不会错层。 */
    private void place(WorldGenLevel level, Prepared prepared, MortalCityLayout.Placement placement, BoundingBox box, int offsetY) {
        int turn = placement.rotation();
        var origin = MortalCityTemplateTransform.templateOrigin(placement, prepared.width(), prepared.depth(), prepared.groundY()).offset(0,offsetY,0);
        if (!prepared.pieces().isEmpty()) {
            for (var piece : prepared.pieces()) {
                var bounds = MortalCityTemplateTransform.worldBounds(piece.bounds(), origin, turn);
                if (bounds.intersects(new MortalCityLayout.Rect(box.minX(), box.minZ(), box.maxX() + 1, box.maxZ() + 1)))
                    place(level, piece.template(), new MortalCityLayout.Placement(placement.template(), turn, bounds, placement.seed()), box, offsetY);
            }
            return;
        }
        var local = MortalCityTemplateTransform.localBounds(box, origin, turn);
        var settings = new StructurePlaceSettings().setBoundingBox(box).setRotation(ROTATIONS[turn])
                .setIgnoreEntities(true).setKnownShape(true);
        for (int sx = Math.floorDiv(Math.max(0, local.x()), 16); sx <= Math.floorDiv(Math.min(prepared.width() - 1, local.maxX() - 1), 16); sx++)
            for (int sz = Math.floorDiv(Math.max(0, local.z()), 16); sz <= Math.floorDiv(Math.min(prepared.depth() - 1, local.maxZ() - 1), 16); sz++) {
                var slice = prepared.source().slice(level,sx,sz);
                if (slice != null) slice.placeInWorld(level, origin, origin, settings, RandomSource.create(placement.seed()), 2);
            }
    }

    /** 规划与查找只读取尺寸和配置，不创建建筑方块。 */
    private synchronized Prepared templates(WorldGenLevel level,Building building){
        var cached=metadata.get(building.template());if(cached!=null)return cached;
        MortalCityTemplateIndex.Size size;
        var resource=ResourceLocation.fromNamespaceAndPath(building.template().getNamespace(),
                "structure/"+building.template().getPath()+".nbt");
        try(var input=level.getLevel().getServer().getResourceManager().getResourceOrThrow(resource).open()){
            size=MortalCityTemplateIndex.readSize(input);
        }catch(IOException error){throw new IllegalStateException("Cannot read city template: "+building.template(),error);}
        // 布局配置从当前数据包读取，旧存档中序列化的生成器参数也能获得高度修正。
        int groundY=building.groundY();
        int front=0;
        List<MortalCityEntrances.Entrance> entrances = List.of(new MortalCityEntrances.Entrance(0, MortalCityEntrances.Role.MAIN, 0.5, 5));
        var configId=ResourceLocation.fromNamespaceAndPath(building.template().getNamespace(),
                "city/buildings/"+building.template().getPath()+".json");
        JsonObject json = definitions.get(building.template());
        if (json == null) {
            var config=level.getLevel().getServer().getResourceManager().getResource(configId);
            if(config.isPresent()) try(var reader=config.get().openAsReader()) { json = GsonHelper.parse(reader); }
            catch(IOException error) { throw new IllegalStateException("Cannot read city building settings: " + configId, error); }
        }
        Generation generation = new Generation(10, 1, 0, building.template().toString(), 0,0);
        if (json != null) {
            groundY=GsonHelper.getAsInt(json,"ground_y",groundY);
            entrances = MortalCityEntrances.read(json);
            front = entrances.stream().filter(e -> e.role() == MortalCityEntrances.Role.MAIN).findFirst().orElseThrow().side();
            var settings = GsonHelper.getAsJsonObject(json, "generation", new JsonObject());
            generation = new Generation(GsonHelper.getAsDouble(settings, "weight", 10), GsonHelper.getAsDouble(settings, "chance", 1),
                    GsonHelper.getAsInt(settings, "min_distance", 0), GsonHelper.getAsString(settings, "group", building.template().toString()), 0,GsonHelper.getAsInt(settings,"min_per_city",0));
        }
        if(64L-groundY<level.getMinBuildHeight() || size.width()<=0 || size.depth()<=0 || size.height()<=0
                || size.width()>512 || size.depth()>512 || 64L-groundY+size.height()>level.getMaxBuildHeight())
            throw new IllegalArgumentException("City template exceeds lot or height: "+building.template());
        boolean decoration=json!=null && (json.has("road_attachment") || json.has("placement")
                && GsonHelper.getAsString(json.getAsJsonObject("placement"),"habitat","city").equals("park"));
        cached=new Prepared(groundY,size.width(),size.depth(),front,entrances,new LazyTemplate(resource,size,groundY,decoration),
                generation,List.of(),MortalCityRoadAlignment.read(json));
        metadata.put(building.template(),cached);
        return cached;
    }

    /** 每种模板独立加锁，不保留区块或世界引用。高楼保留更少的近期切片。 */
    private static final class LazyTemplate {
        private final ResourceLocation resource;
        private final MortalCityTemplateIndex.Size size;
        private final int groundY;
        private final boolean decoration;
        private final LinkedHashMap<Long,StructureTemplate> recent=new LinkedHashMap<>(16,0.75f,true);
        private MortalCityTemplateIndex index;

        LazyTemplate(ResourceLocation resource,MortalCityTemplateIndex.Size size,int groundY,boolean decoration){
            this.resource=resource;
            this.size=size;
            this.groundY=groundY;
            this.decoration=decoration;
        }

        synchronized StructureTemplate slice(WorldGenLevel level,int sx,int sz){
            long id=key(sx,sz);
            if(recent.containsKey(id))return recent.get(id);
            if(index==null){
                try(var input=level.getLevel().getServer().getResourceManager().getResourceOrThrow(resource).open()){
                    index=MortalCityTemplateIndex.read(input,size);
                }catch(IOException error){throw new IllegalStateException("Cannot index city template: "+resource,error);}
            }
            var part=index.slice(sx,sz,groundY,decoration);
            StructureTemplate template=null;
            if(part!=null){
                template=new StructureTemplate();
                template.load(level.registryAccess().lookupOrThrow(Registries.BLOCK),part);
            }
            recent.put(id,template);
            if(recent.size()>Math.clamp(1536/size.height(),6,24))recent.pollFirstEntry();
            return template;
        }
    }

    /** 有符号坐标无碰撞编码，负坐标区域与正坐标使用相同规则。 */
    private static long key(int x,int z) { return ((long) x << 32) ^ (z & 0xffffffffL); }
}
