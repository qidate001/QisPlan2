package com.qidate.qisplan2.network.payload;

import com.qidate.qisplan2.ghost.module.domain.GhostDirectory.Row;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import java.util.List;
import java.util.UUID;

/** 客户端只上传固定尺寸的 RGB 分片。画名、文件路径与接收者由服务端决定。 */
public final class PaintingPhotos {
    private PaintingPhotos() {}
    public static final int CHUNK = 24000;
    public static int width(boolean vertical) { return vertical ? 288 : 512; }
    public static int height(boolean vertical) { return vertical ? 384 : 288; }
    public static int size(boolean vertical) { return width(vertical)*height(vertical)*3; }
    public static final int TOTAL = size(false)+size(true);
    private static <P extends CustomPacketPayload> CustomPacketPayload.Type<P> id(String name) {
        return new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath("qisplan2",name));
    }
    public record Shoot(UUID token, double radius) implements CustomPacketPayload {
        public static final Type<Shoot> TYPE=id("painting_shoot");
        public static final StreamCodec<RegistryFriendlyByteBuf,Shoot> CODEC=StreamCodec.of(
                (b,p)->{b.writeUUID(p.token);b.writeDouble(p.radius);},b->new Shoot(b.readUUID(),b.readDouble()));
        public Type<Shoot> type(){return TYPE;}
    }
    public record Pixels(UUID token,int offset,byte[] rgb) implements CustomPacketPayload {
        public static final Type<Pixels> TYPE=id("painting_pixels");
        public static final StreamCodec<RegistryFriendlyByteBuf,Pixels> CODEC=StreamCodec.of(
                (b,p)->{b.writeUUID(p.token);b.writeVarInt(p.offset);b.writeByteArray(p.rgb);},
                b->new Pixels(b.readUUID(),b.readVarInt(),b.readByteArray(CHUNK)));
        public Type<Pixels> type(){return TYPE;}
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
