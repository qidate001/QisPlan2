package com.qidate.qisplan2.core;

import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import com.qidate.qisplan2.entity.ModularGhostEntity;
import com.qidate.qisplan2.entity.CallingGhostEntity;
import com.qidate.qisplan2.entity.KnockingGhostEntity;
import com.qidate.qisplan2.entity.TestGeckoEntity;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;

public final class ModEntityAttributes {

    private ModEntityAttributes() {}

    public static void register(
            EntityAttributeCreationEvent event
    ) {
        // 通用模块化厉鬼
        event.put(
                ModEntities.MODULAR_GHOST.get(),
                ModularGhostEntity.createAttributes()
                        .build()
        );

        // 独特实体分别声明自身基础属性；静态工厂不会多态分派，必须调用对应实体的方法。
        event.put(ModEntities.GHOST_PAINTING.get(), ModularGhostEntity.createAttributes()
                .add(Attributes.MOVEMENT_SPEED, 0).add(Attributes.KNOCKBACK_RESISTANCE, 1).build());
        event.put(ModEntities.NPC.get(), Mob.createMobAttributes().add(Attributes.MOVEMENT_SPEED, 0.26).add(Attributes.MAX_HEALTH, 20).build());
        event.put(ModEntities.CALLING_GHOST.get(),CallingGhostEntity.createAttributes().build());
        event.put(ModEntities.KNOCKING_GHOST.get(),KnockingGhostEntity.createAttributes().build());

        // GeckoLib 测试实体
        event.put(
                ModEntities.TEST_GECKO.get(),
                TestGeckoEntity.createAttributes()
                        .build()
        );
    }
}