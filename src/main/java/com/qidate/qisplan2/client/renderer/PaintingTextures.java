package com.qidate.qisplan2.client.renderer;

import com.mojang.blaze3d.platform.NativeImage;
import com.qidate.qisplan2.QisPlan2;
import com.qidate.qisplan2.entity.painting.GhostPaintingEntity;
import com.qidate.qisplan2.entity.painting.GhostPaintingVariants;
import com.qidate.qisplan2.ghost.module.domain.GhostDirectory.Row;
import com.qidate.qisplan2.mixin.PaintingTabAccessor;
import com.qidate.qisplan2.network.payload.PaintingPhotos;
import com.qidate.qisplan2.network.payload.PaintingPhotos.*;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.system.MemoryUtil;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.*;

@EventBusSubscriber(modid=QisPlan2.MODID,value=Dist.CLIENT)
public final class PaintingTextures {
    private PaintingTextures(){}
    private static final Set<ResourceLocation> textures=new HashSet<>();
    private static final Map<ResourceLocation,Long> retry=new HashMap<>();
    private static final ResourceLocation DEVELOPING=ResourceLocation.fromNamespaceAndPath(QisPlan2.MODID,"dynamic/painting_ink");
    private static DynamicTexture ink;
    private static long lastFrame;

    public static void gallery(List<Row> rows){
        GhostPaintingVariants.gallery(rows);
        PaintingTabAccessor.qisplan2$invalidate(null);
    }

    /** 只为当前可见又缺图的动态画请求，同一画幅的多份画框合并。 */
    public static ResourceLocation texture(GhostPaintingEntity frame){
        return texture(frame.getId(),frame.getPaintingId(),frame.getVariant().texture());
    }

    public static ResourceLocation texture(int entityId, ResourceLocation variant, ResourceLocation texture){
        if(!variant.getPath().startsWith("w_") || textures.contains(variant))return texture;
        long now=Util.getMillis();
        if(now>=retry.getOrDefault(variant,0L) && Minecraft.getInstance().getConnection()!=null){
            retry.put(variant,now+1500);
            PacketDistributor.sendToServer(new Request(entityId));
        }
        if(ink==null){
            ink=new DynamicTexture(PaintingInk.WIDTH,PaintingInk.HEIGHT,true);
            Minecraft.getInstance().getTextureManager().register(DEVELOPING,ink);
        }
        if(now-lastFrame>=50 || lastFrame==0){
            lastFrame=now;
            var image=ink.getPixels();
            if(image!=null){
                PaintingInk.paint(now,image::setPixelRGBA);
                ink.upload();
            }
        }
        return DEVELOPING;
    }

    /** 1.21.1 的 NativeImage.read(byte[]) 将整份 PNG 放进 MemoryStack，大图会耗尽线程临时栈。 */
    public static NativeImage decode(byte[] png) throws IOException {
        ByteBuffer input=MemoryUtil.memAlloc(png.length);
        try{
            input.put(png).flip();
            return NativeImage.read(input);
        }finally{
            // STB 为解码后的像素单独分配内存，由 DynamicTexture 接管。
            MemoryUtil.memFree(input);
        }
    }

    public static void receive(Photo photo){
        var id=photo.variant();
        if(!id.getNamespace().equals(QisPlan2.MODID) || !id.getPath().matches("w_[0-9]+_(horizontal|vertical)"))return;
        if(textures.contains(id))return;
        var header=ByteBuffer.wrap(photo.png());
        boolean vertical=GhostPaintingVariants.vertical(id);
        if(header.remaining()<33 || header.getLong()!=0x89504E470D0A1A0AL || header.getInt(12)!=0x49484452
                || header.getInt(16)!=PaintingPhotos.width(vertical) || header.getInt(20)!=PaintingPhotos.height(vertical))return;
        try{
            var image=decode(photo.png());
            Minecraft.getInstance().getTextureManager().register(GhostPaintingVariants.get(id).texture(),new DynamicTexture(image));
            textures.add(id);
            retry.remove(id);
        }catch(IOException | RuntimeException e){
            retry.put(id,Util.getMillis()+30000);
            QisPlan2.LOGGER.warn("Unable to load painting {} ({} bytes), retrying in 30s",id,photo.png().length,e);
        }
    }

    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event){
        retry.clear();
        if(ink!=null)Minecraft.getInstance().getTextureManager().release(DEVELOPING);
        ink=null;
        lastFrame=0;
        for(var id:textures)Minecraft.getInstance().getTextureManager().release(GhostPaintingVariants.get(id).texture());
        textures.clear();
        gallery(GhostPaintingVariants.DEFAULTS);
    }
}
