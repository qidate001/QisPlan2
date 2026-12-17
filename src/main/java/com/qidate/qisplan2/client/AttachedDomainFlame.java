package com.qidate.qisplan2.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import com.qidate.qisplan2.ghost.domain.client.ClientGhostDomainManager;
import com.qidate.qisplan2.ghost.module.implementation.fire.GhostFireModuleDomain.GhostDomainFlames;
import com.qidate.qisplan2.ghost.domain.particle.DomainFlameOptions;
import com.qidate.qisplan2.ghost.isolation.client.ClientGhostIsolationManager;
import com.qidate.qisplan2.ghost.module.host.block.GhostBlockHosts;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import java.lang.ref.WeakReference;
import java.util.*;

/** 使用粒子图集批量绘制附着火焰，保留深度测试，不改变真实燃烧状态。 */
final class AttachedDomainFlame extends TextureSheetParticle {
    private static final Map<ClientLevel,Map<Object,WeakReference<AttachedDomainFlame>>> ACTIVE=new WeakHashMap<>();
    private final Entity target;
    private final BlockPos block;
    private final SpriteSet frames;
    private final int phase;
    private AABB bounds;
    private int faces;

    /** 同一目标的重复通知只续期和更新颜色，避免重复叠绘。 */
    static Particle attach(DomainFlameOptions options,ClientLevel world,double x,double y,double z,SpriteSet sprites){
        Entity entity=options.targetId()>0?world.getEntity(options.targetId()):null;
        if(options.targetId()>0&&entity==null)return null;
        BlockPos pos=entity==null?BlockPos.containing(x,y,z):null;
        Object key=entity==null?pos:entity.getId();
        var map=ACTIVE.computeIfAbsent(world,k->new HashMap<>());
        var ref=map.get(key);
        var fire=ref==null?null:ref.get();
        if(fire!=null&&fire.isAlive()&&fire.target==entity&&fire.frames==sprites){
            fire.refresh(options);
            return null;
        }
        // 原版粒子队列挤出旧对象时不保证调用 remove，定期回收失效索引。
        if(map.size()>=384){
            map.values().removeIf(value->value.get()==null);
            if(map.size()>=384)return null;
        }
        fire=new AttachedDomainFlame(world,x,y,z,entity,pos,sprites);
        fire.refresh(options);
        map.put(key,new WeakReference<>(fire));
        return fire;
    }

    /** 方块使用轮廓包围盒，薄地毯、台阶等不会悬空起火。 */
    private AttachedDomainFlame(ClientLevel world,double x,double y,double z,Entity entity,BlockPos pos,SpriteSet sprites){
        super(world,x,y,z);
        target=entity;block=pos;frames=sprites;phase=random.nextInt(8);hasPhysics=false;
        setSprite(frames.get(1,8));
        if(entity==null)updateShape();
        else setSize(entity.getBbWidth()*2,entity.getBbHeight()+1);
    }

    /** 每次续期保留动画相位。 */
    private void refresh(DomainFlameOptions options){
        var tint=options.color();setColor(tint.x,tint.y,tint.z);
        lifetime=age+(target==null?100:16);
    }

    /** 被相邻实心方块遮住的面不生成火幕。 */
    private void updateShape(){
        var state=level.getBlockState(block);
        var shape=state.getShape(level,block);
        bounds=shape.isEmpty()?new AABB(0,0,0,1,1,1):shape.bounds();
        faces=0;
        for(var direction:Direction.values()){
            var next=block.relative(direction);
            if(!level.getBlockState(next).isFaceSturdy(level,next,direction.getOpposite()))faces|=1<<direction.ordinal();
        }
        setBoundingBox(bounds.move(block).inflate(.1,1,.1));
    }

    /** 仅复核已命中的方块，域关闭、隔绝或宿主消失时停止续期。 */
    private boolean burning(){
        if(!level.hasChunkAt(block))return false;
        var host=GhostBlockHosts.find(level,block);
        if(host==null||host.getModules().stream().noneMatch(e->host.carriesModule(e.id())))return false;
        var dim=level.dimension().location();
        for(var domain:ClientGhostDomainManager.getDomains()){
            if(!domain.getDimension().equals(dim)||!domain.hasEffect(GhostDomainFlames.class)||!domain.contains(x,y,z)
                    ||!Objects.equals(domain.getSourceRegionUUID(),ClientGhostIsolationManager.getRegionId(dim,x,y,z)))continue;
            var color=domain.palette();setColor(color.red(),color.green(),color.blue());
            return true;
        }
        return false;
    }

    /** 实体跟随插值位置，方块分散复核，离开视距后释放。 */
    @Override public void tick(){
        if(++age>=lifetime){remove();return;}
        if(target!=null){
            if(!target.isAlive()||target.isRemoved()){remove();return;}
            setPos(target.getX(),target.getY(),target.getZ());
        }else if((age+phase)%8==0){
            if(!burning()){remove();return;}
            updateShape();
        }
    }

    /** 只清理自己的索引，以免旧粒子误删新绑定。 */
    @Override public void remove(){
        super.remove();
        var map=ACTIVE.get(level);
        if(map!=null)map.computeIfPresent(target==null?block:target.getId(),(k,v)->v.get()==this?null:v);
    }

    /** 与普通透明粒子共用一次图集提交。 */
    @Override public ParticleRenderType getRenderType(){return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;}

    /** 实体使用竖直广告牌逐层收窄，方块沿四周和顶面交叉燃烧。 */
    @Override public void render(VertexConsumer out,Camera camera,float partial){
        var eye=camera.getPosition();
        alpha=Math.min(1,(lifetime-age)/5F);
        if(target!=null){
            if(camera.getEntity()==target&&!camera.isDetached())return;
            var at=target.getPosition(partial).subtract(eye);
            float w=Math.max(.35F,target.getBbWidth()*1.45F);
            float h=Math.max(w*.7F,target.getBbHeight());
            int count=Math.clamp((int)Math.ceil(h/(w*.52)),1,8);
            double yaw=Math.toRadians(camera.getYRot()),dx=Math.cos(yaw),dz=Math.sin(yaw);
            for(int i=0;i<count;i++){
                double offset=w*(.39-i*.035);
                double width=w*(1-.38*i/count);
                sheet(out,at.x+dz*offset,at.y+i*h/count,at.z-dx*offset,dx*width,dz*width,Math.max(w,h/count*1.5),i);
            }
        }else{
            double x0=block.getX()+bounds.minX-eye.x-.012,x1=block.getX()+bounds.maxX-eye.x+.012;
            double z0=block.getZ()+bounds.minZ-eye.z-.012,z1=block.getZ()+bounds.maxZ-eye.z+.012;
            double cx=(x0+x1)*.5,cz=(z0+z1)*.5,base=block.getY()+bounds.minY-eye.y;
            double height=bounds.getYsize()+.55;
            if(open(Direction.NORTH))sheet(out,cx,base,z0,x1-x0,0,height,0);
            if(open(Direction.SOUTH))sheet(out,cx,base,z1,x0-x1,0,height,1);
            if(open(Direction.WEST))sheet(out,x0,base,cz,0,z0-z1,height,2);
            if(open(Direction.EAST))sheet(out,x1,base,cz,0,z1-z0,height,3);
            if(open(Direction.UP)){
                double top=base+bounds.getYsize()+.01;
                sheet(out,cx,top,cz,x1-x0,z1-z0,.9,4);
                sheet(out,cx,top,cz,x1-x0,z0-z1,.78,5);
            }
        }
    }

    /** 面可见性使用缓存结果。 */
    private boolean open(Direction face){return (faces&(1<<face.ordinal()))!=0;}

    /** 错开各层动画，同一张火焰面片的四个顶点始终使用相同颜色。 */
    private void sheet(VertexConsumer out,double cx,double base,double cz,double dx,double dz,double height,int index){
        setSprite(frames.get(1+((age/2+phase+index*3)&7),8));
        // 世界坐标已减去相机位置，统一让正面朝向观察者，避免背面剔除。
        if(dz*cx-dx*cz<0){dx=-dx;dz=-dz;}
        float u=getU0(),v=getU1();
        if((index&1)!=0){float swap=u;u=v;v=swap;}
        // 部分光影按三角形取单个顶点颜色。上下顶点异色会让同一面片沿对角线断色。
        // 用整张面片统一的提亮比例保留融合色，明暗变化交给纹理透明度和火舌叠加。
        vertex(out,cx-dx*.5,base,cz-dz*.5,u,getV1());
        vertex(out,cx+dx*.5,base,cz+dz*.5,v,getV1());
        vertex(out,cx+dx*.5,base+height,cz+dz*.5,v,getV0());
        vertex(out,cx-dx*.5,base+height,cz-dz*.5,u,getV0());
    }

    /** 全亮顶点不产生真实光源，也不触发区块光照更新。 */
    private void vertex(VertexConsumer out,double x,double y,double z,float u,float v){
        final float core=.14F;
        out.addVertex((float)x,(float)y,(float)z).setUv(u,v)
                .setColor(core+(1-core)*rCol,core+(1-core)*gCol,core+(1-core)*bCol,alpha*.91F).setLight(0xF000F0);
    }
}
