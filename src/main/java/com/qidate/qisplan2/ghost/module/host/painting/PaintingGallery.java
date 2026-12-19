package com.qidate.qisplan2.ghost.module.host.painting;

import com.qidate.qisplan2.QisPlan2;
import com.qidate.qisplan2.entity.painting.GhostPaintingEntity;
import com.qidate.qisplan2.entity.painting.GhostPaintingVariants;
import com.qidate.qisplan2.network.payload.PaintingPhotos;
import com.qidate.qisplan2.network.payload.PaintingPhotos.*;
import net.minecraft.Util;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.CompletableFuture;

/** 一次入画只接受施术者的一组图。工作线程只处理像素与独立图片文件，不碰区块。 */
@EventBusSubscriber(modid=QisPlan2.MODID)
public final class PaintingGallery {
    private PaintingGallery(){}
    private static final Map<Object,Set<String>> SENT=new WeakHashMap<>();

    static final class Session {
        final UUID token=UUID.randomUUID();
        final long deadline=Util.getMillis()+12000;
        private final byte[] pixels=new byte[PaintingPhotos.TOTAL];
        private int next;
        private CompletableFuture<Boolean> write;

        boolean accept(Pixels p){
            if(write!=null || !token.equals(p.token()) || p.offset()!=next || next==pixels.length
                    || p.rgb().length!=Math.min(PaintingPhotos.CHUNK,pixels.length-next))return false;
            System.arraycopy(p.rgb(),0,pixels,next,p.rgb().length);
            next+=p.rgb().length;
            return next==pixels.length;
        }

        boolean saved(){
            return write!=null && !write.isCompletedExceptionally() && Boolean.TRUE.equals(write.getNow(false));
        }

        boolean waiting(){
            return Util.getMillis()<deadline && (write==null || !write.isDone());
        }
    }

    static Session request(ServerPlayer player,double radius){
        var session=new Session();
        PacketDistributor.sendToPlayer(player,new Shoot(session.token,radius));
        return session;
    }

    public static void receive(ServerPlayer player,Pixels packet){
        var server=player.serverLevel().getServer();
        var job=PaintingWorlds.get(server).capture();
        if(job==null || job.photo==null || !job.area.main().source().equals(player.getUUID()))return;
        var session=job.photo;
        if(!session.waiting() || !session.accept(packet))return;
        var directory=directory(server);
        var key=job.world.key();
        session.write=CompletableFuture.supplyAsync(()->{
            try{
                Files.createDirectories(directory);
                for(boolean vertical:new boolean[]{false,true}){
                    var file=directory.resolve(GhostPaintingVariants.id(key,vertical).getPath()+".png");
                    save(file,session.pixels,vertical);
                }
                return true;
            }catch(IOException | RuntimeException ex){
                QisPlan2.LOGGER.warn("Could not save painting photos for {}",key,ex);
                return false;
            }
        },Util.ioPool());
    }

    private static Path directory(MinecraftServer server){
        return server.getWorldPath(LevelResource.ROOT).resolve("data/qisplan2/paintings");
    }

    static void save(Path file,byte[] pixels,boolean vertical) throws IOException {
        int w=PaintingPhotos.width(vertical),h=PaintingPhotos.height(vertical);
        var image=new BufferedImage(w,h,BufferedImage.TYPE_INT_RGB);
        int i=vertical?PaintingPhotos.size(false):0;
        for(int y=0;y<h;y++)for(int x=0;x<w;x++){
            int rgb=((pixels[i++]&255)<<16)|((pixels[i++]&255)<<8)|(pixels[i++]&255);
            image.setRGB(x,y,rgb);
        }
        if(!ImageIO.write(image,"png",file.toFile()))throw new IOException("PNG writer unavailable");
    }

    @SubscribeEvent public static void login(PlayerEvent.PlayerLoggedInEvent event){
        if(event.getEntity() instanceof ServerPlayer player)
            PacketDistributor.sendToPlayer(player,new Gallery(PaintingWorlds.get(player.serverLevel().getServer()).rows()));
    }

    static void refresh(MinecraftServer server){
        var packet=new Gallery(PaintingWorlds.get(server).rows());
        for(var player:server.getPlayerList().getPlayers())PacketDistributor.sendToPlayer(player,packet);
    }

    /** 只为实际追踪到的画框下发对应方向，同一连接不重复下发。 */
    @SubscribeEvent public static void tracking(PlayerEvent.StartTracking event){
        if(!(event.getEntity() instanceof ServerPlayer player) || !(event.getTarget() instanceof GhostPaintingEntity frame))return;
        var variant=frame.getPaintingId();
        String name=variant.getPath();
        if(!name.matches("w_[0-9]+_(horizontal|vertical)"))return;
        var connection=player.connection;
        var sent=SENT.computeIfAbsent(connection,k->new HashSet<>());
        if(!sent.add(name))return;
        var server=player.serverLevel().getServer();
        var path=directory(server).resolve(name+".png");
        CompletableFuture.supplyAsync(()->{
            try{
                if(Files.isRegularFile(path) && Files.size(path)<=600000)return Files.readAllBytes(path);
            }catch(IOException e){QisPlan2.LOGGER.warn("Cannot load painting {}",name,e);}
            return null;
        },Util.ioPool()).thenAcceptAsync(bytes->{
            if(bytes==null){sent.remove(name);return;}
            if(connection.getConnection().isConnected())PacketDistributor.sendToPlayer(connection.player,new Photo(variant,bytes));
        },server);
    }
}
