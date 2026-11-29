package com.qidate.qisplan2.ghost.module.component;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import java.util.function.Supplier;
import java.util.function.Consumer;

/** 组件规则的实例状态端口，只暴露数据，不暴露鬼域来源、宿主或实体类型。 */
public final class GhostComponentState {
    private final Supplier<CompoundTag> read;
    private final Consumer<CompoundTag> write;
    /** 由实例存储适配器提供读写，并负责持久化脏标记。 */
    public GhostComponentState(Supplier<CompoundTag> read,Consumer<CompoundTag> write){this.read=read;this.write=write;}
    /** 当前规则的独立数据副本。 */
    public CompoundTag read(ResourceLocation rule){return read.get().getCompound(rule.toString()).copy();}
    /** 合并当前规则的数据，不覆盖同一组件中的其他规则。 */
    public void write(ResourceLocation rule,CompoundTag state){var data=read.get().copy();data.put(rule.toString(),state.copy());write.accept(data);}
}
