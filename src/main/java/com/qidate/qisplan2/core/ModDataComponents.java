package com.qidate.qisplan2.core;

import com.mojang.serialization.Codec;
import com.qidate.qisplan2.ghost.module.data.GhostModuleData;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.network.codec.ByteBufCodecs;
import net.neoforged.neoforge.registries.DeferredHolder;

import java.util.List;

import static com.qidate.qisplan2.core.ModRegistries.DATA_COMPONENTS;

public class ModDataComponents {

    private ModDataComponents() {}

    public static void init() {
        /*
         * 故意留空。
         *
         * 调用这个方法本身，就会强制 JVM
         * 在正确的时机完成 ModDataComponents 的静态初始化。
         */
    }

    /** 外壳与模块实例分别存储。清空模块后仍保留原本的物理形态。 */
    public static final DeferredHolder<DataComponentType<?>,DataComponentType<String>> GHOST_SHELL =
            DATA_COMPONENTS.register("ghost_shell", () -> DataComponentType.<String>builder()
                    .persistent(Codec.STRING).networkSynchronized(ByteBufCodecs.STRING_UTF8).build());

    // 厉鬼模块列表
    public static final DeferredHolder<
            DataComponentType<?>,
            DataComponentType<List<GhostModuleData.Entry>>
            > GHOST_MODULES =
            DATA_COMPONENTS.register(
                    "ghost_modules",
                    () -> DataComponentType
                            .<List<GhostModuleData.Entry>>builder()
                            .persistent(GhostModuleData.CODEC)
                            .networkSynchronized(
                                    ByteBufCodecs.fromCodec(
                                            GhostModuleData.CODEC
                                    )
                            )
                            .build()
            );


    // 鬼皮箱ID
    public static final DeferredHolder<
            DataComponentType<?>,
            DataComponentType<Long>
            > GHOST_LEATHER_BOX_REGION_ID =
            DATA_COMPONENTS.register(
                    "ghost_leather_box_region_id",
                    () ->
                            DataComponentType
                                    .<Long>builder()
                                    .persistent(
                                            Codec.LONG
                                    )
                                    .networkSynchronized(
                                            ByteBufCodecs.VAR_LONG
                                    )
                                    .build()
            );

    // 鬼雨伞开关状态
    public static final DeferredHolder<
            DataComponentType<?>,
            DataComponentType<Long>
            > GHOST_UMBRELLA_OPENED_AT =
            DATA_COMPONENTS.register(
                    "ghost_umbrella_opened_at",
                    () -> DataComponentType
                            .<Long>builder()
                            .persistent(Codec.LONG)
                            .networkSynchronized(
                                    ByteBufCodecs.VAR_LONG
                            )
                            .build()
            );

    // 鬼签死机结束时间
    public static final DeferredHolder<
            DataComponentType<?>,
            DataComponentType<Long>
            > GHOST_DIVINATION_CRASHED_UNTIL =
            DATA_COMPONENTS.register(
                    "ghost_divination_crashed_until",
                    () -> DataComponentType.<Long>builder()
                            .persistent(Codec.LONG)
                            .networkSynchronized(
                                    ByteBufCodecs.VAR_LONG
                            )
                            .build()
            );
}
