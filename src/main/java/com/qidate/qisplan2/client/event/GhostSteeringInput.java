package com.qidate.qisplan2.client.event;

import com.qidate.qisplan2.QisPlan2;
import com.qidate.qisplan2.network.GhostSteering;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.CalculatePlayerTurnEvent;
import net.neoforged.neoforge.client.event.MovementInputUpdateEvent;
import net.neoforged.neoforge.client.event.InputEvent;

/** 只混合本次输入，不改键位和用户设置。换人、断线、死亡或失联数刻后自动解除。 */
@EventBusSubscriber(modid = QisPlan2.MODID, value = Dist.CLIENT)
public final class GhostSteeringInput {
    private static GhostSteering command;
    private static int owner, until;

    public static void receive(GhostSteering next) {
        var player = Minecraft.getInstance().player;
        command = null;
        if (player == null || next.grip() <= 0) return;
        owner = player.getId();
        until = player.tickCount + 4;
        command = next;
    }

    private static boolean active() {
        var player = Minecraft.getInstance().player;
        if (player == null || player.getId() != owner || !player.isAlive() || player.isSpectator()
                || player.tickCount >= until || player.tickCount < until-4) command = null;
        return command != null;
    }

    @SubscribeEvent public static void move(MovementInputUpdateEvent event) {
        if (!active() || event.getEntity() != Minecraft.getInstance().player) return;
        var player = event.getEntity();
        var input = event.getInput();
        float weight = command.grip();
        player.setYRot(Mth.rotLerp(weight,player.getYRot(),command.yaw()));
        player.setXRot(Mth.lerp(weight,player.getXRot(),command.pitch()));
        input.forwardImpulse = Mth.lerp(weight,input.forwardImpulse,command.forward());
        input.leftImpulse *= 1-weight;
        input.jumping = command.jump() || weight < 1 && input.jumping;
        if (weight >= 1) {
            input.shiftKeyDown = input.left = input.right = input.down = false;
            input.up = input.forwardImpulse > 0;
            player.setSprinting(false);
        }
    }

    @SubscribeEvent public static void turn(CalculatePlayerTurnEvent event) {
        if (!active() || command.grip() < 1) return;
        // 原版采用 (灵敏度 * 0.6 + 0.2)^3，普通的零灵敏度仍然会转头。
        event.setMouseSensitivity(-1.0/3);
        event.setCinematicCameraEnabled(false);
    }

    @SubscribeEvent public static void interact(InputEvent.InteractionKeyMappingTriggered event) {
        if (active() && command.grip() >= 1) {
            event.setCanceled(true);
            event.setSwingHand(false);
        }
    }
}
