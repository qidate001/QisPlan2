package com.qidate.qisplan2.ghost.possession.manager;

import net.minecraft.resources.ResourceLocation;

import java.util.HashMap;
import java.util.Map;

/** 只同步施放和持续行为的起止。非负值为恢复起点，负值为同时持续中的能力数量的相反数。 */
public record BalanceRecovery(Map<ResourceLocation, Long> states) {
    public static final int TICKS = 60;
    public static final BalanceRecovery EMPTY = new BalanceRecovery(Map.of());

    public BalanceRecovery {
        states = Map.copyOf(states);
    }

    public double progress(ResourceLocation id, long now) {
        Long start = states.get(id);
        if (start == null) return 1;
        return start < 0 ? 0 : Math.clamp((now - start) / (double) TICKS, 0, 1);
    }

    public enum Event { CAST, BEGIN, END }

    public BalanceRecovery update(ResourceLocation id, long now, Event event) {
        long old = states.getOrDefault(id, 0L);
        if (event == Event.END && old >= 0 || event == Event.CAST && old < 0) return this;
        long next = switch (event) {
            case BEGIN -> Math.min(0L, old) - 1;
            case END -> old < -1 ? old + 1 : now;
            case CAST -> now;
        };
        if (states.containsKey(id) && next == old) return this;
        var copy = new HashMap<>(states);
        copy.values().removeIf(t -> t >= 0 && now - t >= TICKS);
        copy.put(id, next);
        return new BalanceRecovery(copy);
    }
}
