package com.qidate.qisplan2.ghost.module.implementation.divinationslip;

import com.qidate.qisplan2.ghost.module.ability.flow.*;

import com.qidate.qisplan2.ghost.module.form.GhostForm;
import com.qidate.qisplan2.ghost.curse.AbstractCurse;
import com.qidate.qisplan2.ghost.curse.Curse;
import com.qidate.qisplan2.ghost.curse.CurseAbilityContext;
import com.qidate.qisplan2.ghost.curse.CurseSource;
import com.qidate.qisplan2.ghost.curse.CurseType;
import com.qidate.qisplan2.ghost.module.component.GhostComponentProgram;
import com.qidate.qisplan2.ghost.module.event.SupernaturalAttackEvent;
import com.qidate.qisplan2.ghost.module.event.SupernaturalSuppressionEvent;
import com.qidate.qisplan2.ghost.module.influence.GhostAttackResponses;
import com.qidate.qisplan2.ghost.module.influence.GhostInfluenceProvider;
import com.qidate.qisplan2.ghost.module.influence.GhostInfluenceType;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;

/** 生签诅咒组件：由鬼签模块声明，集中定义规则、能力、实例和来源，不独立注册厉鬼。 */
public class GhostDivinationSlipModuleCurse implements CurseType {

    public static final ResourceLocation ID =
            ResourceLocation.fromNamespaceAndPath(
                    "qisplan2",
                    "ghost_divination"
            );

    private static final ResourceLocation PROTECT = ResourceLocation.fromNamespaceAndPath("qisplan2","life_curse/protect");
    private static final GhostComponentProgram<CurseAbilityContext> PROGRAM = new GhostComponentProgram<>(
        List.of(new GhostComponentProgram.Ability<>(PROTECT,c->c.incoming()!=null&&c.incoming().event().remainingIntensity() > 0,new GhostAbilityFlow<>(GhostAbilityBehavior.instant(), c -> List.of(GhostAbilityFlow.LOCAL), (c, resolvedTarget, resolvedIntensity) -> {GhostDivinationSlipModule.resolveLifeProtection(c.incoming(),c.strength(),c.remove()); return true;}))),
        List.of(new GhostComponentProgram.Rule<>(ResourceLocation.parse("qisplan2:life_curse/respond"),
            Set.of(SupernaturalAttackEvent.class,SupernaturalSuppressionEvent.class),c->true,
            (execution,event)->execution.execute(PROTECT),Set.of(PROTECT))));

    /** HUD 图标也随模块定义提供。 */
    @Override public GhostForm form(){return GhostForm.DEFAULT.withVisual(new GhostForm.Visual(ResourceLocation.fromNamespaceAndPath("qisplan2","textures/modules/ghost_divination_slip/life_sign.png"),true,List.of()));}

    /** 生签只有受到袭击或压制才调用保护能力；持续时间仍由生命周期推进。 */
    @Override public GhostComponentProgram<CurseAbilityContext> program() { return PROGRAM; }

    @Override
    public ResourceLocation id() {
        return ID;
    }

    @Override
    public Curse create(
            UUID target,
            CurseSource source,
            CompoundTag initialState
    ) {
        int strength =
                initialState.contains("Strength")
                        ? initialState.getInt("Strength")
                        : Instance.DEFAULT_STRENGTH;

        int remainingTicks =
                initialState.contains("RemainingTicks")
                        ? initialState.getInt("RemainingTicks")
                        : Instance.DEFAULT_DURATION;

        return new Instance(
                target,
                (Source) source,
                strength,
                remainingTicks
        );
    }

    @Override
    public Curse loadInstance(CompoundTag tag) {
        UUID id = tag.getUUID("Id");
        UUID target = tag.getUUID("Target");
        Source source = Source.load(tag.getCompound("Source"));
        int strength = tag.getInt("Strength");
        int remainingTicks = tag.getInt("RemainingTicks");
        return new Instance(
                id,
                target,
                source,
                strength,
                remainingTicks
        );
    }

    public static final class Instance extends AbstractCurse implements GhostInfluenceProvider {

        /**
         * 生签诅咒类型。
         */
        public static final ResourceLocation TYPE =
                GhostDivinationSlipModuleCurse.ID;

        /**
         * 生签默认强度。
         */
        public static final int DEFAULT_STRENGTH = 50;

        /**
         * 灵异冲突式死机状态下的生签强度。
         */
        public static final int STUN_STRENGTH = 20;

        /**
         * 生签持续时间。
         */
        public static final int DEFAULT_DURATION = 5 * 60 * 20;

        /**
         * 创建新的生签诅咒。
         */
        public Instance(UUID target, Source source, int strength, int remainingTicks) {
            this(UUID.randomUUID(), target, source, strength, remainingTicks);
        }

        /**
         * 从保存数据恢复生签诅咒。
         */
        public Instance(UUID id, UUID target, Source source, int strength, int remainingTicks) {
            super(id, GhostDivinationSlipModuleCurse.ID, target, source, strength, remainingTicks);
        }

        /**
         * 增加剩余持续时间。
         *
         * @param ticks 增加的 Tick 数
         */
        public void addTime(
                int ticks
        ) {
            if (ticks <= 0)
                return;

            setRemainingTicks(getRemainingTicks() + ticks);
        }

        @Override
        public void tick(
                MinecraftServer server
        ) {
            // 持续时间由管理器统一推进，沉寂时也不会冻结寿命。
        }

        /** 持续诅咒只桥接模块声明，不要求原宿主仍在场，也不把保护挂在袭击者身上。 */
        @Override public GhostAttackResponses.Response attackResponse(Runnable remove) {
            return new GhostAttackResponses.Response(200,
                    attack -> new GhostDivinationSlipModuleCurse().program().dispatch(attack.event(),
                        new CurseAbilityContext(getId(),getTarget(),getStrength(),attack.event(),attack,remove,null)));
        }

        /** 生签保护来自鬼签模块，不能与鬼草丛等其他模块误判为同源死机。 */
        @Override public ResourceLocation influenceModuleId() { return GhostDivinationSlipModule.ID; }

        @Override
        public GhostInfluenceType getInfluenceType() {
            return GhostInfluenceType.PROTECTION;
        }

        @Override
        public double getInfluenceIntensity() {
            return getStrength();
        }
    }

    public static final class Source implements CurseSource {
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
