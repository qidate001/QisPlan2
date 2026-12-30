package com.qidate.qisplan2.ghost.module.implementation.divinationslip;

import com.qidate.qisplan2.ghost.module.form.GhostForm;
import com.qidate.qisplan2.ghost.curse.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import java.util.UUID;
import java.util.List;

/** 鬼签的持续复苏能力，定义归属完整鬼签模块，不另行注册。 */
public final class GhostDivinationSlipModuleRevivalCurse implements CurseType {
    public static final ResourceLocation ID=ResourceLocation.fromNamespaceAndPath("qisplan2","ghost_divination_revival");
    /** 此 ID 用于存档和展示，绝不替代完整模块 ID。 */
    /** HUD 图标也随模块定义提供。 */
    @Override public GhostForm form(){return GhostForm.DEFAULT.withVisual(new GhostForm.Visual(ResourceLocation.fromNamespaceAndPath("qisplan2","textures/modules/ghost_divination_slip/ghost_sign.png"),true,List.of()));}
    @Override public ResourceLocation id(){return ID;}
    /** 活跃期间复苏效率翻倍；倍率由共享复苏入口读取。 */
    @Override public double revivalMultiplier(){return 2;}
    /** 新实例拥有独立 UUID、强度和寿命。 */
    @Override public Curse create(UUID target,CurseSource source,CompoundTag state){return new Instance(UUID.randomUUID(),target,source,state.getInt("Strength"),state.contains("RemainingTicks")?state.getInt("RemainingTicks"):6000);}
    /** 完整还原实例；倍速不是向目标写一个永久属性，因此不会残留。 */
    @Override public Curse loadInstance(CompoundTag tag){return new Instance(tag.getUUID("Id"),tag.getUUID("Target"),Source.load(tag.getCompound("Source")),tag.getInt("Strength"),tag.getInt("RemainingTicks"));}
    /** 只保存诅咒状态，复苏倍率由定义提供。 */
    private static final class Instance extends AbstractCurse {
        private Instance(UUID id,UUID target,CurseSource source,int strength,int ticks){super(id,ID,target,source,strength,ticks);}
        /** 常态属性不需要每 tick 向目标追加增益，持续时间由管理器统一推进。 */
        @Override public void tick(MinecraftServer server){}
    }

    /** 复苏诅咒来源；保留旧来源 ID 与空 NBT 格式，兼容已有存档。 */
    public static final class Source
            implements CurseSource {

        public static final ResourceLocation ID =
                ResourceLocation.fromNamespaceAndPath(
                        "qisplan2",
                        "ghost_divination"
                );

        /** 返回来源序列化标识；与完整厉鬼模块的注册 ID 分开。 */
        @Override
        public ResourceLocation getType() {
            return ID;
        }

        /** 鬼签来源无需绑定原宿主，保留兼容旧存档的空来源快照。 */
        @Override
        public CompoundTag save() {
            return new CompoundTag();
        }

        /** 从来源快照恢复；诅咒可在原宿主离场后继续运行。 */
        public static Source load(
                CompoundTag tag
        ) {
            return new Source();
        }
    }
}
