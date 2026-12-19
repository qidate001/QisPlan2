package com.qidate.qisplan2.ghost.module.host.painting;

import com.qidate.qisplan2.ghost.domain.GhostDomainConflict;
import com.qidate.qisplan2.network.payload.PaintingTravelPayload;
import com.qidate.qisplan2.network.payload.PaintingPhotos;
import com.qidate.qisplan2.entity.painting.GhostPaintingVariants;
import com.qidate.qisplan2.ghost.partition.PartitionSpaceSavedData;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import java.util.*;

/** 大范围入画只记录几何和游标。验证负坐标遍历、分区占用和半层断点。 */
public final class PaintingCaptureTest {
    private PaintingCaptureTest(){}
    private static void check(boolean ok,String reason){if(!ok)throw new AssertionError(reason);}

    private static void travelPackets(){
        var buf=new net.minecraft.network.RegistryFriendlyByteBuf(io.netty.buffer.Unpooled.buffer(),net.minecraft.core.RegistryAccess.EMPTY);
        try{
            var packets=List.of(PaintingTravelPayload.START,PaintingTravelPayload.CANCEL,
                    new PaintingTravelPayload(PaintingTravelPayload.Stage.ARRIVED,"人间都市".repeat(8)),
                    new PaintingTravelPayload(PaintingTravelPayload.Stage.ARRIVED,""));
            for(var packet:packets)PaintingTravelPayload.CODEC.encode(buf,packet);
            for(var packet:packets)check(packet.equals(PaintingTravelPayload.CODEC.decode(buf)),"穿画阶段或题名丢失");
            check(!buf.isReadable(),"穿画数据包有多余字段");
        }finally{buf.release();}
    }

    private static void photos(){
        var request=new PaintingGallery.Session();
        var bytes=new byte[PaintingPhotos.TOTAL];
        bytes[0]=(byte)255;
        bytes[PaintingPhotos.size(false)+2]=(byte)255;
        var first=Arrays.copyOf(bytes,PaintingPhotos.CHUNK);
        check(!request.accept(new PaintingPhotos.Pixels(UUID.randomUUID(),0,first)),"错误会话不可上传");
        check(!request.accept(new PaintingPhotos.Pixels(request.token,1,first)),"乱序不能推进接收位置");
        for(int i=0;i<bytes.length;i+=PaintingPhotos.CHUNK){
            var part=Arrays.copyOfRange(bytes,i,Math.min(bytes.length,i+PaintingPhotos.CHUNK));
            check(request.accept(new PaintingPhotos.Pixels(request.token,i,part))==(i+part.length==bytes.length),"两张画必须完整接收");
        }
        for(boolean tall:new boolean[]{false,true}){
            var id=GhostPaintingVariants.id("w_7",tall);
            var variant=GhostPaintingVariants.get(id);
            check((variant.height()>variant.width())==tall && variant.texture().getPath().endsWith(tall?"w_7_vertical.png":"w_7_horizontal.png"),"画框与画幅应一致");
            try{
                var file=java.nio.file.Files.createTempFile("qis-gallery-", ".png");
                try{
                    PaintingGallery.save(file,bytes,tall);
                    var image=javax.imageio.ImageIO.read(file.toFile());
                    check(image.getWidth()==PaintingPhotos.width(tall) && image.getHeight()==PaintingPhotos.height(tall)
                            && (image.getRGB(0,0)&0xffffff)==(tall?255:0xff0000),"两个方向的像素顺序和画幅");
                }finally{java.nio.file.Files.deleteIfExists(file);}
            }catch(java.io.IOException e){throw new AssertionError(e);}
        }
    }

    public static void run(){
        photos();
        travelPackets();
        var center=new Vec3(-16.2,64,-3.5);
        var id=UUID.randomUUID();
        var outside=new GhostDomainConflict.Node(id,center,2048,120,1,1)
                .inIsolation(null,List.of(new AABB(-12,63,-4,-10,67,-2)));
        var inside=new GhostDomainConflict.Node(UUID.randomUUID(),center.add(60,0,0),12,120,3,1);
        var result=GhostDomainConflict.solve(List.of(outside,inside));
        var area=PaintingFootprint.freeze(result,id);
        var sphere=new PaintingFootprint(new GhostDomainConflict.Node(id,new Vec3(-8,-8,-8),40,1,1,1),List.of());
        check(sphere.coversLayer(new ChunkPos(-1,-1),-8) && !sphere.coversLayer(new ChunkPos(-1,-1),31)
                && !area.coversLayer(new ChunkPos(-1,-1),64),"完整层快速通道必须避开边界和隔绝裁剪");
        var edge=new ChunkPos(2,-1);
        check(sphere.band(edge,-64,319).equals(new PaintingFootprint.Band(-8,-8)),"相切的边缘实体不能被跳过");
        check(sphere.band(new ChunkPos(2,0),-64,319)==null,"无交集时不应加载");
        check(sphere.band(new ChunkPos(-1,-1),-64,319).equals(new PaintingFootprint.Band(-48,32)),"中心跨越负高度");
        var cylinder=new PaintingFootprint(new GhostDomainConflict.Node(id,new Vec3(-8,-8,-8),40,1,1,0),List.of());
        check(cylinder.band(edge,-64,319).equals(new PaintingFootprint.Band(-64,319)),"圆柱保留世界高度");
        var seen=new HashSet<Long>();
        for(long i=0;i<area.count();i++){
            var pos=area.chunk(i);
            check(seen.add(pos.toLong()) && Math.abs(pos.x+2)<=area.rings() && Math.abs(pos.z+1)<=area.rings(),"区块重复或越界");
        }
        check(area.span()==2 && area.chunk(0).x==-2 && area.chunk(0).z==-1,"负坐标分区中心");
        var partitions=new PartitionSpaceSavedData();
        long start=partitions.allocateSquare(area.span());
        check(partitions.allocateRegion()>start+1001,"跨分区画被后续分配覆盖");
        var world=new PaintingWorlds.World("w_0","大画",start,new BlockPos(3215,64,3212),area.span());
        var book=new PaintingWorlds();
        book.publish(world);
        var job=new PaintingCapture(Level.OVERWORLD,area,world,area.center().above(),-64,319);
        job.entrance=UUID.randomUUID();
        job.index=555;
        job.y=80;
        job.layerPlaced=true;
        job.blocks=12345678;
        job.rejected.add(UUID.randomUUID());
        book.capture(job);
        var saved=book.save(new CompoundTag(),null);
        var reloaded=PaintingWorlds.load(saved,null);
        var resumed=reloaded.capture();
        check(reloaded.find("w_0").equals(world) && resumed.world.equals(world)
                && resumed.index==555 && resumed.y==80 && resumed.layerPlaced && resumed.blocks==job.blocks
                && job.entrance.equals(resumed.entrance) && resumed.rejected.equals(job.rejected),"断点丢失");
        check(!resumed.area.owns(inside.center()) && !resumed.area.owns(new Vec3(-11,64,-3))
                && resumed.area.owns(center),"入画没有保留隔绝或嵌套裁剪");
        check(resumed.area.chunk(resumed.index).equals(area.chunk(job.index)),"断点发生偏移");
        System.out.println("Painting spiral, nested cuts, isolation, multi-region allocation and checkpoint passed");
    }
}
