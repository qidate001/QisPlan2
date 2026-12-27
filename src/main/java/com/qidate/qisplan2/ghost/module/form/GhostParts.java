package com.qidate.qisplan2.ghost.module.form;

import com.qidate.qisplan2.ghost.module.GhostRevival;
import com.qidate.qisplan2.ghost.module.domain.GhostDomainGrowth;

import java.util.Objects;
import java.util.function.ToIntFunction;

/** 同一形态中的同质部分。只声明数量与复苏条件，不创建独立模块、复苏时钟或存档。 */
public record GhostParts(int total, ToIntFunction<GhostRevival> awakening, boolean stackWithDomain) {
    public static final GhostParts SINGLE = new GhostParts(1, progress -> 1, false);

    public GhostParts {
        if (total < 1) throw new IllegalArgumentException("Invalid part count");
        Objects.requireNonNull(awakening);
    }

    public int awake(GhostRevival progress) {
        return progress.dormant() ? 0 : Math.clamp(awakening.applyAsInt(progress), 0, total);
    }

    /** activeLayers 为实际在场的层数，关域传 0。参与叠加的部分从余量中扣除。 */
    public Strength resolve(GhostRevival progress, double unit, int activeLayers) {
        int count = awake(progress);
        int used = stackWithDomain ? Math.clamp(activeLayers, 0, Math.min(count, GhostDomainGrowth.MAX_STACKS)) : 0;
        return new Strength(total, count, used, used == 0 ? 0 : GhostDomainGrowth.stackedStrength(unit, used),
                (count - used) * unit);
    }

    public record Strength(int total, int awake, int used, double stacked, double free) {
        public double actual() { return Math.min(Double.MAX_VALUE, stacked + free); }
    }
}
