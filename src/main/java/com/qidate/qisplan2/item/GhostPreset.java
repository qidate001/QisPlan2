package com.qidate.qisplan2.item;

import com.qidate.qisplan2.core.ModDataComponents;
import com.qidate.qisplan2.core.ModItems;
import com.qidate.qisplan2.ghost.module.GhostModuleRegistry;
import com.qidate.qisplan2.ghost.module.form.GhostPhysicalForm;
import com.qidate.qisplan2.ghost.module.data.GhostModuleData;
import com.qidate.qisplan2.block.shell.BlockShell;
import com.qidate.qisplan2.block.shell.BlockShells;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.item.ItemStack;

import java.util.*;

/** 从形态声明构建的不可变外壳。只保留两个没有模块的通用空壳。 */
public final class GhostPreset implements StringRepresentable, Comparable<GhostPreset> {
    public static final GhostPreset EMPTY = new GhostPreset(ResourceLocation.parse("qisplan2:empty"),GhostPhysicalForm.PLAIN);
    public static final GhostPreset EMPTY_BLOCK = new GhostPreset(ResourceLocation.parse("qisplan2:empty_block"),
            GhostPhysicalForm.structure(GhostPhysicalForm.Structure.CUBE));

    private final ResourceLocation id;
    private final String key;
    private final BlockShell block;
    private final ItemShell item;
    private final GhostPhysicalForm.Listing listing;

    /** 延迟到所有模块注册完毕后再装配，构建模型、注册别名和构建方块属性时使用相同实例。 */
    private static final class Catalog {
        static final Map<ResourceLocation,GhostPreset> BY_ID;
        static final Map<String,GhostPreset> BY_KEY;
        static final List<GhostPreset> ALL;
        static final List<GhostPreset> CREATIVE;
        static {
            var entries = new LinkedHashMap<ResourceLocation,GhostPreset>();
            entries.put(EMPTY.id, EMPTY);
            entries.put(EMPTY_BLOCK.id, EMPTY_BLOCK);
            GhostModuleRegistry.freezePhysicalForms().forEach((id,form) -> {
                if (entries.putIfAbsent(id,new GhostPreset(id,form)) != null)
                    throw new IllegalArgumentException("Reserved ghost shell ID: " + id);
            });
            BY_ID = Map.copyOf(entries);
            ALL = List.copyOf(entries.values());
            BY_KEY = ALL.stream().collect(java.util.stream.Collectors.toUnmodifiableMap(GhostPreset::getSerializedName,p -> p));
            CREATIVE = ALL.stream().filter(p -> p != EMPTY && p != EMPTY_BLOCK
                    && p.listing == GhostPhysicalForm.Listing.STANDARD).toList();
        }
    }

    public static List<GhostPreset> values() { return Catalog.ALL; }
    public static List<GhostPreset> creative() { return Catalog.CREATIVE; }

    private GhostPreset(ResourceLocation id, GhostPhysicalForm form) {
        this.id = id;
        this.listing = form.listing();
        // 保留旧存档的短名称。命名空间和路径特殊字符编码为合法的方块属性值。
        String path = id.getPath();
        key = id.getNamespace().equals("qisplan2") && path.matches("[a-z0-9_]+") && !path.startsWith("encoded__")
                ? path : "encoded__" + HexFormat.of().formatHex(id.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
        block = switch (form.structure()) {
            case NONE -> null;
            case CUBE -> BlockShell.CUBE;
            case HINGED -> BlockShells.DOOR;
            case PLAQUE -> BlockShells.PLATE;
            case KEYBOARD -> BlockShells.PIANO;
            case STATUE -> BlockShells.PORCELAIN;
            case TABLET -> BlockShells.TOMBSTONE;
        };
        item = switch (form.handling()) {
            case PLAIN -> ItemShell.PLAIN;
            case BLADE -> ItemShell.blade(form.durability());
            case GARMENT -> ItemShell.chest(form.garment());
            case FOLDING -> ItemShell.FOLDING;
            case STYLUS -> ItemShell.STYLUS;
            case CANVAS -> new PaintingItemActions();
            case WICK -> ItemShell.wick(form.durability());
        };
    }

    @Override public String getSerializedName() { return key; }
    public boolean placeable() { return block != null; }
    public BlockShell block() { return Objects.requireNonNull(block, key); }
    public ItemShell item() { return item; }
    public boolean paired() { return placeable() && block.paired(); }
    public ResourceLocation id() { return id; }
    @Override public int compareTo(GhostPreset other) { return id.compareTo(other.id); }
    @Override public String toString() { return key; }
    public String translation() { return id.toLanguageKey(placeable() ? "block" : "item"); }

    public static GhostPreset of(ItemStack stack) {
        if (!(stack.getItem() instanceof ModularGhostItem)) return EMPTY;
        String value = stack.get(ModDataComponents.GHOST_SHELL.get());
        return value == null ? EMPTY : Catalog.BY_KEY.getOrDefault(value, EMPTY);
    }

    /** 无物理声明的实体换成物品时，继续使用通用媒介。 */
    public static GhostPreset forBody(ResourceLocation module) {
        return module == null ? EMPTY : Catalog.BY_ID.getOrDefault(module, EMPTY);
    }

    /** 指定工厂要求外壳存在，避免把漏掉的声明静默变成空物品。 */
    public static GhostPreset require(ResourceLocation id) {
        return Objects.requireNonNull(Catalog.BY_ID.get(id), () -> "No physical form for " + id);
    }

    public static GhostPreset legacy(String id) {
        if (!id.startsWith("qisplan2:")) return null;
        var preset = forBody(ResourceLocation.tryParse(id));
        return preset == EMPTY || preset == EMPTY_BLOCK ? null : preset;
    }

    /** 只切换外壳组件。不要调用 initial()，否则会把外形来源的能力一起装进去。 */
    public void applyShell(ItemStack stack) {
        var previous = of(stack);
        if (previous == this) return;
        var defaults = previous.stack(List.of());
        for (var field : defaults.getComponentsPatch().entrySet()) {
            var type = field.getKey();
            if (type != ModDataComponents.GHOST_MODULES.get() && type != ModDataComponents.GHOST_SHELL.get())
                restoreDefault(stack, type);
        }
        if (this == EMPTY) stack.remove(ModDataComponents.GHOST_SHELL.get());
        else stack.set(ModDataComponents.GHOST_SHELL.get(), key);
        item.configure(stack);
    }

    private static <T> void restoreDefault(ItemStack stack, DataComponentType<T> type) {
        stack.set(type, stack.getItem().components().get(type));
    }

    public List<GhostModuleData.Entry> initial() {
        if (this == EMPTY || this == EMPTY_BLOCK) return List.of();
        return List.of(Objects.requireNonNull(GhostModuleRegistry.get(id()),key).defaultBodyEntry());
    }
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
