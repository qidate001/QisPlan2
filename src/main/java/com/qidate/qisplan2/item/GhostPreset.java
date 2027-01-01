package com.qidate.qisplan2.item;

import com.qidate.qisplan2.core.ModDataComponents;
import com.qidate.qisplan2.core.ModItems;
import com.qidate.qisplan2.ghost.module.GhostModuleRegistry;
import com.qidate.qisplan2.ghost.module.data.GhostModuleData;
import com.qidate.qisplan2.ghost.module.implementation.painting.GhostPaintingModule;
import com.qidate.qisplan2.block.shell.BlockShell;
import com.qidate.qisplan2.block.shell.BlockShells;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.item.ItemStack;

import java.util.*;
import java.util.function.Supplier;

/** 创造栏的装配清单。外壳与初始模块分别指定，取走模块不会改变物理结构。 */
public enum GhostPreset implements StringRepresentable {
    EMPTY(ItemShell.PLAIN, List::of),
    EMPTY_BLOCK(BlockShell.CUBE, ItemShell.PLAIN, List::of),
    GHOST_STOVE(BlockShell.CUBE),
    GHOST_DOOR(BlockShells.DOOR),
    GHOST_DOOR_PLATE(BlockShells.PLATE),
    GHOST_PIANO(BlockShells.PIANO),
    GHOST_PORCELAIN(BlockShells.PORCELAIN, ItemShell.TARGETED, null),
    GHOST_TOMBSTONE(BlockShells.TOMBSTONE),
    DEATH_CURSE_SWORD(ItemShell.BLADE),
    GHOST_SHROUD(ItemShell.chest(ResourceLocation.parse("qisplan2:textures/modules/ghost_shroud/worn.png"))),
    GHOST_BOOK(ItemShell.PLAIN),
    GHOST_UMBRELLA(ItemShell.FOLDING),
    COFFIN_NAIL(ItemShell.STYLUS),
    GHOST_PAINTING(new PaintingItemActions(), () -> List.of(GhostPaintingModule.ticket("city"))),
    GHOST_DIVINATION_SLIP(ItemShell.PLAIN),
    WHITE_GHOST_CANDLE(ItemShell.WICK),
    RED_GHOST_CANDLE(ItemShell.WICK);

    private final BlockShell block;
    private final ItemShell item;
    private final Supplier<List<GhostModuleData.Entry>> contents;
    private final String key = name().toLowerCase(Locale.ROOT);
    private static final Map<String, GhostPreset> LOOKUP = new HashMap<>();
    static {
        for (var preset : values()) LOOKUP.put(preset.key, preset);
    }

    GhostPreset(BlockShell block) { this(block, ItemShell.PLAIN, null); }
    GhostPreset(ItemShell item) { this(null, item, null); }
    GhostPreset(ItemShell item, Supplier<List<GhostModuleData.Entry>> contents) { this(null, item, contents); }
    GhostPreset(BlockShell block, ItemShell item, Supplier<List<GhostModuleData.Entry>> contents) {
        this.block = block;
        this.item = item;
        this.contents = contents == null ? this::defaultContents : contents;
    }

    @Override public String getSerializedName() { return key; }
    public boolean placeable() { return block != null; }
    public BlockShell block() { return Objects.requireNonNull(block, key); }
    public ItemShell item() { return item; }
    public boolean paired() { return placeable() && block.paired(); }
    public ResourceLocation id() { return ResourceLocation.fromNamespaceAndPath("qisplan2", key); }
    public String translation() { return (placeable() ? "block." : "item.") + "qisplan2." + key; }

    public static GhostPreset of(ItemStack stack) {
        return stack.getItem() instanceof ModularGhostItem
                ? LOOKUP.getOrDefault(stack.get(ModDataComponents.GHOST_SHELL.get()), EMPTY) : EMPTY;
    }
    /** 没有携带旧外壳时按主导实例找同名预设，未提供专用资源也允许换形。 */
    public static GhostPreset forBody(ResourceLocation module) {
        return module != null && module.getNamespace().equals("qisplan2")
                ? LOOKUP.getOrDefault(module.getPath(),EMPTY) : EMPTY;
    }

    public static GhostPreset legacy(String id) {
        if (!id.startsWith("qisplan2:")) return null;
        var preset = LOOKUP.get(id.substring("qisplan2:".length()));
        return preset == EMPTY || preset == EMPTY_BLOCK ? null : preset;
    }

    private List<GhostModuleData.Entry> defaultContents() {
        var data = Objects.requireNonNull(GhostModuleRegistry.get(id()), key).getInitialData();
        return List.of(new GhostModuleData.Entry(id(), data.intensity(), data.revival()));
    }

    public List<GhostModuleData.Entry> initial() { return contents.get(); }
    public ItemStack stack() { return stack(initial()); }

    /** 显式传入空列表表示真正的空壳，不能回填初始内容。 */
    public ItemStack stack(List<GhostModuleData.Entry> entries) {
        ItemStack stack = new ItemStack(ModItems.MODULAR_GHOST_ITEM.get());
        if (this != EMPTY) stack.set(ModDataComponents.GHOST_SHELL.get(), key);
        stack.set(ModDataComponents.GHOST_MODULES.get(), List.copyOf(entries));
        item.configure(stack);
        return stack;
    }
}
