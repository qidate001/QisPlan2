package com.qidate.qisplan2.client;

import com.qidate.qisplan2.ghost.domain.particle.DomainFlameOptions;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.TextureSheetParticle;

/** 全亮的上升火舌，共享原版火焰图集；不更新世界光照，不设置原版着火状态。 */
public final class DomainFlameParticle extends TextureSheetParticle {
    /** 每个火舌略有大小和速度差异，使用柔和消退而不是突然消失。 */
    private DomainFlameParticle(DomainFlameOptions options,ClientLevel level,double x,double y,double z,
            SpriteSet sprites) {
        super(level,x,y,z);
        setSprite(sprites.get(0,8));
        var color=options.color();setColor(color.x*.8F+.2F,color.y*.8F+.2F,color.z*.8F+.2F);
        quadSize=.28F+random.nextFloat()*.3F;lifetime=18+random.nextInt(12);
        xd=(random.nextDouble()-.5)*.025;zd=(random.nextDouble()-.5)*.025;
        yd=.055+random.nextDouble()*.05;hasPhysics=false;
    }
    /** 保留原版深度测试，墙后火焰不会透视；全亮只影响自身受光。 */
    @Override public int getLightColor(float partialTick){return 0xF000F0;}
    /** 图集透明混合避免每个目标单独切换渲染管线。 */
    @Override public ParticleRenderType getRenderType(){return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;}
    /** 向上漂移并在尾端收缩，使重复发射连成火舌。 */
    @Override public void tick(){
        super.tick();float remaining=1F-(float)age/lifetime;
        alpha=Math.min(.95F,remaining*2);quadSize*=.981F;
    }
    public static final class Provider implements ParticleProvider<DomainFlameOptions> {
        private final SpriteSet sprites;
        /** 图集仅由客户端资源重载提供。 */
        public Provider(SpriteSet sprites){this.sprites=sprites;}
        /** 网络数据只决定混色，运动表现由通用粒子解释。 */
        @Override public Particle createParticle(DomainFlameOptions options,ClientLevel level,
                double x,double y,double z,double xd,double yd,double zd){
            if(options.targetId()!=0)return AttachedDomainFlame.attach(options,level,x,y,z,sprites);
            return new DomainFlameParticle(options,level,x,y,z,sprites);
        }
    }
}
