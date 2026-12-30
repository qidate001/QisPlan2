package com.qidate.qisplan2.client.renderer;

import com.qidate.qisplan2.client.GhostShapeItems;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.player.AbstractClientPlayer;

public final class GhostShapeArmPose {

    private GhostShapeArmPose() {
    }

    public static void afterSetupAnim(
            AbstractClientPlayer player,
            HumanoidModel<?> model
    ) {
        // 握持姿态跟随惯用手，副手也能独立撑伞。
        for (var arm : net.minecraft.world.entity.HumanoidArm.values()) {
            var stack = arm==player.getMainArm() ? player.getMainHandItem() : player.getOffhandItem();
            if (!GhostShapeItems.hasGrip(stack.getItem())) continue;
            boolean right = arm==net.minecraft.world.entity.HumanoidArm.RIGHT;
            var limb = right ? model.rightArm : model.leftArm;
            limb.xRot = (float)Math.toRadians(-65);
            limb.yRot = limb.zRot = (float)Math.toRadians(right ? -8 : 8);
        }
    }
}
