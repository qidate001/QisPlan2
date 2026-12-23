package com.qidate.qisplan2.ghost.module;

/** 非休眠即可使用。保留一点起步强度，避免零强度的目标分配直接丢弃调用。 */
public interface ImmediateGhostModule extends GhostModule {
    @Override default double unlockPercent() { return 0; }

    @Override default double actualStrength(double essence, GhostRevival revival) {
        if (revival.dormant()) return 0;
        return Math.max(Math.min(1, essence), GhostModule.super.actualStrength(essence, revival));
    }
}
