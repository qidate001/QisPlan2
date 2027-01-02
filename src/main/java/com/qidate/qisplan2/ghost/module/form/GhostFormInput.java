package com.qidate.qisplan2.ghost.module.form;

import com.qidate.qisplan2.ghost.module.ability.GhostAbilityParameters;
import com.qidate.qisplan2.ghost.module.ability.flow.GhostEffectTarget;
import net.minecraft.world.entity.LivingEntity;
import org.jetbrains.annotations.Nullable;

/** 仅供本次形态能力使用的可信输入。没有实现 GhostEvent，规则无法订阅右键。 */
public record GhostFormInput(LivingEntity user, @Nullable LivingEntity target,
                             @Nullable GhostEffectTarget contact) implements GhostAbilityParameters {}
