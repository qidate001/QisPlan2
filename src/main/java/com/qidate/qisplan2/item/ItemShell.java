package com.qidate.qisplan2.item;

import com.qidate.qisplan2.core.ModDataComponents;
import com.qidate.qisplan2.core.ModItems;
import com.qidate.qisplan2.ghost.module.host.item.GhostItemModuleHost;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import java.util.List;

/** 可复用的物理交互。返回 PASS 时继续交给栈内模块，外壳不决定能力是否解锁。 */
public interface ItemShell {
    default void configure(ItemStack stack) {}
    default void migrate(ItemStack stack, LivingEntity carrier) {}
    default boolean sword() { return false; }
    default boolean canEngrave() { return false; }
    default boolean targeted() { return false; }
    default boolean foil() { return true; }
    /** 穿戴外观由物理外壳声明，通用附着渲染层不解析预设名称。 */
    default ResourceLocation wornTexture() { return null; }
    default EquipmentSlot slot() { return null; }
    default Component getName(ItemStack stack) { return Component.translatable(GhostPreset.of(stack).translation()); }
    default void appendHoverText(ItemStack stack, Item.TooltipContext context, List<Component> lines, TooltipFlag flag) {}
    default InteractionResult useOn(UseOnContext context) { return InteractionResult.PASS; }
    default InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        return InteractionResultHolder.pass(player.getItemInHand(hand));
    }

    private static void durability(ItemStack stack, int amount) {
        stack.set(DataComponents.MAX_DAMAGE, amount);
        stack.set(DataComponents.DAMAGE, 0);
    }

    ItemShell PLAIN = new ItemShell() {};
    ItemShell STYLUS = new ItemShell() {
        @Override public boolean canEngrave() { return true; }
    };
    ItemShell TARGETED = new ItemShell() {
        @Override public boolean targeted() { return true; }
    };
    ItemShell WICK = new ItemShell() {
        @Override public void configure(ItemStack stack) { durability(stack, 1200); }
    };
    ItemShell BLADE = new ItemShell() {
        @Override public boolean sword() { return true; }
        @Override public void configure(ItemStack stack) {
            durability(stack, 15);
            stack.set(DataComponents.TOOL, SwordItem.createToolProperties());
        }
    };

    static ItemShell chest(ResourceLocation texture) {
        return new ItemShell() {
            @Override public ResourceLocation wornTexture() { return texture; }
            @Override public EquipmentSlot slot() { return EquipmentSlot.CHEST; }
            @Override public boolean foil() { return false; }
            @Override public void configure(ItemStack stack) {
                stack.set(DataComponents.ATTRIBUTE_MODIFIERS, ItemAttributeModifiers.builder()
                        .add(Attributes.ARMOR, new AttributeModifier(ResourceLocation.withDefaultNamespace("armor.chestplate"),
                                4, AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.CHEST).build());
            }
            @Override public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
                if (player.isShiftKeyDown()) return ItemShell.super.use(level, player, hand);
                Equipable equipment = this::slot;
                return equipment.swapWithEquipmentSlot(player.getItemInHand(hand).getItem(), level, player, hand);
            }
        };
    }

    ItemShell FOLDING = new ItemShell() {
        /** 旧版开合标记只读一次，不覆盖已保存的模块状态。 */
        @Override public void migrate(ItemStack stack, LivingEntity carrier) {
            if (!stack.has(ModItems.GHOST_UMBRELLA_OPEN.get())) return;
            var host = new GhostItemModuleHost(stack, carrier);
            var id = GhostPreset.of(stack).id();
            if (host.hasModule(id)) {
                var data = host.getModuleCustomData(id);
                if (!data.contains("domainOpen")) {
                    data.putBoolean("domainOpen", stack.getOrDefault(ModItems.GHOST_UMBRELLA_OPEN.get(), false));
                    data.putLong("domainOpenedAt", stack.getOrDefault(ModDataComponents.GHOST_UMBRELLA_OPENED_AT.get(), 0L));
                    host.setModuleCustomData(id, data);
                }
            }
            stack.remove(ModItems.GHOST_UMBRELLA_OPEN.get());
        }
    };
}
