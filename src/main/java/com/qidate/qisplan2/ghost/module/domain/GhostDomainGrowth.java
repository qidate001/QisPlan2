package com.qidate.qisplan2.ghost.module.domain;

import com.qidate.qisplan2.ghost.domain.GhostDomainConflict;

/** 鬼域等级按强度所在的闭上界区间计算。空间叠加上限不限制等级。 */
public final class GhostDomainGrowth {
    public static final int MAX_STACKS = 10;
    private static final double[] FACTORS = new double[MAX_STACKS];
    static {
        FACTORS[0] = 1;
        for (int index = 1; index < MAX_STACKS; index++) FACTORS[index] = FACTORS[index - 1] * 3;
    }

    private GhostDomainGrowth() {}

    public static int gradeFor(double strength) {
        if (!Double.isFinite(strength) || strength < 0) throw new IllegalArgumentException("Invalid domain strength");
        int grade = 1;
        for (double ceiling = 100; strength > ceiling; ceiling *= 3) grade++;
        return grade;
    }

    /** 从指定层开始找首个能在当前源头位置展开的层。0 表示任何允许的层都无法维持。 */
    public static int firstViableLayer(double base, int requested, double opposing, double estimate) {
        if (!GhostDomainConflict.crushes(opposing, stackedStrength(base, requested))) return requested;
        for (int layer = requested + 1; layer <= MAX_STACKS; layer++) {
            double strength = stackedStrength(base, layer);
            if (strength > estimate) break;
            if (!GhostDomainConflict.crushes(opposing, strength)) return layer;
        }
        return 0;
    }

    public static double stackedStrength(double base, int stacks) {
        if (stacks < 1 || stacks > MAX_STACKS || !Double.isFinite(base) || base < 0)
            throw new IllegalArgumentException("Invalid domain stack");
        return Math.min(Double.MAX_VALUE, base * FACTORS[stacks - 1]);
    }
}
