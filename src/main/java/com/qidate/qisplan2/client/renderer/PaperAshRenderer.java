package com.qidate.qisplan2.client.renderer;
import com.qidate.qisplan2.QisPlan2;
import com.qidate.qisplan2.ghost.domain.GhostDomainConflict;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import com.qidate.qisplan2.ghost.domain.client.ClientGhostDomainManager;
import com.qidate.qisplan2.ghost.domain.client.DomainRenderQuality;
import com.qidate.qisplan2.ghost.domain.shape.SphereDomainShape;
import com.qidate.qisplan2.ghost.isolation.client.ClientGhostIsolationManager;
import com.qidate.qisplan2.ghost.isolation.client.ClientGhostIsolationCuboid;
import com.qidate.qisplan2.ghost.module.implementation.painting.GhostPaintingModuleDomain.PaperAsh;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import java.util.*;

/** 纸灰和天气共用渲染时机，双面纸灰沿用原版雨雪的深度规则，同一帧所有鬼画共用一个批次。 */
public final class PaperAshRenderer {
    private static final ResourceLocation ASH=ResourceLocation.fromNamespaceAndPath(QisPlan2.MODID,"textures/modules/ghost_painting/paper_ash.png");
    private static final Set<ResourceLocation> PERMANENT=new HashSet<>();
    private PaperAshRenderer(){}

    /** 由效果声明提供常驻维度，不根据模块 ID 选择渲染逻辑。 */
    public static void install(ResourceLocation module,PaperAsh effect){
        if(PERMANENT.isEmpty())NeoForge.EVENT_BUS.addListener(PaperAshRenderer::render);
        PERMANENT.add(effect.permanentDimension());
    }

    private record Bounds(double x,double y,double z,double radius,boolean sphere){
        double distance2(double px,double py,double pz){
            double dx=px-x,dy=sphere?py-y:0,dz=pz-z;
            return dx*dx+dy*dy+dz*dz;
        }
    }
    private record Region(UUID id,ClientGhostIsolationCuboid box){}
    private record Cut(Bounds area,double protectedRadius) {}
    private record Source(Bounds bounds,float visibility,UUID region,Cut[] cuts){
        /** 范围随鬼域移动，纸片留在原位。边缘逐渐淡入，吸收源头逐 tick 更新造成的跳变。 */
        float opacity(double x,double y,double z,UUID space){
            if(!Objects.equals(space,region))return 0;
            double d2=bounds.distance2(x,y,z);
            if(d2>=bounds.radius*bounds.radius)return 0;
            for(var cut:cuts)if((cut.protectedRadius<=0 || d2>cut.protectedRadius*cut.protectedRadius)
                    && cut.area.distance2(x,y,z)<=cut.area.radius*cut.area.radius)return 0;
            return visibility*(float)Math.min(1,(bounds.radius-Math.sqrt(d2))/.85);
        }
    }

    /** 只收集附近有纸灰的有效层。空间对抗只查询一次，不对每张纸片重建冲突图。 */
    private static void render(RenderLevelStageEvent event){
        if(event.getStage()!=RenderLevelStageEvent.Stage.AFTER_WEATHER)return;
        var level=Minecraft.getInstance().level;
        if(level==null)return;
        var dimension=level.dimension().location();
        boolean permanent=PERMANENT.contains(dimension);
        boolean lite=!DomainRenderQuality.full();
        int radius=lite?10:15;
        var camera=event.getCamera();
        Vec3 pos=camera.getPosition();
        var sources=new ArrayList<Source>();
        var regions=new ArrayList<Region>();
        if(!permanent){
            GhostDomainConflict.Result resolved=null;
            for(var domain:ClientGhostDomainManager.getDomains()){
                if(!domain.getDimension().equals(dimension)||!domain.hasEffect(PaperAsh.class)||domain.visibility()<=0)continue;
                if(resolved==null)resolved=ClientGhostDomainManager.conflict();
                var conflict=resolved;
                var b=new Bounds(domain.getX(),domain.getY(),domain.getZ(),domain.getRenderRadius(),domain.getShape() instanceof SphereDomainShape);
                if(b.radius<=0||b.distance2(pos.x,pos.y,pos.z)>(radius+b.radius)*(radius+b.radius))continue;
                var owner=conflict.nodes().stream().filter(n->n.id().equals(domain.getId())).findFirst().orElseThrow();
                var cuts=conflict.nodes().stream().filter(n->conflict.cuts(domain.getId(),n.id()))
                        .map(n->new Cut(new Bounds(n.center().x,n.center().y,n.center().z,conflict.cutRadius(owner,n),n.shape()==1),
                                conflict.protectedRadius(owner,n)))
                        .toArray(Cut[]::new);
                sources.add(new Source(b,domain.visibility(),domain.getSourceRegionUUID(),cuts));
            }
            if(sources.isEmpty())return;
            for(var region:ClientGhostIsolationManager.getRegions()){
                if(!region.getDimension().equals(dimension))continue;
                for(var box:region.getCuboids()){
                    if(box.minX()>pos.x+radius||box.maxX()+1<pos.x-radius||box.minY()>pos.y+radius||
                            box.maxY()+1<pos.y-radius||box.minZ()>pos.z+radius||box.maxZ()+1<pos.z-radius)continue;
                    regions.add(new Region(region.getId(),box));
                }
            }
        }
        double time=(level.getGameTime()+(double)event.getPartialTick().getGameTimeDeltaPartialTick(false))*.05;
        var look=camera.getLookVector();
        var pose=event.getPoseStack().last().pose();
        var buffer=Tesselator.getInstance().begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.POSITION_TEX_COLOR);
        PaperAshField.sample(pos.x,pos.y,pos.z,time,radius,lite,(seed,x,y,z,t)->{
            double dx=x-pos.x,dy=y-pos.y,dz=z-pos.z;
            if(dx*look.x()+dy*look.y()+dz*look.z()<-.2)return;
            double distance=Math.sqrt(dx*dx+dy*dy+dz*dz);
            if(distance<.6)return;
            float opacity=permanent?1:0;
            if(!permanent){
                UUID space=null;
                for(int i=0;i<regions.size();i++){
                    var region=regions.get(i);
                    if(region.box.contains(Mth.floor(x),Mth.floor(y),Mth.floor(z))){space=region.id;break;}
                }
                for(int i=0;i<sources.size();i++)opacity=Math.max(opacity,sources.get(i).opacity(x,y,z,space));
            }
            if(opacity<=0)return;
            opacity*=Math.min(1,Math.min((distance-.6)/.85,(radius-distance)/2.5));
            draw(buffer,pose,seed,(float)dx,(float)dy,(float)dz,t,opacity);
        });
        var mesh=buffer.build();
        if(mesh==null)return;
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.enableDepthTest();
        // 极佳画质按天气层深度与地形合成。缺少深度时，纸灰只会在天空前可见。
        // 其他画质直接绘制到主目标，只读场景深度，避免遮挡后续绘制。
        RenderSystem.depthMask(Minecraft.useShaderTransparency());
        RenderSystem.disableCull();
        try{
            RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
            RenderSystem.setShaderTexture(0,ASH);
            BufferUploader.drawWithShader(mesh);
        }finally{
            RenderSystem.enableCull();
            RenderSystem.disableBlend();
        }
    }

    /** 两根正交轴定义纸张的倾角和翻转，世界朝向从种子与时间推算，不随镜头转向。 */
    private static void draw(BufferBuilder buffer,Matrix4f pose,long seed,float x,float y,float z,double time,float alpha){
        // 同一片灰的缺口、灰度和翻动速度固定。缓慢偏航，随气流轻摆。
        float phase=((seed>>>40)&255)*.024543693F;
        float speed=.35F+.42F*((seed>>>56)&127)/127F;
        float drift=(float)((time*speed)%(Math.PI*2));
        float angle=phase+((seed&256)==0?drift:-drift);
        float tilt=((seed>>>24)&255)*.024543693F+.84F*Mth.sin(drift+phase)
                +.16F*Mth.sin(3*drift-phase);
        float size=.048F+.065F*((seed>>>48)&255)/255F;
        float width=size*(.54F+.30F*((seed>>>12)&15)/15F);
        float u=Mth.cos(angle),v=Mth.sin(angle);
        float ax=u*size,az=v*size;
        float bx=-v*width*Mth.cos(tilt),by=width*Mth.sin(tilt),bz=u*width*Mth.cos(tilt);
        float c=.47F+.35F*((seed>>>4)&255)/255F;
        // 4×4 焦纸残片共用一张纹理，保留一圈透明边以免线性过滤串色。
        float s=(seed&3)*.25F,t=((seed>>>2)&3)*.25F;
        buffer.addVertex(pose,x-ax-bx,y-by,z-az-bz).setUv(s,t).setColor(c,c,c,alpha);
        buffer.addVertex(pose,x+ax-bx,y-by,z+az-bz).setUv(s+.25F,t).setColor(c,c,c,alpha);
        buffer.addVertex(pose,x+ax+bx,y+by,z+az+bz).setUv(s+.25F,t+.25F).setColor(c,c,c,alpha);
        buffer.addVertex(pose,x-ax+bx,y+by,z-az+bz).setUv(s,t+.25F).setColor(c,c,c,alpha);
    }
}
