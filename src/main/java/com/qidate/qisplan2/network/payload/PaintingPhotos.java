package com.qidate.qisplan2.network.payload;

import com.qidate.qisplan2.ghost.module.domain.GhostDirectory.Row;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import java.util.List;

/** 客户端只提供可见画框的实体编号，服务端决定对应世界和画幅。 */
public final class PaintingPhotos {
    private PaintingPhotos() {}
    public static int width(boolean vertical) { return vertical ? 288 : 512; }
    public static int height(boolean vertical) { return vertical ? 384 : 288; }
    private static <P extends CustomPacketPayload> CustomPacketPayload.Type<P> id(String name) {
        return new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath("qisplan2",name));
    }
    public record Request(int entity) implements CustomPacketPayload {
        public static final Type<Request> TYPE=id("painting_request");
        public static final StreamCodec<RegistryFriendlyByteBuf,Request> CODEC=StreamCodec.of(
                (b,p)->b.writeVarInt(p.entity),b->new Request(b.readVarInt()));
        public Type<Request> type(){return TYPE;}
    }
    public record Photo(ResourceLocation variant,byte[] png) implements CustomPacketPayload {
        public static final Type<Photo> TYPE=id("painting_photo");
        public static final StreamCodec<RegistryFriendlyByteBuf,Photo> CODEC=StreamCodec.of(
                (b,p)->{b.writeResourceLocation(p.variant);b.writeByteArray(p.png);},
                b->new Photo(b.readResourceLocation(),b.readByteArray(600000)));
        public Type<Photo> type(){return TYPE;}
    }
    public record Gallery(List<Row> rows) implements CustomPacketPayload {
        public static final Type<Gallery> TYPE=id("painting_gallery");
        public static final StreamCodec<RegistryFriendlyByteBuf,Gallery> CODEC=StreamCodec.of(
                (b,p)->b.writeCollection(p.rows,(buf,row)->{buf.writeUtf(row.key(),48);buf.writeUtf(row.name(),32);}),
                b->new Gallery(b.readList(buf->new Row(buf.readUtf(48),buf.readUtf(32)))));
        public Type<Gallery> type(){return TYPE;}
    }
}
