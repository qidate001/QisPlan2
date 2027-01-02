package com.qidate.qisplan2.ghost.module.implementation;

import com.qidate.qisplan2.ghost.module.form.GhostFormInput;
import com.qidate.qisplan2.ghost.module.environment.GhostAttachmentKind;

import com.qidate.qisplan2.ghost.module.form.GhostInteraction;

import com.qidate.qisplan2.ghost.module.form.GhostPhysicalForm;
import com.qidate.qisplan2.ghost.module.form.GhostShapes;
import com.qidate.qisplan2.ghost.module.form.GhostShape;
import com.qidate.qisplan2.ghost.module.form.GhostAssets;
import com.qidate.qisplan2.ghost.module.ability.flow.*;

import com.qidate.qisplan2.ghost.module.form.GhostForm;
import com.qidate.qisplan2.ghost.module.ImmediateGhostModule;
import com.qidate.qisplan2.ghost.module.GhostModuleContext;
import com.qidate.qisplan2.ghost.module.ability.GhostAbility;
import com.qidate.qisplan2.ghost.module.ability.GhostAbilityContext;
import com.qidate.qisplan2.ghost.module.suppression.GhostSuppression;
import java.util.List;
import net.minecraft.resources.ResourceLocation;

/** 完整棺材钉模块：插入能力建立附着关系，插入媒介持续成立便产生无解压制。 */
public final class CoffinNailModule implements ImmediateGhostModule {
    @Override public int panelColor() { return 0xa0abb9; }

    public static final ResourceLocation ID = ResourceLocation.parse("qisplan2:coffin_nail");

    /** 钉头朝外，穿刺时按钉身的原始嵌入深度放置。 */
    public static final ResourceLocation EMBED = ResourceLocation.parse("qisplan2:coffin_nail/embed");
    private static final GhostForm FORM = GhostForm.DEFAULT
            .withInteractions(GhostInteraction.ability("insert", GhostInteraction.Trigger.ON_HOST, EMBED))
            .withPhysical(GhostPhysicalForm.handheld(GhostPhysicalForm.Handling.STYLUS, 0))
            .withAppearances(List.of(new GhostForm.Appearance(ResourceLocation.parse("qisplan2:embedded"),
                    GhostAssets.asset(ID,"embedded"),null,"")))
            .withShape(new GhostShape(GhostShape.Body.baked(60,List.of(GhostShapes.face(0,3,-9)),
                    GhostShape.Region.local(GhostShape.SURFACE,GhostShapes.energy(0,5,-9,6)),
                    GhostShapes.piece(ID,"embedded",0,2.1f,5.5f,0)),"",null,List.of(
                    GhostShapes.accessory(GhostShape.PIERCE, GhostAssets.asset(ID,"embedded"),null).asStructure(2.1f,5.5f))));

    /** 立体外观独立于背包物品模型。 */
    @Override public GhostForm form() { return FORM; }
    /** 返回模块类型，不表示具体插入来源的身份。 */
    @Override public ResourceLocation getId() { return ID; }
    /** 附着关系变化时读取一次，不按 tick 重放压制或刷新倒计时。 */
    @Override
    public List<GhostSuppression> getSuppressions(GhostModuleContext module) {
        return module.world().attachments().embedded() ? List.of(GhostSuppression.absolute()) : List.of();
    }

    /** 必须由对目标的动作提供已验证的接触面，不能通过轮盘或瞄准兜底插入。 */
    @Override public List<GhostAbility> getIntrinsicAbilities() {
        return List.of(new GhostAbility() {
            public ResourceLocation getId() { return EMBED; }
            public boolean isPublicSkill() { return false; }
            public boolean canExecute(GhostAbilityContext c) {
                return c.parameters() instanceof GhostFormInput input && input.contact() != null
                        && input.contact().canAttach(GhostAttachmentKind.INSERT);
            }
            public GhostAbilityBehavior<GhostAbilityContext> behavior() { return GhostAbilityBehavior.instant(); }
            public List<GhostEffectTarget> targets(GhostAbilityContext c) {
                return GhostAbilityTargets.one(((GhostFormInput)c.parameters()).contact());
            }
            public boolean result(GhostAbilityContext c, GhostEffectTarget target, double intensity) {
                return target.attach(GhostAttachmentKind.INSERT);
            }
        });
    }
}
