package com.qidate.qisplan2.client.renderer;

import com.mojang.blaze3d.platform.NativeImage;
import com.qidate.qisplan2.QisPlan2;
import com.qidate.qisplan2.entity.painting.GhostPaintingVariants;
import com.qidate.qisplan2.ghost.module.domain.GhostDirectory.Row;
import com.qidate.qisplan2.mixin.PaintingTabAccessor;
import com.qidate.qisplan2.network.payload.PaintingPhotos;
import com.qidate.qisplan2.network.payload.PaintingPhotos.*;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.*;

/** 只在本机确认入画后短暂借用主相机。世界渲染完成、手和 HUD 绘制前取帧。 */
@EventBusSubscriber(modid=QisPlan2.MODID,value=Dist.CLIENT)
public final class PaintingCamera {
    private PaintingCamera(){}
    private static final Set<ResourceLocation> textures=new HashSet<>();
    private static long armedUntil;
    private static Session session;
    public record Shot(Vec3 position,float yaw,float pitch) {}

    private static final class Session {
        final ClientLevel level;
        final UUID token;
        final Shot[] shots;
        final byte[] rgb=new byte[PaintingPhotos.TOTAL];
        final long expires=Util.getMillis()+8000;
        int index,frames;
        boolean positioned;
        Session(ClientLevel level,Shoot request,Shot wide,Shot tall){
            this.level=level;
            token=request.token();
            shots=new Shot[]{wide,tall};
        }
    }

    public static void arm(){armedUntil=Util.getMillis()+5000;}
    public static void begin(Shoot request){
        var mc=Minecraft.getInstance();
        if(armedUntil==0 || Util.getMillis()>armedUntil || mc.player==null || mc.level==null
                || !Double.isFinite(request.radius()) || request.radius()<=0)return;
        armedUntil=0;
        var center=mc.player.getEyePosition();
        double range=Math.min(request.radius(),mc.options.getEffectiveRenderDistance()*12.0);
        var wide=choose(mc,center,Math.min(64,range*.64),false);
        var tall=choose(mc,center,Math.min(36,range*.39),true);
        session=new Session(mc.level,request,wide,tall);
    }

    /** 从环绕主体的机位中选无遮挡、地形起伏丰富的一侧。窄幅靠近主体，保留更多天空。 */
    private static Shot choose(Minecraft mc,Vec3 focus,double distance,boolean tall){
        var level=mc.level;
        Shot best=new Shot(focus,mc.player.getYRot(),mc.player.getXRot());
        double highest=-Double.MAX_VALUE;
        for(int i=0;i<12;i++){
            double angle=Math.toRadians(mc.player.getYRot()+i*30+(tall?15:0));
            var back=new Vec3(Math.sin(angle),0,-Math.cos(angle));
            var right=new Vec3(back.z,0,-back.x);
            var base=focus.add(back.scale(distance));
            var pos=BlockPos.containing(base);
            if(!level.hasChunkAt(pos))continue;
            int ground=level.getHeight(Heightmap.Types.MOTION_BLOCKING,pos.getX(),pos.getZ());
            double lift=Math.max(distance*(tall?.32:.48),ground+4-focus.y);
            var camera=base.add(0,Math.min(lift,distance*.85),0);
            if(!level.isEmptyBlock(BlockPos.containing(camera)))continue;
            double score=-i*.01;
            for(int j=-2;j<=2;j++){
                var point=focus.add(right.scale(distance*j*.19));
                var p=BlockPos.containing(point);
                if(!level.hasChunkAt(p))continue;
                int height=level.getHeight(Heightmap.Types.MOTION_BLOCKING,p.getX(),p.getZ());
                if(j!=0)point=point.add(0,Math.clamp(height+1-point.y,-distance*.25,distance*.4),0);
                var hit=level.clip(new ClipContext(camera,point,ClipContext.Block.VISUAL,ClipContext.Fluid.NONE,mc.player));
                if(hit.getType()==HitResult.Type.MISS)score+=j==0?9:2;
                else if(j==0)score-=8;
                score+=Math.min(.6,Math.abs(height-focus.y)*.04);
            }
            if(score<=highest)continue;
            highest=score;
            var delta=focus.subtract(camera);
            best=new Shot(camera,(float)Math.toDegrees(Math.atan2(-delta.x,delta.z)),
                    (float)Math.toDegrees(Math.atan2(-delta.y,delta.horizontalDistance()))-(tall?6:2));
        }
        return best;
    }

    public static Shot position(){
        if(session==null)return null;
        var mc=Minecraft.getInstance();
        if(mc.level!=session.level || mc.player==null || Util.getMillis()>session.expires){
            session=null;
            return null;
        }
        session.positioned=true;
        return session.shots[session.index];
    }

    public static boolean shooting(){return session!=null && session.positioned;}

    @SubscribeEvent public static void afterLevel(RenderLevelStageEvent event){
        if(!shooting() || event.getStage()!=RenderLevelStageEvent.Stage.AFTER_LEVEL)return;
        var current=session;
        var mc=Minecraft.getInstance();
        if(event.getCamera()!=mc.gameRenderer.getMainCamera())return;
        current.positioned=false;
        // 留三帧给剔除列表和光影历史更新。每个机位只回读一次。
        if(++current.frames<4)return;
        current.frames=0;
        try(var image=Screenshot.takeScreenshot(mc.getMainRenderTarget())){
            boolean vertical=current.index==1;
            int w=PaintingPhotos.width(vertical),h=PaintingPhotos.height(vertical);
            int sw=image.getWidth(),sh=image.getHeight();
            double scale=Math.min((double)sw/w,(double)sh/h);
            int cw=Math.max(1,(int)(scale*w)),ch=Math.max(1,(int)(scale*h));
            try(var crop=new NativeImage(w,h,false)){
                image.resizeSubRectTo((sw-cw)/2,(sh-ch)/2,cw,ch,crop);
                int k=vertical?PaintingPhotos.size(false):0;
                for(int y=0;y<h;y++)for(int x=0;x<w;x++){
                    int pixel=crop.getPixelRGBA(x,y);
                    current.rgb[k++]=(byte)pixel;
                    current.rgb[k++]=(byte)(pixel>>8);
                    current.rgb[k++]=(byte)(pixel>>16);
                }
            }
            if(++current.index==2){
                session=null;
                for(int i=0;i<current.rgb.length;i+=PaintingPhotos.CHUNK){
                    var bytes=Arrays.copyOfRange(current.rgb,i,Math.min(i+PaintingPhotos.CHUNK,current.rgb.length));
                    PacketDistributor.sendToServer(new Pixels(current.token,i,bytes));
                }
            }
        }catch(RuntimeException ex){
            session=null;
            QisPlan2.LOGGER.warn("Painting camera unavailable",ex);
        }
    }

    public static void gallery(List<Row> rows){
        GhostPaintingVariants.gallery(rows);
        PaintingTabAccessor.qisplan2$invalidate(null);
    }

    private static final ResourceLocation WIDE=GhostPaintingVariants.get(GhostPaintingVariants.LANDSCAPE).texture();
    private static final ResourceLocation TALL=GhostPaintingVariants.get(GhostPaintingVariants.id("city",true)).texture();

    public static ResourceLocation texture(ResourceLocation variant,ResourceLocation texture){
        String key=variant.getPath();
        if(key.startsWith("w_") && !textures.contains(variant))
            return GhostPaintingVariants.vertical(variant)?TALL:WIDE;
        return texture;
    }

    public static void receive(Photo photo){
        var id=photo.variant();
        if(!id.getNamespace().equals(QisPlan2.MODID) || !id.getPath().matches("w_[0-9]+_(horizontal|vertical)"))return;
        var header=ByteBuffer.wrap(photo.png());
        boolean vertical=GhostPaintingVariants.vertical(id);
        if(header.remaining()<33 || header.getLong()!=0x89504E470D0A1A0AL || header.getInt(12)!=0x49484452
                || header.getInt(16)!=PaintingPhotos.width(vertical) || header.getInt(20)!=PaintingPhotos.height(vertical))return;
        try{
            var image=NativeImage.read(photo.png());
            Minecraft.getInstance().getTextureManager().register(GhostPaintingVariants.get(id).texture(),new DynamicTexture(image));
            textures.add(id);
        }catch(IOException | RuntimeException e){
            QisPlan2.LOGGER.warn("Unable to load painting {}",id,e);
        }
    }

    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event){
        session=null;
        armedUntil=0;
        for(var id:textures)Minecraft.getInstance().getTextureManager().release(GhostPaintingVariants.get(id).texture());
        textures.clear();
        gallery(GhostPaintingVariants.DEFAULTS);
    }
}
