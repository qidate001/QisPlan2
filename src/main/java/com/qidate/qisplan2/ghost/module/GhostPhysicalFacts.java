package com.qidate.qisplan2.ghost.module;

import com.qidate.qisplan2.block.ModularGhostBlock;
import com.qidate.qisplan2.core.ModTags;
import com.qidate.qisplan2.item.GhostPreset;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;

/** 向规则提供环境事实。调用方无需识别物品注册名、外壳类型或其他模块。 */
public final class GhostPhysicalFacts {
    private GhostPhysicalFacts() {}
    public static boolean door(BlockState state) { return ModularGhostBlock.door(state); }
    public static boolean ghostDoor(BlockState state) { return ModularGhostBlock.ghostDoor(state); }
    public static boolean canEngrave(ItemStack stack) {
        return stack.is(ModTags.Items.GHOST_TOMBSTONE_INSCRIBABLE) || GhostPreset.of(stack).item().canEngrave();
    }
}
