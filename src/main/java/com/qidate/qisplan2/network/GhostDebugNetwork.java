package com.qidate.qisplan2.network;

import com.qidate.qisplan2.ghost.module.host.player.GhostRuntimeMonitor;
import com.qidate.qisplan2.ghost.module.host.player.GhostRuntimeReport;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import java.util.ArrayList;
import java.util.List;

/** 只接受会话编号。服务端始终从连接取得玩家，客户端不能请求其他人的数据。 */
public final class GhostDebugNetwork {
    private GhostDebugNetwork() {}
    public static final int LIMIT = 256;
    public record Request(int session) implements CustomPacketPayload {
        public static final Type<Request> TYPE = new Type<>(ResourceLocation.parse("qisplan2:debug_request"));
        static final StreamCodec<RegistryFriendlyByteBuf,Request> CODEC = StreamCodec.of(
                (buf, request) -> buf.writeInt(request.session()), buf -> new Request(buf.readInt()));
        @Override public Type<Request> type() { return TYPE; }
    }

    public enum Tone { HEADER, VALUE, DETAIL, ALERT }
    public record Line(boolean right, Tone tone, Component text) {}
    public record Report(int session, ResourceLocation dimension, long tick, List<Line> lines) implements CustomPacketPayload {
        public static final Type<Report> TYPE = new Type<>(ResourceLocation.parse("qisplan2:debug_report"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Report> CODEC = StreamCodec.of((buf, snapshot) -> {
            buf.writeInt(snapshot.session());
            buf.writeResourceLocation(snapshot.dimension());
            buf.writeVarLong(snapshot.tick());
            buf.writeVarInt(snapshot.lines().size());
            for (var line : snapshot.lines()) {
                buf.writeBoolean(line.right());
                buf.writeEnum(line.tone());
                ComponentSerialization.TRUSTED_STREAM_CODEC.encode(buf, line.text());
            }
        }, buf -> {
            int session = buf.readInt();
            var dimension = buf.readResourceLocation();
            long tick = buf.readVarLong();
            int count = buf.readVarInt();
            if (count < 0 || count > LIMIT) throw new IllegalArgumentException("Invalid debug report");
            var lines = new ArrayList<Line>(count);
            for (int i = 0; i < count; i++) lines.add(new Line(buf.readBoolean(), buf.readEnum(Tone.class),
                    ComponentSerialization.TRUSTED_STREAM_CODEC.decode(buf)));
            return new Report(session, dimension, tick, List.copyOf(lines));
        });
        @Override public Type<Report> type() { return TYPE; }
    }

    public static void register(RegisterPayloadHandlersEvent event) {
        var registrar = event.registrar("1");
        registrar.playToServer(Request.TYPE, Request.CODEC, (request, ctx) -> ctx.enqueueWork(() -> {
            if (!(ctx.player() instanceof ServerPlayer player) || player.isRemoved()) return;
            var monitor = GhostRuntimeMonitor.request(player);
            if (monitor != null) PacketDistributor.sendToPlayer(player, GhostRuntimeReport.capture(player, monitor, request.session()));
        }));
        registrar.playToClient(Report.TYPE, Report.CODEC, (report, ctx) -> ctx.enqueueWork(() ->
                com.qidate.qisplan2.client.hud.GhostDebugHud.receive(report)));
    }
}
