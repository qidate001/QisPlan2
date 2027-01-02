package com.qidate.qisplan2.ghost.module.form;

import com.qidate.qisplan2.ghost.module.domain.GhostDomainEffect;
import net.minecraft.resources.ResourceLocation;
import java.util.List;
import java.util.Objects;

/** 模块、鬼域与诅咒共用的形态声明；只描述模块特征，不获取或判断宿主。 */
public record GhostForm(Visual visual, List<Appearance> appearances, ResourceLocation representation,
        GhostExistence existence, GhostParts parts, GhostShape shape, GhostPhysicalForm physical,
        List<GhostInteraction> interactions) {
    public GhostForm(Visual visual, List<Appearance> appearances, ResourceLocation representation,
                     GhostExistence existence, GhostParts parts, GhostShape shape, GhostPhysicalForm physical) {
        this(visual, appearances, representation, existence, parts, shape, physical, List.of());
    }
    /** 动作属于声明，按次生成的目标和操作者绝不写入共享形态。 */
    public GhostForm withInteractions(GhostInteraction... actions) {
        return new GhostForm(visual, appearances, representation, existence, parts, shape, physical, List.of(actions));
    }
    public GhostForm(Visual visual, List<Appearance> appearances, ResourceLocation representation,
                     GhostExistence existence, GhostParts parts, GhostShape shape) {
        this(visual, appearances, representation, existence, parts, shape, GhostPhysicalForm.UNBOUND);
    }
    public GhostForm withPhysical(GhostPhysicalForm value) {
        return new GhostForm(visual, appearances, representation, existence, parts, shape, value, interactions);
    }
    public GhostForm(Visual visual, List<Appearance> appearances, ResourceLocation representation,
                     GhostExistence existence, GhostParts parts) {
        this(visual, appearances, representation, existence, parts, GhostShape.DEFAULT);
    }
    /** 未指定外观时使用通用黑色人形。 */
    public GhostForm withShape(GhostShape value) {
        return new GhostForm(visual, appearances, representation, existence, parts, value, physical, interactions);
    }
    public GhostForm(Visual visual, List<Appearance> appearances, ResourceLocation representation, GhostExistence existence) {
        this(visual, appearances, representation, existence, GhostParts.SINGLE);
    }
    public GhostForm withParts(GhostParts value) {
        return new GhostForm(visual, appearances, representation, existence, value, shape, physical, interactions);
    }

    public static final ResourceLocation NONE = ResourceLocation.parse("qisplan2:none");
    public static final ResourceLocation TEXT = ResourceLocation.parse("qisplan2:text");
    public static final GhostForm DEFAULT = new GhostForm(Visual.EMPTY,List.of(),NONE,GhostExistence.SOURCE);
    /** 视觉由通用渲染器或已注册的效果适配器解释。 */
    public record Visual(ResourceLocation icon, boolean detectable, List<GhostDomainEffect> effects) {
        public static final Visual EMPTY = new Visual(null,true,List.of());
        public Visual { effects=List.copyOf(effects); }
    }
    /** 外观锚点和状态资源；状态键由模块写入，宿主只负责锚点映射。 */
    public record Appearance(ResourceLocation anchor, ResourceLocation closedModel,
            ResourceLocation activeModel, String activeState) {}
    /** 拒绝空声明并复制列表，定义不能夹带运行实例状态。 */
    public GhostForm {
        Objects.requireNonNull(physical); Objects.requireNonNull(shape); Objects.requireNonNull(parts); Objects.requireNonNull(visual); Objects.requireNonNull(representation); Objects.requireNonNull(existence);
        appearances=List.copyOf(appearances);
        interactions=List.copyOf(interactions);
    }
    /** 调整存在声明，其余形态保持不变。 */
    public GhostForm withExistence(GhostExistence value) { return new GhostForm(visual,appearances,representation,value,parts,shape,physical,interactions); }
    /** 声明文字等可被过程介入识别的形态。 */
    public GhostForm withRepresentation(ResourceLocation value) { return new GhostForm(visual,appearances,value,existence,parts,shape,physical,interactions); }
    /** 声明视觉，不要求宿主知道具体厉鬼。 */
    public GhostForm withVisual(Visual value) { return new GhostForm(value,appearances,representation,existence,parts,shape,physical,interactions); }
    /** 声明可随状态变化的外观。 */
    public GhostForm withAppearances(List<Appearance> value) { return new GhostForm(visual,value,representation,existence,parts,shape,physical,interactions); }
}
