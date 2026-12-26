package com.qidate.qisplan2.network.payload;

import com.qidate.qisplan2.QisPlan2;
import net.minecraft.network.RegistryFriendlyByteBuf;
import com.qidate.qisplan2.ghost.possession.manager.BalancePlan;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record GhostSuppressionAllocationPayload(BalancePlan plan) implements CustomPacketPayload {
    public static final Type<GhostSuppressionAllocationPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(QisPlan2.MODID, "balance_plan"));
    public static final StreamCodec<RegistryFriendlyByteBuf, GhostSuppressionAllocationPayload> STREAM_CODEC =
            BalancePlan.STREAM_CODEC.map(GhostSuppressionAllocationPayload::new, GhostSuppressionAllocationPayload::plan);

    @Override public Type<GhostSuppressionAllocationPayload> type() { return TYPE; }
}
