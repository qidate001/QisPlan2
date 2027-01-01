package com.qidate.qisplan2.item;

import com.qidate.qisplan2.ghost.module.host.item.GhostModuleItemSupport;
import net.minecraft.world.*;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;

/** 人造容器保留铁剑的属性和耐久。只复用模块交互与时钟，不能占用持剑者的身体。 */
public final class GhostBlankSword extends SwordItem implements GhostModuleItemSupport {
    public GhostBlankSword() {
        super(Tiers.IRON,new Properties().attributes(SwordItem.createAttributes(Tiers.IRON,3,-2.4f)));
    }

    @Override public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        return useModules(level,player,hand);
    }

    @Override public void inventoryTick(ItemStack stack, Level level, Entity entity, int slot, boolean selected) {
        super.inventoryTick(stack,level,entity,slot,selected);
        tickModules(stack,level,entity);
    }
}
