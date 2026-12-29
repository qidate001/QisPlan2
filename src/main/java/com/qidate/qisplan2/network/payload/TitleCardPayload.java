package com.qidate.qisplan2.network.payload;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** 只向目标玩家发送题名文本，不触发传送、加载画面或鬼画逻辑。 */
public record TitleCardPayload(String label, String name) implements CustomPacketPayload {
    public static final int LABEL_LIMIT = 32, NAME_LIMIT = 64;
    public static final TitleCardPayload CLEAR = new TitleCardPayload("", "");
    public static final Type<TitleCardPayload> TYPE = new Type<>(ResourceLocation.parse("qisplan2:title_card"));
    public static final StreamCodec<RegistryFriendlyByteBuf, TitleCardPayload> CODEC = StreamCodec.of(
            (buf, value) -> {
                buf.writeUtf(value.label, LABEL_LIMIT);
                buf.writeUtf(value.name, NAME_LIMIT);
            },
            buf -> new TitleCardPayload(buf.readUtf(LABEL_LIMIT), buf.readUtf(NAME_LIMIT)));

    @Override public Type<TitleCardPayload> type() { return TYPE; }
}
