package com.qidate.qisplan2.client.renderer;
import com.qidate.qisplan2.ghost.module.domain.GhostDirectory;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.qidate.qisplan2.QisPlan2;
import com.qidate.qisplan2.client.screen.AbilityWheelScreen;
import com.qidate.qisplan2.client.screen.PossessionScreen.PossessionScreen;
import com.qidate.qisplan2.core.ModDimensions;
import com.qidate.qisplan2.ghost.domain.client.DomainRenderQuality;
import com.qidate.qisplan2.ghost.domain.client.renderer.GhostDomainColorTarget;
import com.qidate.qisplan2.ghost.domain.client.renderer.GhostDomainRenderPipeline;
import com.qidate.qisplan2.network.payload.PaintingTravelPayload;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.ReceivingLevelScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import org.lwjgl.opengl.GL11;

import java.io.IOException;

/** 推近出发地快照，待墨色完全盖住场景再切换到实时目的地。 */
@EventBusSubscriber(modid=QisPlan2.MODID,value=Dist.CLIENT)
public final class PaintingTransition {
    private static final GhostDomainColorTarget snapshot=new GhostDomainColorTarget();
    private static ShaderInstance shader;
    private static int texture=-1;
    private static Journey journey;

    private PaintingTransition(){}

    public static void registerShader(RegisterShadersEvent event){
        reset();
        PaintingTitle.registerShader(event);
        shader=null;
        if(!DomainRenderQuality.atmosphere())return;
        try{
            event.registerShader(new ShaderInstance(event.getResourceProvider(),
                    ResourceLocation.parse("qisplan2:painting_transition"),DefaultVertexFormat.POSITION),value->shader=value);
        }catch(IOException | RuntimeException ex){
            QisPlan2.LOGGER.warn("Painting transition unavailable, using vanilla loading screen",ex);
        }
    }

    private static boolean panel(Screen screen){
        return screen instanceof PossessionScreen possession && possession.showingDirectory()
                || screen instanceof AbilityWheelScreen wheel && wheel.hasDirectoryActions();
    }

    public static void receive(PaintingTravelPayload packet){
        var mc=Minecraft.getInstance();
        switch(packet.stage()){
            case START -> {
                PaintingTitle.clear();
                if(shader==null || mc.level==null || mc.player==null)return;
                if(texture<0 && capture(mc,false)<0)return;
                journey=new Journey();
            }
            case ARRIVED -> {
                // 同维度切画时原版不会切换屏幕。
                if(panel(mc.screen))mc.setScreen(null);
                if(journey!=null)journey.arrived=Util.getMillis();
                PaintingTitle.queue(GhostDirectory.Row.label(packet.name()).getString());
            }
            case CANCEL -> {reset();PaintingTitle.clear();}
        }
    }

    /** 在面板遮住世界前只取一帧。普通游戏过程不复制颜色，也不创建常驻缓冲。 */
    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void beforeHud(RenderGuiEvent.Pre event){
        var mc=Minecraft.getInstance();
        if(!active()){
            if(shader!=null && panel(mc.screen)){
                if(texture<0)capture(mc,false);
            }else if(texture>=0)reset();
            return;
        }
        if(mc.screen==null){
            if(draw(mc,event.getGuiGraphics(),false))event.setCanceled(true);
        }else if(mc.screen instanceof ReceivingLevelScreen || panel(mc.screen)){
            event.setCanceled(true);
        }
    }

    /** 原版换维度时会额外渲染一帧没有 HUD 的加载画面。只接管绘制，保留其 tick 与关闭条件。 */
    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void beforeScreen(ScreenEvent.Render.Pre event){
        if((event.getScreen() instanceof ReceivingLevelScreen || panel(event.getScreen())) && active()
                && draw(Minecraft.getInstance(),event.getGuiGraphics(),true))event.setCanceled(true);
    }

    private static boolean active(){
        if(journey!=null && Util.getMillis()-journey.started>35000)reset();
        return journey!=null;
    }

    private static int capture(Minecraft mc,boolean destination){
        try{
            if(destination)return GhostDomainColorTarget.captureSmooth(mc.getMainRenderTarget());
            texture=snapshot.copyFrom(mc.getMainRenderTarget(),GL11.GL_LINEAR);
            return texture;
        }catch(RuntimeException ex){
            QisPlan2.LOGGER.warn("Cannot capture painting scene, using vanilla loading screen",ex);
            shader=null;
            reset();
            return -1;
        }
    }

    private static boolean draw(Minecraft mc,GuiGraphics graphics,boolean loading){
        long now=Util.getMillis();
        boolean ready=false;
        if(!loading && journey.arrived!=0 && mc.level!=null && mc.player!=null){
            var pos=mc.player.blockPosition();
            ready=mc.level.hasChunkAt(pos) && (mc.levelRenderer.isSectionCompiled(pos)
                    || mc.player.isSpectator() || mc.level.isOutsideBuildHeight(pos) || now-journey.arrived>3000);
            if(now-journey.arrived>8000)ready=true;
        }
        float ink=journey.advance(now,ready);
        if(ink<0){
            reset();
            return false;
        }
        graphics.flush();
        int live=journey.revealing && ink<1f?capture(mc,true):texture;
        if(live<0)return false;
        var previous=RenderSystem.getShader();
        boolean blend=GL11.glIsEnabled(GL11.GL_BLEND);
        boolean depth=GL11.glIsEnabled(GL11.GL_DEPTH_TEST);
        try{
            RenderSystem.disableBlend();
            RenderSystem.setShader(()->shader);
            shader.setSampler("OriginSampler",texture);
            shader.setSampler("DiffuseSampler",live);
            var target=mc.getMainRenderTarget();
            shader.safeGetUniform("Travel").set(ink,journey.elapsed*.001f,
                    (float)target.width/target.height,mc.options.screenEffectScale().get().floatValue());
            shader.safeGetUniform("Style").set(journey.revealing?1f:0f,
                    journey.revealing && mc.level!=null && mc.level.dimension()==ModDimensions.PAINTING_CORE?1f:0f,
                    DomainRenderQuality.full()?0f:1f);
            GhostDomainRenderPipeline.drawFullscreenQuad();
            return true;
        }finally{
            RenderSystem.setShader(()->previous);
            if(blend)RenderSystem.enableBlend();
            if(!depth)RenderSystem.disableDepthTest();
        }
    }

    /** 以真实帧间隔推进。慢加载停留在流动的墨色中，单帧长阻塞不吞掉整段显色。 */
    private static final class Journey {
        private static final long PUSH_MS=1150, HOLD_MS=100, REVEAL_MS=1850;
        final long started=Util.getMillis();
        long last=started,arrived,elapsed,revealStart;
        boolean revealing;

        float advance(long now,boolean ready){
            elapsed+=Math.clamp(now-last,0L,100L);
            last=now;
            if(!revealing && ready && elapsed>=PUSH_MS+HOLD_MS){
                revealing=true;
                revealStart=elapsed;
            }
            if(!revealing)return Math.min(1f,elapsed/(float)PUSH_MS);
            return 1f-(elapsed-revealStart)/(float)REVEAL_MS;
        }
    }

    /** 转场接管 HUD 时不会收到 Post。正常 HUD 恢复后再开始计时。 */
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void afterHud(RenderGuiEvent.Post event){
        if(journey==null)PaintingTitle.render(event.getGuiGraphics());
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event){reset();PaintingTitle.clear();}

    private static void reset(){
        journey=null;
        texture=-1;
        snapshot.release();
    }
}
