package com.qidate.qisplan2.core;

import net.minecraft.core.particles.ParticleType;
import com.qidate.qisplan2.ghost.domain.particle.DomainFlameOptions;
import com.mojang.serialization.MapCodec;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.core.particles.SimpleParticleType;
import net.neoforged.neoforge.registries.DeferredHolder;

import static com.qidate.qisplan2.core.ModRegistries.PARTICLE_TYPES;

public class ModParticles {

    private ModParticles() {}

    public static void init() {
        /*
         * 故意留空。
         *
         * 调用这个方法本身，就会强制 JVM
         * 在正确的时机完成 ModParticles 的静态初始化。
         */
    }



    /** 通用可染色的域内火舌，保留原版粒子距离和数量限制。 */
    public static final DeferredHolder<ParticleType<?>,ParticleType<DomainFlameOptions>> DOMAIN_FLAME=
            PARTICLE_TYPES.register("domain_flame",()->new ParticleType<DomainFlameOptions>(false){
                @Override public MapCodec<DomainFlameOptions> codec(){return DomainFlameOptions.CODEC;}
                @Override public StreamCodec<? super RegistryFriendlyByteBuf,DomainFlameOptions> streamCodec(){return DomainFlameOptions.STREAM_CODEC;}
            });

    // 鬼黑雨
    public static final DeferredHolder<
            ParticleType<?>,
            SimpleParticleType
            > BLACK_RAIN =
            PARTICLE_TYPES.register(
                    "black_rain",
                    () -> new SimpleParticleType(false)
            );
}
