package com.qidate.qisplan2.item;

import com.qidate.qisplan2.ghost.module.GhostModuleRuntime;
import com.qidate.qisplan2.ghost.module.event.GhostUseEvent;
import com.qidate.qisplan2.ghost.module.host.item.*;
import net.minecraft.network.chat.Component;
import net.minecraft.world.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.neoforged.neoforge.common.ItemAbilities;
import net.neoforged.neoforge.common.ItemAbility;
import java.util.List;
import static com.qidate.qisplan2.item.GhostPreset.of;

/** 只处理原版物品生命周期。外壳提供物理交互，能力由实际模块订阅。 */
public final class ModularGhostItem extends BlockItem implements GhostModuleItemSupport {
    public ModularGhostItem(Block block, Properties properties) { super(block, properties.stacksTo(1)); }

    @Override public Component getName(ItemStack stack) { return of(stack).item().getName(stack); }
    @Override public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        of(stack).item().appendHoverText(stack, context, lines, flag);
    }
    @Override public InteractionResult useOn(UseOnContext context) {
        var preset = of(context.getItemInHand());
        return preset.placeable() ? super.useOn(context) : preset.item().useOn(context);
    }
    @Override public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        var result = of(player.getItemInHand(hand)).item().use(level, player, hand);
        return result.getResult() == InteractionResult.PASS ? useModules(level, player, hand) : result;
    }
    @Override public InteractionResult interactLivingEntity(ItemStack stack, Player player, LivingEntity target, InteractionHand hand) {
        if (!of(stack).item().targeted()) return InteractionResult.PASS;
        if (!player.level().isClientSide)
            GhostModuleRuntime.dispatch(new GhostItemModuleHost(stack, player), new GhostUseEvent(player, target));
        return InteractionResult.sidedSuccess(player.level().isClientSide);
    }
    @Override public EquipmentSlot getEquipmentSlot(ItemStack stack) { return of(stack).item().slot(); }
    @Override public boolean isFoil(ItemStack stack) { return of(stack).item().foil() && super.isFoil(stack); }
    @Override public boolean canPerformAction(ItemStack stack, ItemAbility action) {
        return of(stack).item().sword() && ItemAbilities.DEFAULT_SWORD_ACTIONS.contains(action);
    }
    @Override public boolean hurtEnemy(ItemStack stack, LivingEntity target, LivingEntity attacker) {
        return of(stack).item().sword();
    }
    @Override public void postHurtEnemy(ItemStack stack, LivingEntity target, LivingEntity attacker) {
        if (of(stack).item().sword()) stack.hurtAndBreak(1, attacker, EquipmentSlot.MAINHAND);
    }
    @Override public void inventoryTick(ItemStack stack, Level level, Entity entity, int slot, boolean selected) {
        super.inventoryTick(stack, level, entity, slot, selected);
        if (level.isClientSide || !(entity instanceof LivingEntity living)) return;
        of(stack).item().migrate(stack, living);
        tickModules(stack, level, entity);
    }
}
