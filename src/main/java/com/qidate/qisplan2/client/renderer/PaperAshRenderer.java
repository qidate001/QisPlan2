package com.qidate.qisplan2.client.renderer;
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

/** 纸灰和天气共用渲染时机，双面纸片只读场景深度，同一帧所有鬼画共用一个批次。 */
public final class PaperAshRenderer {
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
        var buffer=Tesselator.getInstance().begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.POSITION_COLOR);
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
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();
        try{
            RenderSystem.setShader(GameRenderer::getPositionColorShader);
            BufferUploader.drawWithShader(mesh);
        }finally{
            RenderSystem.enableCull();
            RenderSystem.depthMask(true);
            RenderSystem.disableBlend();
        }
    }

    /** 两根正交轴定义纸张的倾角和翻转，世界朝向从种子与时间推算，不随镜头转向。 */
    private static void draw(BufferBuilder buffer,Matrix4f pose,long seed,float x,float y,float z,double time,float alpha){
        float angle=(float)((time*.84)%(Math.PI*2))+((seed>>>40)&255)*.024543693F;
        float tilt=(float)((time*1.37)%(Math.PI*2))+((seed>>>24)&255)*.024543693F;
        float size=.045F+.067F*((seed>>>48)&255)/255F;
        float u=Mth.cos(angle),v=Mth.sin(angle);
        float ax=u*size,az=v*size;
        float bx=-v*size*.65F*Mth.cos(tilt),by=size*.65F*Mth.sin(tilt),bz=u*size*.65F*Mth.cos(tilt);
        float c=.075F+.90F*((seed>>>55)&255)/255F;
        buffer.addVertex(pose,x-ax-bx,y-by,z-az-bz).setColor(c,c,c,alpha);
        buffer.addVertex(pose,x+ax-bx,y-by,z+az-bz).setColor(c,c,c,alpha);
        buffer.addVertex(pose,x+ax+bx,y+by,z+az+bz).setColor(c,c,c,alpha);
        buffer.addVertex(pose,x-ax+bx,y+by,z-az+bz).setColor(c,c,c,alpha);
    }
}
