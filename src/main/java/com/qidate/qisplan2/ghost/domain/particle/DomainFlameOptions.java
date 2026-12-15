package com.qidate.qisplan2.ghost.domain.particle;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.qidate.qisplan2.core.ModParticles;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.ExtraCodecs;
import org.joml.Vector3f;

/** 共用粒子数据协议；此类不引用客户端渲染类型，专用服务端也可安全编码。 */
public record DomainFlameOptions(Vector3f color,int targetId) implements ParticleOptions {
    /** 零表示普通火星，负值表示客户端采样的方块，正值绑定实体。 */
    public DomainFlameOptions(Vector3f color){this(color,0);}
    public static final MapCodec<DomainFlameOptions> CODEC=RecordCodecBuilder.mapCodec(instance->instance.group(
            ExtraCodecs.VECTOR3F.fieldOf("color").forGetter(DomainFlameOptions::color),
            Codec.INT.optionalFieldOf("target",0).forGetter(DomainFlameOptions::targetId)
    ).apply(instance,DomainFlameOptions::new));
    public static final StreamCodec<RegistryFriendlyByteBuf,DomainFlameOptions> STREAM_CODEC=
            StreamCodec.composite(ByteBufCodecs.VECTOR3F,DomainFlameOptions::color,
                    ByteBufCodecs.VAR_INT,DomainFlameOptions::targetId,DomainFlameOptions::new);
    /** 复制颜色向量，避免外部修改已排队的网络数据。 */
    public DomainFlameOptions {color=new Vector3f(color);}
    /** 粒子类型在通用注册阶段创建。 */
    @Override public ParticleType<DomainFlameOptions> getType(){return ModParticles.DOMAIN_FLAME.get();}
}
