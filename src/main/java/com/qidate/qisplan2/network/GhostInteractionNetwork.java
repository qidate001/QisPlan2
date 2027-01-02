package com.qidate.qisplan2.network;

import com.qidate.qisplan2.client.screen.GhostInteractionScreen;
import com.qidate.qisplan2.ghost.module.host.GhostFormInteractions;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import java.util.List;
import java.util.UUID;

/** 客户端只能回传一次性会话号和序号，不能指定模块、能力或替换目标。 */
public final class GhostInteractionNetwork {
    private GhostInteractionNetwork() {}
    public record Open(UUID token,List<String> actions) implements CustomPacketPayload {
        static final Type<Open> TYPE=new Type<>(ResourceLocation.parse("qisplan2:form_actions"));
        static final StreamCodec<RegistryFriendlyByteBuf,Open> CODEC=StreamCodec.of(
                (buf,p)->{buf.writeUUID(p.token);buf.writeCollection(p.actions,(b,s)->b.writeUtf(s));},
                buf->new Open(buf.readUUID(),buf.readList(b->b.readUtf())));
        public Type<Open> type(){return TYPE;}
    }
    public record Select(UUID token,int index) implements CustomPacketPayload {
        static final Type<Select> TYPE=new Type<>(ResourceLocation.parse("qisplan2:select_form_action"));
        static final StreamCodec<RegistryFriendlyByteBuf,Select> CODEC=StreamCodec.of(
                (buf,p)->{buf.writeUUID(p.token);buf.writeVarInt(p.index);},
                buf->new Select(buf.readUUID(),buf.readVarInt()));
        public Type<Select> type(){return TYPE;}
    }
    public static void open(ServerPlayer player,Open menu) {
        PacketDistributor.sendToPlayer(player,menu);
    }
    public static void register(RegisterPayloadHandlersEvent event) {
        var channel=event.registrar("1");
        channel.playToClient(Open.TYPE,Open.CODEC,(p,c)->c.enqueueWork(()->GhostInteractionScreen.open(p)));
        channel.playToServer(Select.TYPE,Select.CODEC,(p,c)->c.enqueueWork(()->{
            if(c.player() instanceof ServerPlayer player) GhostFormInteractions.select(player,p.token,p.index);
        }));
    }
}
