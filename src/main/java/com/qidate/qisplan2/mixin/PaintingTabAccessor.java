package com.qidate.qisplan2.mixin;

import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.CreativeModeTabs;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** 让下一次创造栏刷新同时重建展示内容与搜索索引。 */
@Mixin(CreativeModeTabs.class)
public interface PaintingTabAccessor {
    @Accessor("CACHED_PARAMETERS")
    static void qisplan2$invalidate(CreativeModeTab.ItemDisplayParameters value){throw new AssertionError();}
}
