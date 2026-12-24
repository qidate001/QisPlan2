package com.qidate.qisplan2.client.screen;

import com.qidate.qisplan2.ghost.module.ability.GhostAbilityCatalog;
import net.minecraft.resources.ResourceLocation;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Set;

/** 每圈十槽的可变长布局，空槽与缺失技能不会导致后续槽位移动。 */
public final class AbilityWheelSlots {
    public static final int SIZE = 10;
    /** 两个 ID 共同确定技能，不依赖译名或当前列表下标。 */
    public record Key(ResourceLocation module, ResourceLocation ability) {
        /** 仅在读取旧布局时转换末段，保留融合技能的完整来源路径。 */
        public static Key restore(ResourceLocation module, ResourceLocation ability) {
            String path = ability.getPath();
            int start = path.lastIndexOf('/') + 1;
            if (start == 0 || !ability.getNamespace().equals("qisplan2")) return new Key(module, ability);
            String prefix = path.substring(0, start);
            if (prefix.equals("ghost_painting/") || prefix.endsWith("/ghost_painting/")) {
                return switch (path.substring(start)) {
                    case "enter", "leave" -> new Key(module, ability.withPath(prefix + "travel"));
                    case "entrance", "exit" -> new Key(module, ability.withPath(prefix + "produce"));
                    default -> new Key(module, ability);
                };
            }
            return switch (path.substring(start)) {
                case "domain_up" -> new Key(module, ability.withPath(path.substring(0, start) + "stack"));
                case "domain_down" -> new Key(module, ability.withPath(path.substring(0, start) + "unstack"));
                default -> new Key(module, ability);
            };
        }

        /** 从实时目录取得稳定标识。 */
        public static Key of(GhostAbilityCatalog.Entry entry) { return new Key(entry.moduleId(), entry.ability().getId()); }
    }
    private final List<Key> slots = new ArrayList<>();
    private final Set<Key> hidden = new LinkedHashSet<>();

    public AbilityWheelSlots(List<Key> saved) { this(saved, List.of()); }

    AbilityWheelSlots(List<Key> saved, List<Key> removed) {
        var seen = new HashSet<Key>();
        for (var key : saved) slots.add(key != null && seen.add(key) ? key : null);
        for (var key : removed) if (key != null && !seen.contains(key)) hidden.add(key);
    }

    /** 只追加新解锁的能力，不填补用户清空的槽，也不挪动暂时不可用的能力。 */
    public void include(List<GhostAbilityCatalog.Entry> available) {
        var known = new HashSet<>(slots);
        for (var entry : available) {
            var key = Key.of(entry);
            if (!hidden.contains(key) && known.add(key)) slots.add(key);
        }
    }

    public int pages() { return Math.max(1, Math.ceilDiv(slots.size(), SIZE)); }
    public Key get(int slot) { return slot >= 0 && slot < slots.size() ? slots.get(slot) : null; }
    public List<Key> snapshot() { return Collections.unmodifiableList(new ArrayList<>(slots)); }
    List<Key> hidden() { return List.copyOf(hidden); }

    /** 末圈空位也接受拖入，只保存到实际用到的槽。 */
    public void assign(int slot, Key key) {
        if (slot < 0 || slot >= pages() * SIZE || key == null) return;
        int previous = slots.indexOf(key);
        if (previous == slot) return;
        while (slots.size() <= slot) slots.add(null);
        Key displaced = slots.set(slot, key);
        if (previous >= 0) slots.set(previous, displaced);
        else if (displaced != null) hidden.add(displaced);
        hidden.remove(key);
    }

    public void clear(int slot) {
        if (get(slot) != null) hidden.add(slots.set(slot, null));
    }

    /** 实战保留前十个快捷键位置，后续圈只让能选中的技能参与绘制和转动。 */
    public List<GhostAbilityCatalog.Entry> resolveForWheel(List<GhostAbilityCatalog.Entry> available) {
        var resolved = resolve(available);
        if (resolved.size() <= SIZE) return resolved;
        var wheel = new ArrayList<>(resolved);
        wheel.subList(SIZE, wheel.size()).removeIf(java.util.Objects::isNull);
        return Collections.unmodifiableList(wheel);
    }

    /** 配置页和小键盘使用原始位置，至少提供十个快捷槽。 */
    public List<GhostAbilityCatalog.Entry> resolve(List<GhostAbilityCatalog.Entry> available) {
        var byKey = new HashMap<Key,GhostAbilityCatalog.Entry>();
        for (var entry : available) byKey.put(Key.of(entry), entry);
        var result = new ArrayList<GhostAbilityCatalog.Entry>();
        for (var key : slots) result.add(byKey.get(key));
        while (result.size() < SIZE) result.add(null);
        return Collections.unmodifiableList(result);
    }
}
