package com.qidate.qisplan2.ghost.module.domain;

/** 可复用的体积火幕声明；颜色取共享空间混色，目标外观由宿主适配层解释。 */
public record GhostDomainFlames(float intensity, float scale, float speed) implements GhostDomainEffect {
    /** 强度为零关闭效果；限制参数，避免无限亮度或噪声频率。 */
    public GhostDomainFlames {
        if (!Float.isFinite(intensity) || intensity < 0 || intensity > 4
                || !Float.isFinite(scale) || scale <= 0 || scale > 4
                || !Float.isFinite(speed) || speed <= 0 || speed > 8)
            throw new IllegalArgumentException("Invalid flame parameters");
    }
}
