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
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.FlatLevelSource;
import net.minecraft.world.level.levelgen.flat.FlatLevelGeneratorSettings;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import java.util.*;

/** 人间都市最小生成器：固定街区、确定性选楼、当前区块独立落地。 */
public final class MortalCityGenerator extends FlatLevelSource {
    /** 首版街区为 192 格；建筑原点位于街区内 16 格，保持切片与区块对齐。 */
    public static final int CELL=192;
    public record Building(ResourceLocation template,int groundY){
        public static final Codec<Building> CODEC=RecordCodecBuilder.create(i->i.group(
                ResourceLocation.CODEC.fieldOf("template").forGetter(Building::template),
                Codec.INT.optionalFieldOf("ground_y",1).forGetter(Building::groundY)).apply(i,Building::new));
    }
    public static final MapCodec<MortalCityGenerator> CODEC=RecordCodecBuilder.mapCodec(i->i.group(
            FlatLevelGeneratorSettings.CODEC.fieldOf("settings").forGetter(MortalCityGenerator::settings),
            Building.CODEC.listOf().fieldOf("buildings").forGetter(g->g.buildings)).apply(i,MortalCityGenerator::new));
    private final List<Building> buildings;
    private final Map<ResourceLocation,Map<Long,StructureTemplate>> slices=new HashMap<>();

    /** 配置随世界生成设置保存；模板列表为空时拒绝创建错误维度。 */
    public MortalCityGenerator(FlatLevelGeneratorSettings settings,List<Building> buildings){
        super(settings);if(buildings.isEmpty())throw new IllegalArgumentException("City requires buildings");this.buildings=List.copyOf(buildings);
    }
    @Override protected MapCodec<? extends ChunkGenerator> codec(){return CODEC;}

    /** 不运行普通群系装饰；只写本区块，避免邻区生成顺序影响建筑。 */
    @Override public void applyBiomeDecoration(WorldGenLevel level,ChunkAccess chunk,StructureManager structures){
        int x0=chunk.getPos().getMinBlockX(),z0=chunk.getPos().getMinBlockZ();
        for(int x=x0;x<x0+16;x++)for(int z=z0;z<z0+16;z++){
            int lx=Math.floorMod(x,CELL),lz=Math.floorMod(z,CELL);
            boolean road=lx<8||lz<8;
            var state=road?Blocks.GRAY_CONCRETE.defaultBlockState():Blocks.SMOOTH_STONE.defaultBlockState();
            if((lx==4 && lz%8<4)||(lz==4 && lx%8<4))state=Blocks.YELLOW_CONCRETE.defaultBlockState();
            level.setBlock(new BlockPos(x,63,z),state,2);
        }
        int cellX=Math.floorDiv(x0,CELL),cellZ=Math.floorDiv(z0,CELL);
        long seed=level.getSeed() ^ ((long)cellX*341873128712L) ^ ((long)cellZ*132897987541L);
        Building selected=buildings.get(RandomSource.create(seed).nextInt(buildings.size()));
        int originX=cellX*CELL+16,originZ=cellZ*CELL+16;
        int sx=Math.floorDiv(x0-originX,16),sz=Math.floorDiv(z0-originZ,16);
        var slice=templates(level,selected).get(key(sx,sz));if(slice==null)return;
        var origin=new BlockPos(originX,64-selected.groundY(),originZ);
        var box=new BoundingBox(x0,level.getMinBuildHeight(),z0,x0+15,level.getMaxBuildHeight()-1,z0+15);
        slice.placeInWorld(level,origin,origin,new StructurePlaceSettings().setBoundingBox(box)
                .setIgnoreEntities(true).setKnownShape(true),RandomSource.create(seed ^ chunk.getPos().toLong()),2);
    }

    /** 首次使用时按水平区块建立模板切片；以后每区块只遍历自己那部分建筑。 */
    private synchronized Map<Long,StructureTemplate> templates(WorldGenLevel level,Building building){
        var cached=slices.get(building.template());if(cached!=null)return cached;
        // 两个模板解压后分别约 58/78 MiB，直接拆 NBT，避免同时保留完整模板和 save 副本。
        CompoundTag data;
        var resource=ResourceLocation.fromNamespaceAndPath(building.template().getNamespace(),
                "structure/"+building.template().getPath()+".nbt");
        try(var input=level.getLevel().getServer().getResourceManager().getResourceOrThrow(resource).open()){
            data=NbtIo.readCompressed(input,NbtAccounter.unlimitedHeap());
        }catch(IOException error){throw new IllegalStateException("Cannot read city template: "+building.template(),error);}
        var size=data.getList("size",3);
        if(size.size()!=3 || size.getInt(0)>176 || size.getInt(2)>176
                || 64-building.groundY()+size.getInt(1)>level.getMaxBuildHeight())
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
        cached=Map.copyOf(result);slices.put(building.template(),cached);return cached;
    }
    /** 有符号坐标无碰撞编码，负坐标区域与正坐标使用相同规则。 */
    private static long key(int x,int z){return ((long)x<<32)^(z&0xffffffffL);}
}
