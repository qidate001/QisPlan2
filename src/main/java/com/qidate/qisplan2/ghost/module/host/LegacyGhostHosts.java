package com.qidate.qisplan2.ghost.module.host;

import com.qidate.qisplan2.item.GhostPreset;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;

/** 在原版解析注册名之前还原旧外壳。注册别名只负责兜底，不能区分原来的不同外形。 */
public final class LegacyGhostHosts {
    private LegacyGhostHosts() {}

    public static CompoundTag item(CompoundTag tag, HolderLookup.Provider registries) {
        String id = tag.getString("id");
        if (!id.startsWith("qisplan2:")) return tag;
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
