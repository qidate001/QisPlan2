package com.qidate.qisplan2.network;

import com.qidate.qisplan2.QisPlan2;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/** 只向当事玩家同步当前一小步，目标选择和夺舍程度均由服务端决定。 */
public record GhostSteering(float grip, float yaw, float pitch, float forward, boolean jump) implements CustomPacketPayload {
    private static final Type<GhostSteering> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(QisPlan2.MODID,"ghost_steering"));
    public Type<GhostSteering> type() { return TYPE; }

    static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToClient(TYPE, StreamCodec.composite(
                ByteBufCodecs.FLOAT, GhostSteering::grip, ByteBufCodecs.FLOAT, GhostSteering::yaw,
                ByteBufCodecs.FLOAT, GhostSteering::pitch, ByteBufCodecs.FLOAT, GhostSteering::forward,
                ByteBufCodecs.BOOL, GhostSteering::jump, GhostSteering::new),
                (packet,ctx) -> ctx.enqueueWork(() ->
                        com.qidate.qisplan2.client.event.GhostSteeringInput.receive(packet)));
    }

    public static void send(ServerPlayer player,float grip,Vec3 step,Vec3 focus,float speed) {
        var direction = step != null ? step.subtract(player.position())
                : focus != null ? focus.subtract(player.getEyePosition()) : Vec3.ZERO;
        float yaw = direction.horizontalDistanceSqr() < 1e-6 ? player.getYRot()
                : (float)Math.toDegrees(Math.atan2(-direction.x,direction.z));
        float pitch = step != null ? 0 : focus == null ? player.getXRot()
                : (float)-Math.toDegrees(Math.atan2(direction.y,direction.horizontalDistance()));
        yaw = Mth.approachDegrees(player.getYRot(),yaw,35);
        var jump = step != null && player.onGround() && (direction.y > .5 || player.horizontalCollision);
        PacketDistributor.sendToPlayer(player,new GhostSteering(grip,yaw,pitch,step == null ? 0 : speed,jump));
    }
}
