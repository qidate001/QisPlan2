package com.qidate.qisplan2.ghost.module.host;

import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.component.CustomData;
import com.qidate.qisplan2.core.ModDataComponents;
import com.qidate.qisplan2.entity.ModularGhostEntity;
import com.qidate.qisplan2.entity.painting.GhostPaintingVariants;
import com.qidate.qisplan2.ghost.module.host.item.GhostItemData;
import com.qidate.qisplan2.ghost.module.host.attachment.GhostAttachedItemSnapshot;
import com.qidate.qisplan2.ghost.module.implementation.painting.GhostPaintingModule;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.core.Direction;
import java.util.List;
import com.qidate.qisplan2.item.GhostPreset;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;

/** 在原版解析注册名之前还原旧外壳。注册别名只负责兜底，不能区分原来的不同外形。 */
public final class LegacyGhostHosts {
    private LegacyGhostHosts() {}

    /** 旧版布尔标记只有一种附着物，在迁移边界恢复为完整物品。 */
    public static ItemStack takeAttachment(CompoundTag data) {
        if (!data.getBoolean("QisPlan2CoffinNailed")) return ItemStack.EMPTY;
        data.remove("QisPlan2CoffinNailed");
        return GhostPreset.require(com.qidate.qisplan2.ghost.module.implementation.CoffinNailModule.ID).stack();
    }

    /** 旧挂画实体通过注册别名加载后，就地转为通用身体的挂墙姿态。 */
    public static void readMount(ModularGhostEntity entity, CompoundTag tag) {
        if (!tag.contains("Painting") && !tag.contains("PaintingStack")) return;
        var previous = ResourceLocation.tryParse(tag.getString("Painting"));
        if (previous == null) previous = GhostPaintingVariants.LANDSCAPE;
        var stack = tag.contains("PaintingStack") ? GhostAttachedItemSnapshot.restore(tag.getCompound("PaintingStack"), entity.registryAccess()) : ItemStack.EMPTY;
        var entries = entity.getModules();
        if (!tag.contains("QisPlan2GhostModules", Tag.TAG_LIST)) {
            // 旧 HangingEntity 的模块随物品快照保存。更早的无快照画框按原画面恢复为衍生画。
            if (!stack.isEmpty()) entries = GhostItemData.getModules(stack);
            else {
                String key = previous.getPath().matches("(core|city|w_[0-9]+)_(horizontal|vertical)")
                        ? GhostPaintingVariants.world(previous) : "city";
                entries = List.of(GhostPaintingModule.ticket(key));
            }
        }
        if (stack.isEmpty()) stack = GhostPreset.require(GhostPaintingModule.ID).stack(entries);
        stack.set(ModDataComponents.GHOST_MODULES.get(),entries);
        var id = GhostPaintingVariants.of(entries,previous);
        CustomData.update(DataComponents.CUSTOM_DATA,
                stack, data -> data.putString(GhostPaintingVariants.TAG,id.toString()));
        var facing = Direction.byName(tag.getString("Facing"));
        entity.installWall(stack, facing != null && facing.getAxis().isHorizontal() ? facing : Direction.NORTH);
        if (tag.contains("TileX") && tag.contains("TileY") && tag.contains("TileZ")) {
            var anchor = new BlockPos(tag.getInt("TileX"), tag.getInt("TileY"), tag.getInt("TileZ"));
            if (anchor.closerThan(entity.blockPosition(), 16)) entity.setPos(entity.wall().center(anchor));
        }
    }

    public static CompoundTag item(CompoundTag tag, HolderLookup.Provider registries) {
        String id = tag.getString("id");
        if (!id.startsWith("qisplan2:")) return tag;
        // 中间版本把白板剑编码成了通用身体。保留全部组件差量，只移除旧外壳选择符。
        if (id.equals("qisplan2:modular_ghost_item") && tag.getCompound("components")
                .getString("qisplan2:ghost_shell").equals("ghost_blank_sword")) {
            var out = tag.copy();
            out.putString("id","qisplan2:ghost_blank_sword");
            out.getCompound("components").remove("qisplan2:ghost_shell");
            return out;
        }
        var preset = GhostPreset.legacy(id);
        if (preset == null) return tag;
        var out = tag.copy();
        var defaults = (CompoundTag) preset.stack().save(registries);
        var components = defaults.getCompound("components");
        var patch = tag.getCompound("components");
        // 旧存档的显式删除也要优先，防止取走过的模块重新出现。
        for (var key : patch.getAllKeys()) {
            if (key.startsWith("!")) components.remove(key.substring(1));
            components.put(key, patch.get(key).copy());
        }
        out.put("components", components);
        out.putString("id", defaults.getString("id"));
        return out;
    }

    /** 结构模板与区块共用转换，未匹配的调色板条目不复制。 */
    public static CompoundTag state(CompoundTag tag) {
        String id = tag.getString("Name");
        if (!id.startsWith("qisplan2:")) return tag;
        var preset = GhostPreset.legacy(id);
        if (preset == null || !preset.placeable()) return tag;
        var out = tag.copy();
        out.putString("Name", "qisplan2:modular_ghost_block");
        var props = out.getCompound("Properties");
        props.putString("shell", preset.getSerializedName());
        if (props.contains("part")) {
            String part = props.getString("part");
            props.putString("half", part.equals("right") || part.equals("upper") ? "upper" : "lower");
            props.remove("part");
        }
        out.put("Properties", props);
        return out;
    }

    /** 只替换原索引处的条目，不重排调色板或触碰压缩后的方块索引。 */
    public static CompoundTag chunk(CompoundTag tag) {
        var sections = tag.getList("sections", Tag.TAG_COMPOUND);
        for (int i = 0; i < sections.size(); i++) {
            var section = sections.getCompound(i);
            if (!section.contains("block_states")) continue;
            var palette = section.getCompound("block_states").getList("palette", Tag.TAG_COMPOUND);
            for (int j = 0; j < palette.size(); j++) {
                var old = palette.getCompound(j);
                var next = state(old);
                if (next != old) palette.set(j, next);
            }
        }
        var entities = tag.getList("block_entities", Tag.TAG_COMPOUND);
        for (int i = 0; i < entities.size(); i++) {
            var entity = entities.getCompound(i);
            var preset = GhostPreset.legacy(entity.getString("id"));
            if (preset != null && preset.placeable()) entity.putString("id", "qisplan2:modular_ghost_block");
        }
        return tag;
    }
}
