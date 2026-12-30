package com.qidate.qisplan2.mixin;

import com.qidate.qisplan2.client.GhostHeldItemUpdate;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 在原版比较手持快照之前跟进模块同步，不干预攻击冷却、使用动作或正常换槽。 */
@Mixin(ItemInHandRenderer.class)
public abstract class ItemInHandRendererMixin {
    @Shadow @Final private Minecraft minecraft;
    @Shadow private ItemStack mainHandItem;
    @Shadow private ItemStack offHandItem;
    @Unique private int qisplan2$renderedSlot = -1;

    @Inject(method="tick",at=@At("HEAD"))
    private void qisplan2$refreshModules(CallbackInfo ci) {
        var player = minecraft.player;
        if (player == null) return;
        var main = player.getMainHandItem();
        var off = player.getOffhandItem();
        if (qisplan2$renderedSlot==player.getInventory().selected && GhostHeldItemUpdate.continuous(mainHandItem,main))
            mainHandItem = main;
        if (GhostHeldItemUpdate.continuous(offHandItem,off)) offHandItem = off;
    }

    // 换槽动画可能持续多刻，等原版真正接过新物品后才允许连续更新。
    @Inject(method="tick",at=@At("RETURN"))
    private void qisplan2$trackSlot(CallbackInfo ci) {
        var player = minecraft.player;
        if (player != null && mainHandItem == player.getMainHandItem()) qisplan2$renderedSlot = player.getInventory().selected;
    }
}
