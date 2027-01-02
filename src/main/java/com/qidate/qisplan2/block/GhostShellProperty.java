package com.qidate.qisplan2.block;

import com.qidate.qisplan2.item.GhostPreset;
import net.minecraft.world.level.block.state.properties.Property;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

/** 仅收录可放置的形态。字符串和存档保持一致，状态值复用目录中的唯一对象。 */
final class GhostShellProperty extends Property<GhostPreset> {
    private final List<GhostPreset> values = GhostPreset.values().stream().filter(GhostPreset::placeable).toList();
    private final Map<String,GhostPreset> names = values.stream()
            .collect(Collectors.toUnmodifiableMap(GhostPreset::getSerializedName,p -> p));

    GhostShellProperty() { super("shell",GhostPreset.class); }

    @Override public List<GhostPreset> getPossibleValues() { return values; }
    @Override public String getName(GhostPreset value) { return value.getSerializedName(); }
    @Override public Optional<GhostPreset> getValue(String value) { return Optional.ofNullable(names.get(value)); }
}
