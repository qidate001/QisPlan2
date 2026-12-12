package com.qidate.qisplan2.ghost.module.domain;

/**
 * 可合批的大气表现。模块只声明颜色与光学参数，不认识宿主或客户端。
 * 颜色通过 GhostDomainPalette 的色相混合与明度相乘融合，不依赖任何厉鬼配方。
 * tint 为基础染色，tintPerGrade 为每级增量，density 为每点强度的雾密度。
 * noise 控制流动雾，boundaryFade 为摄像机靠近内边界时的柔化距离。
 */
public record GhostDomainAtmosphere(float red, float green, float blue,
        float tint, float tintPerGrade, float maxTint, float density, float noise, float boundaryFade)
        implements GhostDomainEffect {
    /** 拒绝非有限数及越界颜色，避免坏声明污染整批像素。 */
    public GhostDomainAtmosphere {
        for (float value : new float[]{red, green, blue, tint, tintPerGrade, maxTint, density, noise, boundaryFade})
            if (!Float.isFinite(value) || value < 0) throw new IllegalArgumentException("Invalid atmosphere parameter");
        if (red > 1 || green > 1 || blue > 1 || maxTint > 1 || noise > 1)
            throw new IllegalArgumentException("Atmosphere color/opacity outside [0,1]");
    }
}
