package com.qidate.qisplan2.ghost.module.host.painting;
import net.minecraft.core.Direction;
import com.qidate.qisplan2.entity.painting.GhostPaintingVariants;

import com.qidate.qisplan2.core.ModDimensions;
import com.qidate.qisplan2.ghost.module.domain.GhostDirectory;
import com.qidate.qisplan2.ghost.partition.PartitionSpaceManager;
import com.qidate.qisplan2.ghost.partition.PartitionSpaceSavedData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import java.util.*;

/** 全服唯一画册。编号只增不改，重命名不会改变分区、画框指向或已有来路。 */
public final class PaintingWorlds extends SavedData {
    private PaintingCapture capture;
    final PaintingGallery gallery=new PaintingGallery();
    private final Set<String> unfinished=new HashSet<>();

    boolean developing(String key){
        return unfinished.contains(key) || (capture!=null && capture.world.key().equals(key));
    }

    void finish(PaintingCapture job){
        capture(null);
        unfinished.remove(job.world.key());
        gallery.enqueue(job.world);
    }

    PaintingCapture capture(){return capture;}
    void capture(PaintingCapture job){capture=job;setDirty();}

    public record World(String key,String name,long region,BlockPos spawn,int span){
        /** 预设画名留空表示沿用语言包，改名后只保存玩家输入的原文。 */
        String label() { return name.isEmpty() && region < 0 ? GhostPaintingVariants.presetName(key) : name; }
        public World(String key,String name,long region,BlockPos spawn){this(key,name,region,spawn,1);}
        public ServerLevel level(MinecraftServer server){
            return server.getLevel(switch(key){
                case "core"->ModDimensions.PAINTING_CORE;
                case "city"->ModDimensions.MORTAL_CITY;
                default->ModDimensions.PARTITION_DIMENSION;
            });
        }
        /** 特殊世界独占维度，普通世界以申请的分区边界为准。 */
        public boolean contains(ServerLevel level,BlockPos pos){
            if(level!=level(level.getServer()))return false;
            if(region<0)return true;
            int size=PartitionSpaceManager.REGION_BLOCKS;
            int dx=Math.floorDiv(pos.getX(),size)-PartitionSpaceManager.getRegionX(region);
            int dz=Math.floorDiv(pos.getZ(),size)-PartitionSpaceManager.getRegionZ(region);
            return dx>=0 && dz>=0 && dx<span && dz<span;
        }
    }

    private final Map<String,World> entries=new LinkedHashMap<>();
    private final Map<String,Exit> exits=new HashMap<>();
    public record Exit(UUID id,BlockPos pos,Direction facing){}

    /** 只向驾驭与命令开放普通画，核心通行凭证不能作为可驾驭的衍生画。 */
    public static List<GhostDirectory.Row> derivatives(MinecraftServer server){
        return get(server).rows().stream().filter(row->!row.key().equals("core")).toList();
    }

    public PaintingWorlds(){
        entries.put("core",new World("core","",-1,new BlockPos(0,65,0)));
        entries.put("city",new World("city","",-1,new BlockPos(4,64,4)));
    }
    public static PaintingWorlds get(MinecraftServer server){
        return server.overworld().getDataStorage().computeIfAbsent(
                new Factory<>(PaintingWorlds::new,PaintingWorlds::load,null),"qisplan2_painting_worlds");
    }
    public World find(String key){return entries.get(key);}
    /** 仅在玩家穿画成功后查询一次。回程也可能落在另一幅画的分区内。 */
    String nameAt(ServerLevel level,BlockPos pos){
        if(level.dimension()==ModDimensions.PAINTING_CORE)return entries.get("core").label();
        if(level.dimension()==ModDimensions.MORTAL_CITY)return entries.get("city").label();
        if(level.dimension()==ModDimensions.PARTITION_DIMENSION){
            for(var world:entries.values())if(world.contains(level,pos))return world.label();
        }
        return "";
    }

    public List<GhostDirectory.Row> rows(){
        return entries.values().stream().map(w->new GhostDirectory.Row(w.key(),w.label())).toList();
    }
    public static boolean validName(String name){
        return !name.isBlank() && name.length()<=32 && name.chars().noneMatch(c->Character.isISOControl(c)||c==167);
    }
    public boolean rename(String key,String name){
        World old=find(key);
        if(old==null || !validName(name))return false;
        entries.put(key,new World(key,name.strip(),old.region(),old.spawn(),old.span()));
        setDirty();return true;
    }
    /** 源、目标区块一一对齐，整幅画从中心向外展开。 */
    World reserve(MinecraftServer server,String name,int span,BlockPos center){
        long region=PartitionSpaceSavedData.get(server).allocateSquare(span);
        int half=span*PartitionSpaceManager.REGION_BLOCKS/2;
        var pos=new BlockPos(PartitionSpaceManager.getRegionX(region)*PartitionSpaceManager.REGION_BLOCKS+half+(center.getX()&15),
                center.getY(),PartitionSpaceManager.getRegionZ(region)*PartitionSpaceManager.REGION_BLOCKS+half+(center.getZ()&15));
        return new World("w_"+region,name.isBlank()?"鬼画 "+region:name.strip(),region,pos,span);
    }
    public void publish(World world){
        entries.put(world.key(),world);
        if(capture!=null && capture.world.key().equals(world.key()))unfinished.add(world.key());
        setDirty();
    }
    public Exit exit(String key){return exits.get(key);}
    /** 新挂出的内画成为首选落点，其他内画仍能用来离开。 */
    public void mark(String key,Exit exit){exits.put(key,exit);setDirty();}
    public void forget(UUID id){
        if(exits.values().removeIf(exit->exit.id().equals(id)))setDirty();
    }

    @Override public CompoundTag save(CompoundTag tag,HolderLookup.Provider provider){
        ListTag list=new ListTag();
        for(var world:entries.values()){
            var entry=new CompoundTag();
            entry.putString("key",world.key());entry.putString("name",world.name());
            entry.putInt("span",world.span());
            entry.putLong("region",world.region());entry.putLong("spawn",world.spawn().asLong());
            if(developing(world.key()))entry.putBoolean("developing",true);
            var exit=exit(world.key());
            if(exit!=null){
                entry.putUUID("exit",exit.id());
                entry.putLong("pos",exit.pos().asLong());
                entry.putInt("face",exit.facing().get2DDataValue());
            }
            list.add(entry);
        }
        tag.putBoolean("localizedPresets",true);
        tag.put("worlds",list);
        if(capture!=null)tag.put("capture",capture.save());
        return tag;
    }
    public static PaintingWorlds load(CompoundTag tag,HolderLookup.Provider provider){
        var data=new PaintingWorlds();
        for(var raw:tag.getList("worlds",Tag.TAG_COMPOUND)){
            var entry=(CompoundTag)raw;
            String key=entry.getString("key");
            if(entry.getBoolean("developing"))data.unfinished.add(key);
            String name=entry.getString("name");
            // 旧存档没有区分预设名和手动改名，仅迁移对应编号的旧默认值。
            if (!tag.getBoolean("localizedPresets") && (("core".equals(key) && "鬼画核心".equals(name))
                    || ("city".equals(key) && "人间都市".equals(name)))) name="";
            data.entries.put(key,new World(key,name,entry.getLong("region"),BlockPos.of(entry.getLong("spawn")),Math.max(1,entry.getInt("span"))));
            if(entry.hasUUID("exit"))data.mark(key,new Exit(entry.getUUID("exit"),
                    BlockPos.of(entry.getLong("pos")),Direction.from2DDataValue(entry.getInt("face"))));
        }
        if(tag.contains("capture",Tag.TAG_COMPOUND))data.capture=PaintingCapture.load(tag.getCompound("capture"));
        return data;
    }
}
