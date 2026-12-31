package com.qidate.qisplan2.ghost.module.host.painting;

import com.qidate.qisplan2.QisPlan2;
import com.qidate.qisplan2.entity.painting.GhostPaintingEntity;
import com.qidate.qisplan2.entity.ModularGhostEntity;
import com.qidate.qisplan2.ghost.module.form.GhostShape;
import com.qidate.qisplan2.entity.painting.GhostPaintingVariants;
import com.qidate.qisplan2.ghost.module.host.painting.PaintingWorlds.World;
import com.qidate.qisplan2.network.payload.PaintingPhotos.*;
import net.minecraft.Util;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.CompletableFuture;

/** 每份存档独立排队。主线程只分批读取目标区块，工作线程只接触颜色快照和画册文件。 */
@EventBusSubscriber(modid=QisPlan2.MODID)
public final class PaintingGallery {
    private final Map<String,World> queue=new LinkedHashMap<>();
    private final Map<String,Long> retryAfter=new HashMap<>();
    private final Set<String> reading=new HashSet<>();
    private final Map<ServerPlayer,Map<String,Long>> requests=new WeakHashMap<>();
    private final Map<String,byte[]> recent=new LinkedHashMap<>(16,.75f,true){
        @Override protected boolean removeEldestEntry(Map.Entry<String,byte[]> eldest){return size()>12;}
    };
    private Survey survey;
    private CompletableFuture<?> rendering;

    void enqueue(World world){
        if(world.region()>=0 && world.key().matches("w_[0-9]+"))queue.putIfAbsent(world.key(),world);
    }

    @SubscribeEvent public static void login(PlayerEvent.PlayerLoggedInEvent event){
        if(event.getEntity() instanceof ServerPlayer player)
            PacketDistributor.sendToPlayer(player,new Gallery(PaintingWorlds.get(player.serverLevel().getServer()).rows()));
    }

    static void refresh(MinecraftServer server){
        var packet=new Gallery(PaintingWorlds.get(server).rows());
        for(var player:server.getPlayerList().getPlayers())PacketDistributor.sendToPlayer(player,packet);
    }

    private static Path directory(MinecraftServer server){
        return server.getWorldPath(LevelResource.ROOT).resolve("data/qisplan2/paintings/rendered");
    }

    /** 客户端按可见画框请求，未完成时不提供旧照。旧存档缺图时也能按需补绘。 */
    public static void receive(ServerPlayer player,Request packet){
        var level=player.serverLevel();
        if(!(level.getEntity(packet.entity()) instanceof ModularGhostEntity frame)
                || player.distanceToSqr(frame)>192*192 || !frame.broadcastToPlayer(player))return;
        // 客户端只传实体编号。画幅始终由服务端已解析的可见外形决定。
        var body=frame.shapePlan().body();
        if(!(frame instanceof GhostPaintingEntity) && !body.renderer().equals(GhostShape.PICTURE))return;
        var variant=frame instanceof GhostPaintingEntity hung ? hung.getPaintingId() : body.asset();
        var name=variant.getPath();
        if(!name.matches("w_[0-9]+_(horizontal|vertical)"))return;
        var server=level.getServer();
        var book=PaintingWorlds.get(server);
        String key=GhostPaintingVariants.world(variant);
        var world=book.find(key);
        if(world==null || world.region()<0 || book.developing(key))return;
        var gallery=book.gallery;
        if(gallery.queue.containsKey(key) || gallery.retryAfter.getOrDefault(key,0L)>Util.getMillis())return;
        var seen=gallery.requests.computeIfAbsent(player,ignored->new HashMap<>());
        long now=Util.getMillis();
        if(seen.getOrDefault(name,0L)>now)return;
        seen.put(name,now+900);
        var bytes=gallery.recent.get(name);
        if(bytes!=null){
            PacketDistributor.sendToPlayer(player,new Photo(variant,bytes));
            return;
        }
        if(!gallery.reading.add(name))return;
        var path=directory(server).resolve(name+".png");
        CompletableFuture.supplyAsync(()->{
            try{
                if(Files.isRegularFile(path) && Files.size(path)<=600000)return Files.readAllBytes(path);
            }catch(IOException e){QisPlan2.LOGGER.warn("Cannot read painting {}",name,e);}
            return new byte[0];
        },Util.ioPool()).thenAcceptAsync(data->{
            gallery.reading.remove(name);
            if(!PaintingRaster.valid(data,GhostPaintingVariants.vertical(variant))){
                gallery.enqueue(world);
                return;
            }
            gallery.recent.put(name,data);
            if(player.connection.getConnection().isConnected() && player.serverLevel()==level
                    && level.getEntity(packet.entity())==frame)PacketDistributor.sendToPlayer(player,new Photo(variant,data));
        },server);
    }

    @SubscribeEvent public static void tick(ServerTickEvent.Post event){
        var server=event.getServer();
        var gallery=PaintingWorlds.get(server).gallery;
        if(gallery.queue.isEmpty() || gallery.rendering!=null)return;
        var world=gallery.queue.values().iterator().next();
        var level=world.level(server);
        if(level==null)return;
        try{
            if(gallery.survey==null)gallery.survey=new Survey(level,world);
            if(!gallery.survey.sample(level))return;
            var snapshot=gallery.survey.snapshot;
            gallery.survey=null;
            var directory=directory(server);
            gallery.rendering=CompletableFuture.supplyAsync(()->snapshot.render(world.key()),Util.backgroundExecutor())
                    .thenApplyAsync(images->{
                        try{
                            Files.createDirectories(directory);
                            for(var entry:images.entrySet()){
                                var file=directory.resolve(entry.getKey()+".png");
                                var temp=Files.createTempFile(directory,"develop-", ".tmp");
                                try{
                                    Files.write(temp,entry.getValue());
                                    Files.move(temp,file,StandardCopyOption.REPLACE_EXISTING);
                                }finally{Files.deleteIfExists(temp);}
                            }
                        }catch(IOException e){QisPlan2.LOGGER.warn("Unable to persist painting {}",world.key(),e);}
                        return images;
                    },Util.ioPool()).whenCompleteAsync((images,failure)->{
                        if(failure==null)gallery.recent.putAll(images);
                        else gallery.failed(world,failure);
                        gallery.queue.remove(world.key());
                        gallery.rendering=null;
                    },server);
        }catch(RuntimeException e){
            if(gallery.survey!=null)gallery.survey.release(level);
            gallery.survey=null;
            gallery.failed(world,e);
        }
    }

    private void failed(World world,Throwable error){
        queue.remove(world.key());
        retryAfter.put(world.key(),Util.getMillis()+30000);
        QisPlan2.LOGGER.warn("Cannot develop painting {}",world.key(),error);
    }

    /** 只取画心附近七乘七个区块。单次持有一个短时票据，不同步生成或读取整幅大地图。 */
    private static final class Survey {
        private static final TicketType<Long> TICKET=TicketType.create("qisplan2_painting_view",Long::compare);
        private static final int SIDE=PaintingRaster.SIZE/16;
        final PaintingRaster snapshot;
        final int minX,minZ;
        int index,section;
        ChunkPos pending;
        long deadline;

        Survey(ServerLevel level,World world){
            var center=new ChunkPos(world.spawn());
            minX=center.x-SIDE/2;
            minZ=center.z-SIDE/2;
            snapshot=new PaintingRaster(level.getHeight());
        }

        void release(ServerLevel level){
            if(pending!=null)level.getChunkSource().removeRegionTicket(TICKET,pending,0,pending.toLong());
            pending=null;
        }

        boolean sample(ServerLevel level){
            long until=System.nanoTime()+1_500_000L;
            var pos=new BlockPos.MutableBlockPos();
            do{
                int dx=index%SIDE,dz=index/SIDE;
                var chunks=level.getChunkSource();
                if(pending==null){
                    pending=new ChunkPos(minX+dx,minZ+dz);
                    chunks.addRegionTicket(TICKET,pending,0,pending.toLong());
                    deadline=Util.getMillis()+30000;
                }
                var chunk=chunks.getChunkNow(pending.x,pending.z);
                if(chunk==null){
                    if(Util.getMillis()>deadline)throw new IllegalStateException("Painting chunk timeout "+pending);
                    return false;
                }
                var part=chunk.getSection(section);
                if(!part.hasOnlyAir()){
                    for(int y=0;y<16;y++)for(int z=0;z<16;z++)for(int x=0;x<16;x++){
                        var state=part.getBlockState(x,y,z);
                        if(state.isAir())continue;
                        int localY=section*16+y;
                        pos.set(pending.getMinBlockX()+x,level.getMinBuildHeight()+localY,pending.getMinBlockZ()+z);
                        var color=state.getMapColor(chunk,pos);
                        if(color==MapColor.NONE)continue;
                        int rgb=color==MapColor.WATER?0x426f8c:color==MapColor.PLANT?0x497043:color.col;
                        snapshot.set(dx*16+x,localY,dz*16+z,rgb);
                    }
                }
                if(++section==level.getSectionsCount()){
                    release(level);
                    section=0;
                    index++;
                }
            }while(index<SIDE*SIDE && System.nanoTime()<until);
            return index==SIDE*SIDE;
        }
    }
}
