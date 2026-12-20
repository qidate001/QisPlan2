package com.qidate.qisplan2.ghost.module.domain;

import com.qidate.qisplan2.ghost.module.component.GhostComponentProgram;
import com.qidate.qisplan2.ghost.module.component.GhostSuppressionAura;

import com.qidate.qisplan2.ghost.domain.GhostDomainShape;
import java.util.Objects;
import com.qidate.qisplan2.ghost.module.form.GhostForm;
import java.util.List;
import java.util.function.DoubleFunction;

/**
 * 模块声明的鬼域身体。只描述几何、感知与表现，不注册第二套厉鬼类型。
 * 分层、覆盖竞争、隔绝、传送和飞行由鬼域框架实施；效果由模块能力实施。
 * effects 是模块自行组合的表现声明；框架不列举鬼雨等具体效果。
 */
public record GhostDomainDefinition(double radius, boolean automatic,
        DoubleFunction<GhostDomainShape> shape, boolean touch, boolean sight,
        int exposureInterval, boolean entityVision, boolean teleport, List<GhostDomainEffect> effects,
        boolean layered, GhostDomainSettings defaultSettings,
        GhostComponentProgram<GhostDomainAbilityContext> program, GhostSuppressionAura suppression, GhostForm form) {

    /** 设置鬼域自己的完整形态，保留框架几何与规则。 */
    public GhostDomainDefinition withForm(GhostForm value) {
        return new GhostDomainDefinition(radius,automatic,shape,touch,sight,exposureInterval,entityVision,
            teleport,value.visual().effects(),layered,defaultSettings,program,suppression,value);
    }

    /** 拒绝非法声明，避免把不合法的范围或周期带入世界运行时。 */
    public GhostDomainDefinition {
        if (!Double.isFinite(radius) || radius < 0 || exposureInterval < 0)
            throw new IllegalArgumentException("Invalid domain definition");

        Objects.requireNonNull(program);
        Objects.requireNonNull(suppression);
        Objects.requireNonNull(shape);
        Objects.requireNonNull(defaultSettings);
        Objects.requireNonNull(form);
        effects = form.visual().effects();
    }

    /** 同一套组件规则、能力和媒介执行模型用于鬼域与诅咒。 */
    public GhostDomainDefinition withProgram(GhostComponentProgram<GhostDomainAbilityContext> value){
        return new GhostDomainDefinition(radius, automatic, shape, touch, sight, exposureInterval, entityVision,
                teleport, effects, layered, defaultSettings, value, suppression, form);
    }

    /** 快速声明鬼域的常态压制；框架只维护覆盖关系，不识别具体厉鬼。 */
    public GhostDomainDefinition withSuppression(GhostSuppressionAura value){
        return new GhostDomainDefinition(radius, automatic, shape, touch, sight, exposureInterval, entityVision,
                teleport, effects, layered, defaultSettings, program, value, form);
    }

    /** 未显式声明的鬼域不分层，采用允许进入、禁止离开的通用配置。 */
    public GhostDomainDefinition(double radius, boolean automatic,
            DoubleFunction<GhostDomainShape> shape, boolean touch, boolean sight,
            int exposureInterval, boolean entityVision, boolean teleport, List<GhostDomainEffect> effects) {

        this(radius, automatic, shape, touch, sight, exposureInterval,
                entityVision, teleport, effects, false, GhostDomainSettings.DEFAULT, GhostComponentProgram.empty(),
                GhostSuppressionAura.NONE, GhostForm.DEFAULT.withVisual(new GhostForm.Visual(null, true, effects)));
    }

    /** 在完整模块声明中显式选择分层能力，保留其他默认值。 */
    public GhostDomainDefinition withLayering(boolean value) {
        return new GhostDomainDefinition(radius, automatic, shape, touch, sight,
                exposureInterval, entityVision, teleport, effects, value, defaultSettings, program, suppression, form);
    }

    /** 默认配置只用于尚未保存配置的新实例，不覆盖玩家已经编辑的设置。 */
    public GhostDomainDefinition withDefaults(GhostDomainSettings settings) {
        return new GhostDomainDefinition(radius, automatic, shape, touch, sight,
                exposureInterval, entityVision, teleport, effects, layered, settings, program, suppression, form);
    }

}
