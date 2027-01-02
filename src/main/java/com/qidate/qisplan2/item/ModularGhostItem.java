package com.qidate.qisplan2.item;

import com.qidate.qisplan2.ghost.module.GhostModuleRuntime;
import com.qidate.qisplan2.ghost.module.GhostModuleRegistry;
import com.qidate.qisplan2.ghost.module.composition.GhostModuleComponents;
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

    // 普通火焰、爆炸和近战均不能损伤掉落的厉鬼身体。
    @Override public boolean canBeHurtBy(ItemStack stack, net.minecraft.world.damagesource.DamageSource source) { return false; }

    @Override public int getEntityLifespan(ItemStack stack, Level level) { return Integer.MAX_VALUE; }

    /** 掉落物没有背包时钟，使用物品实体本身作为位置和规则调度锚点。 */
    @Override public boolean onEntityItemUpdate(ItemStack stack, net.minecraft.world.entity.item.ItemEntity drop) {
        if (!drop.level().isClientSide && !GhostItemData.getModules(stack).isEmpty())
            tickModules(stack,drop.level(),drop);
        return drop.isRemoved();
    }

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
    private static boolean acceptsTarget(net.minecraft.resources.ResourceLocation id) {
        var module = GhostModuleRegistry.get(id);
        return module != null && module.form().physical().livingTarget();
    }

    @Override public InteractionResult interactLivingEntity(ItemStack stack, Player player, LivingEntity target, InteractionHand hand) {
        if (GhostItemData.getModules(stack).stream().noneMatch(entry -> acceptsTarget(entry.id())
                || GhostModuleComponents.read(entry).stream().anyMatch(ModularGhostItem::acceptsTarget)))
            return InteractionResult.PASS;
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
    @Override public void inventoryTick(ItemStack stack, Level level, Entity entity, int slot, boolean selected) {
        super.inventoryTick(stack, level, entity, slot, selected);
        if (level.isClientSide || !(entity instanceof LivingEntity living)) return;
        of(stack).item().migrate(stack, living);
        tickModules(stack, level, entity);
    }
}
