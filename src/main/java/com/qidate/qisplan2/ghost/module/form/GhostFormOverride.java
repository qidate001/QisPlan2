package com.qidate.qisplan2.ghost.module.form;

import com.qidate.qisplan2.ghost.module.GhostModuleRegistry;
import com.qidate.qisplan2.ghost.module.data.GhostModuleData;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;

/** 实例的离散表现参数。只借用形态声明，不创建目标模块，也不改变强度、存在方式或解锁条件。 */
public final class GhostFormOverride {
    private GhostFormOverride() {}
    public static final String KEY = "qisplan2:form";

    public static CompoundTag read(GhostModuleData.Entry entry) {
        return entry.customDataPath(new String[]{KEY});
    }

    public static ResourceLocation model(GhostModuleData.Entry entry) {
        return entry.hasCustomKey(KEY) ? model(entry.id(),read(entry)) : entry.id();
    }

    /** 旧存档引用已移除的模型时退回自身形态。 */
    public static ResourceLocation model(ResourceLocation original, CompoundTag options) {
        if (!options.contains("model")) return original;
        var id = ResourceLocation.tryParse(options.getString("model"));
        return id != null && GhostModuleRegistry.get(id) != null ? id : original;
    }
}
