package com.qidate.qisplan2.client.renderer;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.qidate.qisplan2.QisPlan2;
import com.qidate.qisplan2.core.ModSounds;
import com.qidate.qisplan2.ghost.domain.client.DomainRenderQuality;
import com.qidate.qisplan2.ghost.domain.client.renderer.GhostDomainRenderPipeline;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import org.lwjgl.opengl.GL11;

import java.io.IOException;

/** 通用双行题名。每次只烘焙两行游戏字体，后续在局部矩形内绘制纹饰、显字与溶解。 */
@EventBusSubscriber(modid=QisPlan2.MODID,value=Dist.CLIENT)
public final class TitleCard {
    private final String label;
    private static final int DURATION_MS=4600;
    private static ShaderInstance shader;
    private static TitleCard current;

    private final String name;
    private final ResourceLocation dimension;
    private TextureTarget mask;
    private long last,elapsed;
    private boolean soundPlayed;
    private float labelScale,nameScale;

    private TitleCard(String label,String name,ResourceLocation dimension){
        this.label=label;
        this.name=name;
        this.dimension=dimension;
    }

    public static void registerShader(RegisterShadersEvent event){
        clear();
        shader=null;
        if(!DomainRenderQuality.atmosphere())return;
        try{
            event.registerShader(new ShaderInstance(event.getResourceProvider(),
                    ResourceLocation.parse("qisplan2:painting_title"),DefaultVertexFormat.POSITION),value->shader=value);
        }catch(IOException | RuntimeException ex){
            QisPlan2.LOGGER.warn("Title card will use the simple HUD renderer",ex);
        }
    }

    /** 后来的题名替换当前题名，空主标题用于清除。只在客户端主线程调用。 */
    public static void show(String label,String name){
        clear();
        var level=Minecraft.getInstance().level;
        if(level!=null && !name.isBlank())current=new TitleCard(label,name,level.dimension().location());
    }

    static void clear(){
        if(current!=null && current.mask!=null)current.release();
        current=null;
    }

    private void release(){
        if(mask==null)return;
        mask.destroyBuffers();
        mask=null;
        Minecraft.getInstance().getMainRenderTarget().bindWrite(true);
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event){clear();}

    // 被转场接管的 HUD 没有 Post 事件，恢复绘制时再开始计时和播放音效。
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void afterHud(RenderGuiEvent.Post event){
        GuiGraphics graphics=event.getGuiGraphics();
        if(current!=null)current.draw(Minecraft.getInstance(),graphics);
    }

    private void draw(Minecraft mc,GuiGraphics g){
        if(mc.player==null || !mc.player.isAlive() || mc.level==null || !dimension.equals(mc.level.dimension().location())){
            clear();
            return;
        }
        long now=Util.getMillis();
        if(mc.screen!=null || mc.options.hideGui || mc.isPaused()){
            last=0;
            return;
        }
        // 只在题名首次显示时播放。暂停或隐藏 HUD 会重置 last，不能用它判断首次显示。
        if(!soundPlayed){
            soundPlayed=true;
            mc.getSoundManager().play(SimpleSoundInstance.forUI(ModSounds.GHOST_PAINTING_TITLE.get(),1f,.8f));
        }
        if(last!=0)elapsed+=Math.clamp(now-last,0L,100L);
        last=now;
        if(elapsed>=DURATION_MS){clear();return;}
        float seconds=elapsed*.001f;
        if(shader==null){simple(mc,g,seconds);return;}
        g.flush();
        if(mask==null){
            try{
                bake(mc,g);
            }catch(RuntimeException ex){
                release();
                shader=null;
                QisPlan2.LOGGER.warn("Title card mask unavailable, using simple HUD renderer",ex);
                simple(mc,g,seconds);
                return;
            }
        }

        var target=mc.getMainRenderTarget();
        float unit=Math.min(target.width/960f,target.height/540f);
        var previous=RenderSystem.getShader();
        boolean blend=GL11.glIsEnabled(GL11.GL_BLEND);
        boolean depth=GL11.glIsEnabled(GL11.GL_DEPTH_TEST);
        try{
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            RenderSystem.setShader(()->shader);
            shader.setSampler("Glyphs",mask.getColorTextureId());
            shader.safeGetUniform("Panel").set(500*unit/target.width,180*unit/target.height);
            shader.safeGetUniform("Title").set(seconds,mask.width/4f,labelScale,nameScale);
            GhostDomainRenderPipeline.drawFullscreenQuad();
        }finally{
            RenderSystem.setShader(()->previous);
            if(!blend)RenderSystem.disableBlend();
            if(!depth)RenderSystem.disableDepthTest();
        }
    }

    /** 两行各占 16 个字体单位，投影保持原版 GUI 坐标系，避免 GUI 缩放影响题名字号。 */
    private void bake(Minecraft mc,GuiGraphics g){
        int top=mc.font.width(label),bottom=mc.font.width(name);
        int width=Math.max(top,bottom)+6;
        labelScale=Math.min(2.4f,160f/Math.max(1,top));
        nameScale=Math.min(5f,430f/Math.max(1,bottom));
        var window=mc.getWindow();
        var pose=g.pose();
        pose.pushPose();
        try{
            mask=new TextureTarget(width*4,128,false,Minecraft.ON_OSX);
            mask.setFilterMode(GL11.GL_LINEAR);
            mask.setClearColor(0,0,0,0);
            mask.clear(Minecraft.ON_OSX);
            mask.bindWrite(true);
            pose.scale((float)(window.getWidth()/window.getGuiScale()/width),
                    (float)(window.getHeight()/window.getGuiScale()/32),1);
            g.drawString(mc.font,label,(width-top)/2,4,0xffffffff,false);
            g.drawString(mc.font,name,(width-bottom)/2,20,0xffffffff,false);
            g.flush();
        }finally{
            pose.popPose();
            mc.getMainRenderTarget().bindWrite(true);
        }
    }

    /** 安全模式与不支持离屏渲染的设备仍保留题名、上浮和渐隐。 */
    private void simple(Minecraft mc,GuiGraphics g,float t){
        float unit=Math.min(g.guiWidth()/960f,g.guiHeight()/540f);
        float fade=Mth.clamp((4.6f-t)/.85f,0,1);
        float lift=(float)Mth.smoothstep(Mth.clamp((t-.76f)/.65f,0,1));
        var pose=g.pose();
        pose.pushPose();
        pose.translate(g.guiWidth()*.5,g.guiHeight()*.5,0);
        pose.scale(unit,unit,1);
        int color=(int)(255*fade*Math.min(1,t/.4f))<<24|0xfaf4e8;
        if((color>>>24)>3){
            int reach=(int)(215*Mth.clamp((t-.35f)/.65f,0,1));
            if(reach>0)g.fill(-reach,25,reach,26,color);
            pose.pushPose();
            float small=Math.min(2.4f,160f/Math.max(1,mc.font.width(label)));
            pose.translate(0,-4*small-57*lift,0);
            pose.scale(small,small,1);
            g.drawCenteredString(mc.font,label,0,0,color);
            pose.popPose();
            float scale=Math.min(5f,430f/Math.max(1,mc.font.width(name)));
            int alpha=(int)(255*fade*Mth.clamp((t-1)/.55f,0,1));
            if(alpha>3){
                pose.translate(0,18-40*lift,0);
                pose.scale(scale,scale,1);
                g.drawCenteredString(mc.font,name,0,0,alpha<<24|0xfff9ef);
            }
        }
        pose.popPose();
    }
}
