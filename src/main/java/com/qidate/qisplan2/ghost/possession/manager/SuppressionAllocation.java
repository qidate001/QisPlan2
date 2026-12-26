package com.qidate.qisplan2.ghost.possession.manager;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

/** 仅用于读取旧存档中的配平槽位。 */
public record SuppressionAllocation(
        int slotIndex,
        double x,
        double y
) {

    public static final Codec<SuppressionAllocation> CODEC =
            RecordCodecBuilder.create(
                    instance ->
                            instance.group(
                                            Codec.INT
                                                    .fieldOf("slot")
                                                    .forGetter(
                                                            SuppressionAllocation::slotIndex
                                                    ),

                                            Codec.DOUBLE
                                                    .fieldOf("x")
                                                    .forGetter(
                                                            SuppressionAllocation::x
                                                    ),

                                            Codec.DOUBLE
                                                    .fieldOf("y")
                                                    .forGetter(
                                                            SuppressionAllocation::y
                                                    )
                                    )
                                    .apply(
                                            instance,
                                            SuppressionAllocation::new
                                    )
            );

}
