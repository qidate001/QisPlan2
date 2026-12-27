package com.qidate.qisplan2.ghost.possession.data;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/**
 * 一只被驾驭的厉鬼当前的通用状态。
 *
 * <p>
 * 这里保存的是所有厉鬼都拥有的状态，
 * 与具体厉鬼的专属数据无关。
 * </p>
 *
 * <p>
 * 当前状态由玩家模块即时投影，legacyStunTicks 仅在读取旧附件时临时保存，
 * 迁移到具体模块时按该模块的恢复速度折算为负复苏。
 * </p>
 */
public record PossessedGhostState(

        /*
         * ============================================================
         * 复苏
         * ============================================================
         *
         * 负值 = 休眠期，0.0 = 进入复苏期
         * 1.0 = 完全复苏
         */
        double revival,

        /*
         * ============================================================
         * 当前强度
         * ============================================================
         *
         * 强度是所有厉鬼都拥有的通用状态。
         *
         * 它不是“本质强度”，
         * 也不是固定不变的属性。
         *
         * 厉鬼可以随着游戏进程增强或削弱。
         */
        double strength,

        /*
         * ============================================================
         * 浅死机
         * ============================================================
         */
        double shallowStun,

        /*
         * ============================================================
         * 手动沉睡，负复苏另外强制沉睡
         * ============================================================
         */
        boolean manualSleeping,

        /*
         * ============================================================
         * 永久死机
         * ============================================================
         */
        boolean permanentStun,

        /*
         * ============================================================
         * 上一次主动能力使用时间
         * ============================================================
         *
         * 使用 Minecraft GameTime。
         */
        long lastAbilityUseTick,
        long legacyStunTicks

) {

    /**
     * 浅死机最大值。
     */
    public static final double MAX_SHALLOW_STUN = 100.0D;


    /*
     * ============================================================
     * 数据校正
     * ============================================================
     */

    public PossessedGhostState {

        revival =
                Math.clamp(
                        revival,
                        -Double.MAX_VALUE,
                        1.0D
                );

        strength =
                Math.max(
                        0.0D,
                        strength
                );

        shallowStun =
                Math.clamp(
                        shallowStun,
                        0.0D,
                        MAX_SHALLOW_STUN
                );

        legacyStunTicks = Math.max(0L, legacyStunTicks);
    }


    /*
     * ============================================================
     * Codec
     * ============================================================
     */

    public static final Codec<PossessedGhostState> CODEC =
            RecordCodecBuilder.create(instance ->
                    instance.group(

                            Codec.DOUBLE
                                    .fieldOf("revival")
                                    .forGetter(
                                            PossessedGhostState::revival
                                    ),

                            Codec.DOUBLE
                                    .fieldOf("strength")
                                    .forGetter(
                                            PossessedGhostState::strength
                                    ),

                            Codec.DOUBLE
                                    .fieldOf("shallow_stun")
                                    .forGetter(
                                            PossessedGhostState::shallowStun
                                    ),

                            Codec.BOOL.optionalFieldOf("manualSleeping", false)
                                    .forGetter(PossessedGhostState::manualSleeping),

                            Codec.BOOL
                                    .optionalFieldOf(
                                            "permanent_stun",
                                            false
                                    )
                                    .forGetter(
                                            PossessedGhostState::permanentStun
                                    ),

                            Codec.LONG
                                    .optionalFieldOf(
                                            "last_ability_use_tick",
                                            Long.MIN_VALUE
                                    )
                                    .forGetter(
                                            PossessedGhostState::lastAbilityUseTick
                                    ),
                            Codec.LONG.optionalFieldOf("stun_ticks", 0L)
                                    .forGetter(PossessedGhostState::legacyStunTicks)

                    ).apply(
                            instance,
                            PossessedGhostState::new
                    )
            );


    /*
     * ============================================================
     * 网络同步
     * ============================================================
     */

    public static final StreamCodec<
            RegistryFriendlyByteBuf,
            PossessedGhostState
            > STREAM_CODEC =

            StreamCodec.composite(

                    ByteBufCodecs.DOUBLE,
                    PossessedGhostState::revival,

                    ByteBufCodecs.DOUBLE,
                    PossessedGhostState::strength,

                    ByteBufCodecs.DOUBLE,
                    PossessedGhostState::shallowStun,

                    ByteBufCodecs.BOOL,
                    PossessedGhostState::manualSleeping,

                    ByteBufCodecs.BOOL,
                    PossessedGhostState::permanentStun,

                    ByteBufCodecs.VAR_LONG,
                    PossessedGhostState::lastAbilityUseTick,

                    (revival, strength, reserve, sleeping, deadlocked, lastUse) ->
                            new PossessedGhostState(revival, strength, reserve, sleeping, deadlocked, lastUse, 0)
            );


    /*
     * ============================================================
     * 创建初始状态
     * ============================================================
     */

    /**
     * 创建一只刚刚被驾驭的厉鬼的初始状态。
     *
     * @param initialStrength 初始强度
     */
    public static PossessedGhostState create(
            double initialStrength
    ) {

        return new PossessedGhostState(
                0.0D,
                initialStrength,
                0.0D,
                false,
                false,
                Long.MIN_VALUE, 0
        );
    }


    /*
     * ============================================================
     * 状态判断
     * ============================================================
     */

    /**
     * 是否处于沉睡。
     */
    public boolean isSleeping() {

        return manualSleeping || revival < 0;
    }


    /**
     * 是否处于永久死机。
     */
    public boolean isPermanentlyStunned() {

        return permanentStun;
    }


    /**
     * 是否处于任何形式的死机。
     */
    public boolean isAnyStun() {

        return permanentStun
                || isSleeping();
    }
}