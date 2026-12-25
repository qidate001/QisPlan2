package com.qidate.qisplan2.ghost.module.host.painting;

import com.qidate.qisplan2.ghost.domain.GhostDomainConflict;
import com.qidate.qisplan2.network.payload.PaintingTravelPayload;
import com.qidate.qisplan2.network.payload.PaintingPhotos;
import com.qidate.qisplan2.client.renderer.PaintingInk;
import com.qidate.qisplan2.client.renderer.PaintingTextures;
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
        var scene=new PaintingRaster(96);
        for(int z=0;z<112;z++)for(int x=0;x<112;x++){
            int h=10+(int)(2*Math.sin(x*.08)+1.5*Math.cos(z*.17));
            for(int y=0;y<=h;y++)scene.set(x,y,z,y==h?0x79984e:0x835139);
            if(h<9)scene.set(x,9,z,0x527f99);
        }
        for(int k=0;k<5;k++){
            int cx=56+(k%3-1)*24,cz=54+(k/3)*23;
            for(int x=-7;x<=7;x++)for(int z=-5;z<=5;z++){
                int roof=23-Math.abs(z)+(k==1?6:0);
                for(int y=10;y<roof;y++)scene.set(cx+x,y,cz+z,(x%4==0 && y==15)?0x4b555d:0xf6e2bb);
                scene.set(cx+x,roof,cz+z,0xb43a25);
            }
        }
        var random=new Random(457);
        for(int i=0;i<70;i++){
            int cx=random.nextInt(102)+5,cz=random.nextInt(102)+5;
            if(Math.abs(cz-55)<16 && Math.abs(cx-56)<20)continue;
            for(int y=10;y<20;y++)scene.set(cx,y,cz,0x543624);
            for(int x=-2;x<=2;x++)for(int z=-2;z<=2;z++)
                for(int y=17;y<=21-Math.abs(x*z);y++)scene.set(cx+x,y,cz+z,0x35683a);
        }
        var images=scene.render("w_7");
        for(boolean tall:new boolean[]{false,true}){
            var id=GhostPaintingVariants.id("w_7",tall);
            var variant=GhostPaintingVariants.get(id);
            check((variant.height()>variant.width())==tall && variant.texture().getPath().endsWith(tall?"w_7_vertical.png":"w_7_horizontal.png"),"画框与画幅应一致");
            byte[] bytes=images.get(id.getPath());
            check(PaintingRaster.valid(bytes,tall) && !PaintingRaster.valid(bytes,!tall),"画幅校验");
            try{
                check(bytes.length>65536,"解码回归样本必须超过 LWJGL 默认临时栈");
                try(var decoded=PaintingTextures.decode(bytes)){
                    check(decoded.getWidth()==PaintingPhotos.width(tall) && decoded.getHeight()==PaintingPhotos.height(tall),
                            "客户端必须能解码完整横竖画幅");
                    check((decoded.getPixelRGBA(15,15)>>>24)==255,"释放输入缓冲后画面应仍可读");
                }
                var image=javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(bytes));
                check(image.getWidth()==PaintingPhotos.width(tall) && image.getHeight()==PaintingPhotos.height(tall),"服务端画幅尺寸");
                int roof=0,grass=0;
                for(int y=0;y<image.getHeight();y++)for(int x=0;x<image.getWidth();x++){
                    int pixel=image.getRGB(x,y),r=pixel>>16&255,g=pixel>>8&255;
                    if(r>g+55)roof++;
                    if(g>r+16)grass++;
                }
                check(roof>500 && grass>500,"画面必须同时包含建筑和地形");
                java.nio.file.Files.write(java.nio.file.Path.of(id.getPath()+".png"),bytes);
            }catch(java.io.IOException e){throw new AssertionError(e);}
            bytes[bytes.length/2]^=1;
            check(!PaintingRaster.valid(bytes,tall),"损坏的画应自动重绘");
        }
        var ink=new java.awt.image.BufferedImage(PaintingInk.WIDTH,PaintingInk.HEIGHT,java.awt.image.BufferedImage.TYPE_INT_RGB);
        PaintingInk.paint(1000,ink::setRGB);
        int first=ink.getRGB(45,48);
        PaintingInk.paint(2100,ink::setRGB);
        check(first!=ink.getRGB(45,48),"未完成的画框应持续扭曲");
        try{javax.imageio.ImageIO.write(ink,"png",new java.io.File("developing.png"));}
        catch(java.io.IOException e){throw new AssertionError(e);}
    }

    public static void run(){
        photos();
        travelPackets();
        var center=new Vec3(-16.2,64,-3.5);
        var id=UUID.randomUUID();
        var outside=new GhostDomainConflict.Node(id,center,2048,120,1)
                .inIsolation(null,List.of(new AABB(-12,63,-4,-10,67,-2)));
        var inside=new GhostDomainConflict.Node(UUID.randomUUID(),center.add(60,0,0),12,120,1);
        var result=GhostDomainConflict.solve(List.of(outside,inside));
        var area=PaintingFootprint.freeze(result,id,1234.5);
        var mist=new GhostDomainConflict.Node(id,center,80,800,1);
        var eye=new GhostDomainConflict.Node(UUID.randomUUID(),center.add(2,0,0),80,900,1);
        var conflict=GhostDomainConflict.solve(List.of(mist,eye));
        for (var owner : List.of(mist,eye)) {
            var snapshot=PaintingFootprint.load(PaintingFootprint.freeze(conflict,owner.id(),owner.strength()).save());
            for(int x : new int[]{0,40,41,60,-79}) {
                var point=center.add(x,0,0);
                check(snapshot.owns(point)==conflict.owns(owner.id(),point),"入画快照保留同级入侵时的核心边界");
            }
        }
        var sphere=new PaintingFootprint(new GhostDomainConflict.Node(id,new Vec3(-8,-8,-8),40,1,1),List.of());
        check(sphere.coversLayer(new ChunkPos(-1,-1),-8) && !sphere.coversLayer(new ChunkPos(-1,-1),31)
                && !area.coversLayer(new ChunkPos(-1,-1),64),"完整层快速通道必须避开边界和隔绝裁剪");
        var edge=new ChunkPos(2,-1);
        check(sphere.band(edge,-64,319).equals(new PaintingFootprint.Band(-8,-8)),"相切的边缘实体不能被跳过");
        check(sphere.band(new ChunkPos(2,0),-64,319)==null,"无交集时不应加载");
        check(sphere.band(new ChunkPos(-1,-1),-64,319).equals(new PaintingFootprint.Band(-48,32)),"中心跨越负高度");
        var cylinder=new PaintingFootprint(new GhostDomainConflict.Node(id,new Vec3(-8,-8,-8),40,1,0),List.of());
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
        job.revival=37.25;
        job.y=area.center().getY();
        check(job.awaitingSupport(world.spawn()) && !job.awaitingSupport(world.spawn().east(16)),"只等待当前区块的支撑");
        job.y--;
        check(job.awaitingSupport(world.spawn()),"支撑层尚未完成时不能下落");
        job.y--;
        check(!job.awaitingSupport(world.spawn()),"搬完支撑层后恢复重力");
        job.entrance=UUID.randomUUID();
        job.movementOwner=UUID.randomUUID();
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
                && resumed.area.main().strength()==1234.5 && resumed.revival==job.revival && resumed.index==555 && resumed.y==80 && resumed.layerPlaced && resumed.blocks==job.blocks
                && job.movementOwner.equals(resumed.movementOwner) && job.entrance.equals(resumed.entrance) && resumed.rejected.equals(job.rejected),"断点丢失");
        check(!resumed.area.owns(inside.center()) && !resumed.area.owns(new Vec3(-11,64,-3))
                && resumed.area.owns(center),"入画没有保留隔绝或嵌套裁剪");
        check(resumed.area.chunk(resumed.index).equals(area.chunk(job.index)),"断点发生偏移");
        check(PaintingWorlds.load(book.save(new CompoundTag(),null),null).developing(world.key()),"读档不能提前展示半幅地形");
        book.finish(job);
        check(!PaintingWorlds.load(book.save(new CompoundTag(),null),null).developing(world.key()),"完成后允许新画和旧画补绘");
        System.out.println("Painting spiral, nested cuts, isolation, multi-region allocation and checkpoint passed");
    }
}
