package com.qidate.qisplan2.ghost.module.implementation.eye;
import com.qidate.qisplan2.ghost.module.form.GhostShape;
import static com.qidate.qisplan2.ghost.module.form.GhostShape.SURFACE;
import com.qidate.qisplan2.ghost.module.GhostRevival;

import com.qidate.qisplan2.ghost.module.ability.flow.*;

import com.qidate.qisplan2.ghost.module.form.GhostForm;
import com.qidate.qisplan2.ghost.module.form.GhostParts;
import com.qidate.qisplan2.ghost.module.form.GhostExistence;
import com.qidate.qisplan2.ghost.module.component.GhostSuppressionAura;

import com.qidate.qisplan2.ghost.module.ability.DefinedGhostAbility;
import com.qidate.qisplan2.ghost.bearing.SpiritualPart;
import com.qidate.qisplan2.ghost.corrosion.GhostCorrosion;
import com.qidate.qisplan2.ghost.module.GhostModule;
import com.qidate.qisplan2.ghost.module.data.GhostModuleInitialData;
import com.qidate.qisplan2.ghost.possession.classification.GhostClassification;
import com.qidate.qisplan2.ghost.possession.classification.GhostTag;
import java.util.Optional;
import java.util.List;
import java.util.ArrayList;
import com.qidate.qisplan2.ghost.module.domain.GhostDomainPanel;
import com.qidate.qisplan2.ghost.module.domain.GhostDomainGrowth;
import com.qidate.qisplan2.ghost.module.domain.GhostDomainPresets;
import com.qidate.qisplan2.ghost.module.domain.GhostDomainDefinition;
import com.qidate.qisplan2.ghost.module.domain.GhostDomainShaderEffect;
import com.qidate.qisplan2.ghost.domain.shape.SphereDomainShape;
import com.qidate.qisplan2.ghost.module.GhostMedium;
import com.qidate.qisplan2.ghost.module.ability.GhostAbility;
import com.qidate.qisplan2.ghost.module.ability.GhostStrengthEstimate;
import com.qidate.qisplan2.ghost.module.ability.GhostDomainShortcut;
import com.qidate.qisplan2.ghost.module.ability.GhostAbilityContext;
import net.minecraft.resources.ResourceLocation;

/**
 * 鬼眼模块的最小实现。
 *
 * 声明鬼域开关、层数调节、化虹与重启等独立主动能力，效果由环境出口负责。
 * 鬼域覆盖声明接触和看见语义；本模块暂不声明额外袭击规则。
 * 鬼域持久状态保存在模块 customData，模块不读取具体载体。
 */
public final class GhostEyeModule implements GhostModule {
    @Override public int panelColor() { return 0xff5365; }

    public static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath("qisplan2", "ghost_eye");
    public static final ResourceLocation TOGGLE_DOMAIN = ResourceLocation.fromNamespaceAndPath("qisplan2", "ghost_eye/toggle_domain");
    private static final GhostCorrosion CORROSION =
            GhostCorrosion.builder()
                    .add(SpiritualPart.EYE, 100)
                    .add(SpiritualPart.GLOBAL, 40)
                    .build();

    /**
     * 获取当前定义的唯一标识。
     * 注册、能力查找和规则分发使用此标识，不代表某个运行时实例。
     */
    @Override
    public ResourceLocation getId() { return ID; }

    /**
     * 提供新建模块实例的初始强度和复苏值。
     * 仅用于初始化；已存在实例以保存的模块数据为准。
     */
    @Override
    public GhostModuleInitialData getInitialData() { return new GhostModuleInitialData(100, 0); }

    /** 形态统一声明承载、侵蚀与力量来源，不判断宿主种类。 */
    @Override public GhostForm form() { return FORM; }

    private static final GhostForm FORM = GhostForm.DEFAULT
                .withShape(new GhostShape(GhostShape.STEVE, "domainOpen", null, List.of(
                        new GhostShape.Part(SURFACE,GhostShape.ITEM,ResourceLocation.parse("qisplan2:item/ghost_eye_closed"),
                                ResourceLocation.parse("qisplan2:item/ghost_eye_open"),0xffffff,10,true,false)),
                        "eyeMask", GhostEyeDomainControls::mask))
                .withParts(new GhostParts(10, GhostEyeModule::eyes, true))
                .withExistence(GhostExistence.SOURCE.withCorrosion(CORROSION))
                .withAppearances(List.of(
                        new GhostForm.Appearance(
                                ResourceLocation.parse("qisplan2:forehead"),
                                ResourceLocation.parse("qisplan2:item/ghost_eye_closed"),
                                ResourceLocation.parse("qisplan2:item/ghost_eye_open"),
                                "domainOpen")
                        )
                );

    /**
     * 声明本厉鬼的灵异分类标签，供压制关系匹配使用。
     */
    @Override
    public GhostClassification classification() {

        return GhostClassification.of(
                GhostTag.ENTITY,
                GhostTag.EXISTENCE_FORM,
                GhostTag.ORGAN,
                GhostTag.EYE
        );
    }

    /**
     * 声明能够压制的目标标签；空集合表示没有额外的标签压制对象。
     */
    @Override
    public GhostClassification suppressionTargets() {

        return GhostClassification.of(
                GhostTag.ENTITY
        );
    }

    /**
     * 返回可分配的压制单位数量，供驾驭压制配置使用。
     */
    @Override
    public int suppressionUnits() {
        return 10;
    }

    /**
     * 返回每个压制单位对应的基础灵异强度。
     */
    @Override
    public double suppressionUnitStrength() {
        return 100.0D;
    }

    /** 第一颗眼先解锁，开域仍需第六颗。 */
    @Override public double unlockPercent() { return 2; }

    public static int eyes(GhostRevival revival) {
        if (revival.atPercent(99)) return 10;
        for (int n = 9; n > 0; n--) if (revival.atPercent(n * 2)) return n;
        return 0;
    }

    @Override public int unlockedDomainLayers(GhostRevival revival) {
        return revival.atPercent(12) ? eyes(revival) : 0;
    }

    static final GhostStrengthEstimate STACKED = new GhostStrengthEstimate(values ->
            values.revival().atPercent(12) ? GhostDomainGrowth.stackedStrength(
                    values.componentActual(), eyes(values.revival())) : 0);

    @Override public GhostStrengthEstimate domainEstimate(GhostDomainShortcut shortcut) {
        return switch (shortcut) {
            case TOGGLE, STACK, UNSTACK -> STACKED;
            default -> null;
        };
    }

    @Override public ResourceLocation domainToggleId() { return TOGGLE_DOMAIN; }

    /** 无自动规则；主动调用也必须满足鬼域出口媒介。 */
    private static List<GhostMedium> abilityMedia() {
        return List.of(new GhostMedium() {
            /**
             * 获取当前定义的唯一标识。
             * 注册、能力查找和规则分发使用此标识，不代表某个运行时实例。
             */
            public ResourceLocation getId() { return TOGGLE_DOMAIN; }

            /**
             * 校验本媒介要求的环境、事件或输入条件。
             * 返回 false 会阻止本次能力执行，主动使用也不能绕过该检查。
             */
            public boolean allows(GhostAbilityContext context) {
                return context.getModuleContext().world().canToggleDomain();
            }
        });
    }

    /**
     * 返回本厉鬼自身的能力定义。
     * 世界效果由这些能力执行，输入桥和行为适配器只负责发起调用。
     */
    @Override public List<GhostAbility> getIntrinsicAbilities() {
        List<GhostAbility> abilities = new ArrayList<>(List.of(
        new DefinedGhostAbility(ResourceLocation.fromNamespaceAndPath(ID.getNamespace(), ID.getPath() + "/reboot"),
                ResourceLocation.parse("minecraft:textures/item/clock_00.png"),
                c -> c.getModuleContext().world().domain().grade() >= 6,new GhostAbilityFlow<>(GhostAbilityBehavior.instant(), c -> List.of(GhostAbilityFlow.LOCAL), (c, resolvedTarget, resolvedIntensity) ->  c.getModuleContext().world().domain().toggleReboot(), context -> context.getModuleContext().effectiveIntensity())).withMedia(abilityMedia()).withUnlock(r -> r.atPercent(12))));

        abilities.add(GhostEyeDomainControls.ability());
        abilities.addAll(GhostDomainPresets.layerAbilities(ID, 10));
        return List.copyOf(abilities);
    }

    /** 鬼域属于本模块的身体；覆盖产生接触，额外感知由声明决定。 */
    @Override
    public Optional<GhostDomainDefinition> domainDefinition() {
        return Optional.of(GhostEyeModuleDomain.DEFINITION);
    }

    /** 鬼域页面从本模块声明生成，不要求界面认识具体厉鬼。 */
    @Override
    public GhostDomainPanel domainPanel() { return GhostEyeDomainControls.panel(); }
}
