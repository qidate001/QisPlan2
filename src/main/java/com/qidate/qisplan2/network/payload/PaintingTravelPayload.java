package com.qidate.qisplan2.network.payload;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** 仅随玩家本人的入画操作下发，与普通重生、传送门和分区空间传送区分。 */
public enum PaintingTravelPayload implements CustomPacketPayload {
    START, ARRIVED, CANCEL;

    public static final Type<PaintingTravelPayload> TYPE=new Type<>(ResourceLocation.parse("qisplan2:painting_travel"));
    public static final StreamCodec<RegistryFriendlyByteBuf,PaintingTravelPayload> CODEC=StreamCodec.of(
            (buf,value)->buf.writeEnum(value),buf->buf.readEnum(PaintingTravelPayload.class));

    @Override public Type<PaintingTravelPayload> type(){return TYPE;}
}
