package com.qidate.qisplan2.ghost.module.domain;

import net.minecraft.resources.ResourceLocation;

/** 可由任意模块声明的维度常驻后处理，独立于当前是否存在临时鬼域。 */
public record DimensionVisual(ResourceLocation dimension,ResourceLocation shader) implements GhostDomainEffect {}
