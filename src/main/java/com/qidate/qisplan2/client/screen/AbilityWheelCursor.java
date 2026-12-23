package com.qidate.qisplan2.client.screen;

import com.qidate.qisplan2.ghost.module.ability.GhostAbilityCatalog.Entry;
import java.util.List;

/** 以选中槽中心半径为单位。物理方向每十槽重复，逻辑索引在跨过十二点时继续前进。 */
public final class AbilityWheelCursor {
    public static final double STEP = Math.PI * 2 / AbilityWheelSlots.SIZE;
    public static final double INNER = .71, EDGE = 1.28, OUTER = 1.76;
    private static final int FAN_LIMIT = 9;
    private final List<Entry> slots;
    private final List<Entry> catalog;
    private List<Entry> siblings = List.of();
    private int direction = -1, selected = -1, secondary = -1, offset;
    private boolean outside;
    private double phase;
    private long changed;

    public AbilityWheelCursor(List<Entry> slots, List<Entry> catalog) {
        this.slots = slots;
        this.catalog = catalog;
    }

    public int direction() { return direction; }
    public int selected() { return selected; }
    public int secondary() { return secondary; }
    public int offset() { return offset; }
    public double angle() { return -Math.PI / 2 + direction * STEP; }
    public int count() { return Math.min(FAN_LIMIT, siblings.size()); }
    public int total() { return siblings.size(); }
    public double pitch() { return Math.min(.35, 2.85 / Math.max(1, count())); }
    public double fanAngle(int i) { return angle() + (i - (count() - 1) * .5) * pitch(); }
    public Entry sibling(int i) { return siblings.get(offset + i); }
    public Entry target() {
        if (secondary >= 0) return sibling(secondary);
        return selected < 0 || outside ? null : slots.get(selected);
    }
    public int slot(int delta) { return Math.floorMod(selected + delta, slots.size()); }
    public double phase() { return phase; }
    public float reveal(long now) { return Math.clamp((now - changed) / 125_000_000f, 0f, 1f); }

    private void focus(int index, long now) {
        selected = index;
        offset = 0;
        changed = now;
        var entry = slots.get(index);
        siblings = entry == null ? List.of() : catalog.stream()
                .filter(e -> e.moduleId().equals(entry.moduleId()) && !e.ability().getId().equals(entry.ability().getId()))
                .toList();
    }

    public void move(double x, double y, long now) {
        double r = Math.hypot(x, y);
        secondary = -1;
        if (r < INNER || r > OUTER || slots.isEmpty()) {
            direction = selected = -1;
            siblings = List.of();
            outside = false;
            phase = 0;
            return;
        }
        // 外圈保持父槽，即使横向移动跨过多个内圈扇区也不会切换模块。
        outside = r > (outside ? EDGE - .035 : EDGE);
        if (outside) {
            if (count() > 0) {
                double delta = Math.IEEEremainder(Math.atan2(y, x) - angle(), Math.PI * 2);
                int i = (int)Math.floor(delta / pitch() + count() * .5);
                if (i >= 0 && i < count()) secondary = i;
            }
            return;
        }
        int next = AbilityWheelLayout.index(x, y, INNER, EDGE, AbilityWheelSlots.SIZE);
        if (direction == -1) focus(next, now);
        else if (direction != next) {
            int size = AbilityWheelSlots.SIZE;
            int steps = Math.floorMod(next - direction + size / 2, size) - size / 2;
            focus(slot(steps), now);
        }
        direction = next;
        phase = Math.IEEEremainder(Math.atan2(y, x) - angle(), Math.PI * 2) / STEP;
    }

    public void scroll(int steps, long now) {
        if (selected < 0 || steps == 0) return;
        if (outside) {
            if (total() > count()) offset = Math.clamp(offset + steps, 0, total() - count());
        } else if (slots.size() > AbilityWheelSlots.SIZE) focus(slot(steps), now);
    }
}
