package com.qidate.qisplan2.ghost.module.implementation.tombstone;

import com.qidate.qisplan2.ghost.module.form.GhostFormInput;

import com.qidate.qisplan2.ghost.module.form.GhostInteraction;

import com.qidate.qisplan2.ghost.module.form.GhostPhysicalForm;
import com.qidate.qisplan2.ghost.module.form.GhostShapes;
import com.qidate.qisplan2.ghost.module.form.GhostShape;
import com.qidate.qisplan2.ghost.module.form.GhostForm;
import com.qidate.qisplan2.ghost.module.ability.flow.*;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import com.qidate.qisplan2.ghost.module.GhostPhysicalFacts;
import com.qidate.qisplan2.ghost.curse.CurseType;
import com.qidate.qisplan2.ghost.module.ability.GhostInvocationParameters;
import com.qidate.qisplan2.ghost.module.GhostModule;
import com.qidate.qisplan2.ghost.module.ability.GhostAbility;
import com.qidate.qisplan2.ghost.module.ability.GhostAbilityContext;
import com.qidate.qisplan2.ghost.module.data.GhostModuleInitialData;

import static com.qidate.qisplan2.QisPlan2.MODID;

import java.util.List;

/**
 * 鬼墓碑模块。
 *
 * 由形态动作请求题字，能力负责验证工具和碑面。
 */
public final class GhostTombstoneModule implements GhostModule {
    @Override public int panelColor() { return 0x88a5b8; }

    public static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath(MODID, "ghost_tombstone");

    /** 碑面、碑额和碑顶分别接受不同部件，薄碑以厚度中心对齐。 */
    private static final ResourceLocation INSCRIPTION_ABILITY_ID = ResourceLocation.fromNamespaceAndPath(MODID, "ghost_tombstone/inscription");
    private static final GhostForm FORM = GhostForm.DEFAULT
            .withInteractions(GhostInteraction.ability("inscribe", GhostInteraction.Trigger.WITH_STYLUS, INSCRIPTION_ABILITY_ID))
            .withPhysical(GhostPhysicalForm.structure(GhostPhysicalForm.Structure.TABLET))
            .withShape(new GhostShape(GhostShape.Body.baked(80,List.of(
                    GhostShapes.face(0,26,-.75f), GhostShapes.face(0,8,-.75f),
                    GhostShapes.at(GhostShape.PANEL,0,18,-1,.8f),
                    GhostShapes.at(GhostShape.PIERCE,0,13,-.6f,.5f)),
                    GhostShape.Region.local(GhostShape.SURFACE,GhostShapes.energy(0,33,0,9)),
                    GhostShapes.piece(ID,"body",0,8,5.5f,0))));
    @Override public GhostForm form() { return FORM; }

    private static final List<CurseType> CURSES = List.of(new GhostTombstoneModuleCurse());
    private static final List<GhostAbility> ABILITIES = List.of(new InscriptionAbility());

    /**
     * 获取当前定义的唯一标识。
     * 注册、能力查找和规则分发使用此标识，不代表某个运行时实例。
     */
    @Override
    public ResourceLocation getId() {
        return ID;
    }

    /**
     * 提供新建模块实例的初始强度和复苏值。
     * 仅用于初始化；已存在实例以保存的模块数据为准。
     */
    @Override
    public GhostModuleInitialData getInitialData() { return new GhostModuleInitialData(25.0D, 0.0D); }

    /** 墓碑诅咒随完整厉鬼声明，保留原存档 ID。 */
    @Override public List<CurseType> curses() { return CURSES; }

    /**
     * 返回本厉鬼自身的能力定义。
     * 世界效果由这些能力执行，输入桥和行为适配器只负责发起调用。
     */
    @Override
    public List<GhostAbility> getIntrinsicAbilities() {
        return ABILITIES;
    }


    private static final class InscriptionAbility implements GhostAbility {
        @Override public boolean needsRecipient() { return true; }
        /** 本能力无持续前摇，显式声明瞬时行为。 */
        @Override public GhostAbilityBehavior<GhostAbilityContext> behavior(){return GhostAbilityBehavior.instant();}

        /** 当前能力的作用范围由此阶段声明。 */
        @Override public List<GhostEffectTarget> targets(GhostAbilityContext context){
            return GhostAbilityTargets.one(context.getModuleContext().world().effectTarget(recipient(context)));
        }

        /** 技能图标由所属模块直接声明。 */
        @Override public ResourceLocation iconTexture() { return ResourceLocation.parse("minecraft:textures/item/feather.png"); }

        /**
         * 获取当前定义的唯一标识。
         * 注册、能力查找和规则分发使用此标识，不代表某个运行时实例。
         */
        @Override
        public ResourceLocation getId() {
            return INSCRIPTION_ABILITY_ID;
        }

        /**
         * 检查本次能力调用的事件、参数或环境是否可用于执行。
         * 模块可用性与媒介由统一执行器共同校验。
         */
        @Override
        public boolean canExecute(GhostAbilityContext context) {
            return recipient(context) instanceof Player player
                    && context.getModuleContext().world().canInscribe()
                    && isInscribable(player.getMainHandItem());
        }

        /**
         * 执行当前能力的效果。
         * 调用方应使用统一执行器，以确保模块状态和媒介已经检查。
         */
        @Override public boolean result(GhostAbilityContext context, GhostEffectTarget resolvedTarget, double resolvedIntensity) {
            return resolvedTarget.inscribe();
        }

        /**
         * 检查物品是否带有鬼墓碑题字标签，作为题字操作的输入限制。
         */
        private static boolean isInscribable(ItemStack stack) {
            return GhostPhysicalFacts.canEngrave(stack);
        }
    }

    /** 自动交互与主动输入共用同一个题字对象，不读取模块宿主。 */
    private static LivingEntity recipient(GhostAbilityContext context) {
        if (context.parameters() instanceof GhostFormInput event) return event.user();
        return context.parameters() instanceof GhostInvocationParameters input ? input.recipient() : null;
    }
}
