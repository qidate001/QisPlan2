package com.qidate.qisplan2.client.screen;

import com.qidate.qisplan2.ghost.module.ability.GhostAbilityCatalog.Entry;
import java.util.List;

/** 以选中槽中心半径为单位。物理方向每十槽重复，逻辑索引在跨过十二点时继续前进。 */
public final class AbilityWheelCursor {
    public static final double STEP = Math.PI * 2 / AbilityWheelSlots.SIZE;
    public static final double INNER = .58, EDGE = 1.40, OUTER = 1.76;
    private static final int FAN_LIMIT = 9;
    private static final long HOVER_NS = 185_000_000L;
    // 从十二点顺时针数，只在打开轮盘时把淡出交界放到右下方。
    private static final int SEAM = 4;
    private final List<Entry> slots;
    private final List<Entry> catalog;
    private List<Entry> siblings = List.of();
    private int direction = -1, selected = -1, secondary = -1, offset;
    // first 是连续的物理槽号。回到中心只取消选择，保留当前螺旋。
    private int first, rotation;
    private double previousRadius, phase, scrollStart;
    private long scrollTime;
    private long hoverStart;
    private boolean dwelling;

    public AbilityWheelCursor(List<Entry> slots, List<Entry> catalog) {
        this.slots = slots;
        this.catalog = catalog;
        if (spiral()) first = SEAM - AbilityWheelSlots.SIZE;
    }

    public boolean spiral() { return slots.size() > AbilityWheelSlots.SIZE; }
    public int visibleCount() { return Math.min(AbilityWheelSlots.SIZE, slots.size()); }
    public int first() { return first; }
    public int indexAt(int position) { return Math.floorMod(position + rotation, slots.size()); }
    /** 圈内每个槽的半径和大小随鼠标的连续角度变化。跨扇区时整数和小数部分相互抵消。 */
    public double spiralDistance(int position) {
        return spiral() ? first + (AbilityWheelSlots.SIZE - 1) * .5 + phase - position : 0;
    }

    /** 滚轮立刻切换目标，图标从原来的角度滑入。 */
    public double scrollTravel(long now) {
        double remaining = Math.clamp(1 - (now - scrollTime) / 150_000_000.0, 0, 1);
        return scrollStart * remaining * remaining * remaining;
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
        return selected < 0 ? null : slots.get(selected);
    }
    public float reveal(long now) {
        if (!dwelling || siblings.isEmpty()) return 0;
        return Math.clamp((now - hoverStart - HOVER_NS) / 125_000_000f, 0f, 1f);
    }

    private void focus(int index, long now) {
        selected = index;
        offset = 0;
        hoverStart = now;
        dwelling = previousRadius >= INNER && previousRadius < EDGE;
        var entry = slots.get(index);
        siblings = entry == null ? List.of() : catalog.stream()
                .filter(e -> e.moduleId().equals(entry.moduleId()) && !e.ability().getId().equals(entry.ability().getId()))
                .toList();
    }

    public void move(double x, double y, long now) {
        double r = Math.hypot(x, y);
        double last = previousRadius;
        previousRadius = r;
        boolean inFan = secondary >= 0;
        secondary = -1;
        if (r < INNER || slots.isEmpty()) {
            direction = selected = -1;
            siblings = List.of();
            dwelling = false;
            return;
        }
        // 只有从主圈向外跨入已有扇面才锁定父槽。快速甩到远处仍按主圈方向选取。
        if (r <= OUTER && (inFan ? r >= EDGE - .06 : last < EDGE && r >= EDGE && reveal(now) > 0)) {
            double delta = Math.IEEEremainder(Math.atan2(y, x) - angle(), Math.PI * 2);
            double relative = delta / pitch() + count() * .5;
            if (relative >= -.12 && relative < count() + .12) {
                secondary = Math.clamp((int)Math.floor(relative), 0, count() - 1);
                return;
            }
        }
        int size = AbilityWheelSlots.SIZE;
        int next = AbilityWheelLayout.index(x, y, INNER, Double.POSITIVE_INFINITY, size);
        if (spiral() && direction >= 0) {
            double center = -Math.PI / 2 + next * STEP;
            phase = Math.IEEEremainder(Math.atan2(y, x) - center, Math.PI * 2) / STEP;
        }
        if (next == direction) {
            // 飞快穿过主槽后停在外圈，不允许计时结束时在指针下弹出技能。
            if (r >= EDGE) dwelling = false;
            else if (!dwelling) {
                dwelling = true;
                hoverStart = now;
            }
            return;
        }
        if (spiral() && direction >= 0) {
            int steps = Math.floorMod(next - direction + size / 2, size) - size / 2;
            first += steps;
        }
        direction = next;
        focus(indexAt(first + Math.floorMod(next - first, size)), now);
    }

    public void scroll(int steps, long now) {
        if (selected < 0 || steps == 0) return;
        if (secondary >= 0) {
            if (total() > count()) offset = Math.clamp(offset + steps, 0, total() - count());
        } else if (spiral()) {
            scrollStart = Math.clamp(scrollTravel(now) + steps, -2.0, 2.0);
            scrollTime = now;
            rotation = Math.floorMod(rotation + steps, slots.size());
            focus(Math.floorMod(selected + steps, slots.size()), now);
        }
    }
}
