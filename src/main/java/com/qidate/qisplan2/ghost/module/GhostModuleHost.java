package com.qidate.qisplan2.ghost.module;

import com.qidate.qisplan2.ghost.module.host.GhostPersistentSuppression;

import com.qidate.qisplan2.ghost.bearing.HostComposition;
import com.qidate.qisplan2.ghost.bearing.GhostBearing;

import com.qidate.qisplan2.ghost.module.data.GhostModuleData;
import com.qidate.qisplan2.ghost.module.suppression.GhostSuppressionState;
import net.minecraft.resources.ResourceLocation;

import java.util.List;
import com.qidate.qisplan2.ghost.module.environment.GhostTargetState;
import com.qidate.qisplan2.ghost.module.host.GhostTargetStateAdapters;
import com.qidate.qisplan2.ghost.module.environment.GhostEnvironment;
import com.qidate.qisplan2.ghost.module.environment.GhostWorldAccess;
import com.qidate.qisplan2.ghost.module.host.GhostEnvironmentAdapters;
import com.qidate.qisplan2.ghost.module.host.GhostWorldAdapters;

/**
 * 可以承载厉鬼模块的宿主。
 *
 * 定义宿主读取模块数据的能力，以及宿主是否允许
 * 能力刺激修改模块的复苏值。
 *
 * 宿主能够保存模块数据，不代表它必须允许模块状态变化。
 */
public interface GhostModuleHost {

    /** 身体归属是稳定关系，当前主导者随强度、夺权和实际动作变化。 */
    default GhostControl.Kind hostKind() { return GhostControl.Kind.CONTAINER; }
    default GhostControl control() { return GhostControl.resolve(this); }

    /** 受控承载达到复苏上限时的物理释放策略；默认没有独立身体可破体。 */
    default void onControlLost(ResourceLocation module) {}

    /** 查询中间层已建立的持续压制状态；默认没有关系，模块不识别载体类型。 */
    default GhostSuppressionState suppression(ResourceLocation module) { return GhostModuleCombatState.attackSuppression(this, module).merge(GhostPersistentSuppression.environment(this,module))
            .merge(com.qidate.qisplan2.ghost.module.host.attachment.GhostAttachments.blockSuppression(this,module)); }

    /** 当前实例是否拥有规则调度权；融合组件沿用实际宿主的规则许可。 */
    default boolean allowsRules(){return true;}

    /** 只有真正的驭鬼承载关系可以豁免体内压制。附着于身体不代表驾驭。 */
    default boolean controlsIntrinsicModules() { return false; }

    /** 是否允许未显式启动的自主表现。 */
    default boolean allowsAutomaticAbilities() { return true; }

    /** 普通容器默认一个万能部位。玩家和厉鬼身体分别声明自身容量。 */
    default HostComposition composition() { return HostComposition.UNIVERSAL; }

    /** 按当前模块数据推导占位，移除后自然释放，无需维护第二份存档状态。 */
    default GhostBearing.Allocation bearing() { return GhostBearing.allocate(composition(), getModules()); }

    /** 是否真正承载此模块；旧存档中的冲突实例保留数据，但禁止规则和能力运行。 */
    default boolean carriesModule(ResourceLocation id) {
        var entries = getModules();
        if (entries.isEmpty()) return false;
        if (entries.size() == 1)
            return entries.getFirst().id().equals(id) && GhostBearing.acceptsSingle(composition(), id);
        return bearing().accepted().contains(id);
    }

    /** 安装前统一检查指定部位是否存在、是否有容量。 */
    default boolean canInstallModule(ResourceLocation id) {
        return GhostBearing.canInstall(composition(), getModules(), id);
    }


    /**
     * 获取宿主携带的全部厉鬼模块。
     */
    List<GhostModuleData.Entry> getModules();

    /** 为模块提供目标关联状态；新增载体可覆盖其存储实现。 */
    default GhostTargetState moduleTargetState(ResourceLocation id) {
        return GhostTargetStateAdapters.bind(this, id);
    }

    /** 载体解释暴露、消耗和效果输出；新增载体无需修改厉鬼定义。 */
    default GhostEnvironment moduleEnvironment(ResourceLocation id) {
        return GhostEnvironmentAdapters.bind(this, id);
    }

    /** 载体只提供世界操作端口，不把自身交给模块。 */
    default GhostWorldAccess moduleWorld(ResourceLocation id) {
        return GhostWorldAdapters.bind(this, id);
    }


    /**
     * 判断宿主是否携带指定模块。
     */
    default boolean hasModule(ResourceLocation moduleId) {
        return moduleEntry(moduleId) != null;
    }

    /** 当前已复苏部分的本质强度合计，用于承受外来压制。 */
    default double moduleEssence(ResourceLocation id) {
        var entry = moduleEntry(id);
        return entry == null ? 0 : entry.essence();
    }

    /** 查询当前不可变条目，不构造 Stream 或复制标签。 */
    default GhostModuleData.Entry moduleEntry(ResourceLocation id) {
        for (var entry : getModules()) if (entry.id().equals(id)) return entry;
        return null;
    }

    /**
     * 判断宿主是否允许能力刺激修改复苏值。
     *
     * 默认允许，以保持现有可变宿主的兼容性。
     * 不可变宿主必须覆盖此方法并返回 false。
     *
     * 此方法只约束能力刺激结算，不代表宿主必然参与
     * 自然复苏，也不代表宿主的其他模块属性可以修改。
     */
    default boolean allowsAbilityRevivalStimulation() {
        return true;
    }

    /** 宿主内部配平抵消的复苏增长比例，不参与战斗封技。 */
    default double revivalSuppression(ResourceLocation module) { return 0; }

    /** 普通能力可动用的强度比例。配平预算和自身抗性仍以分配前的强度计算。 */
    default double abilityStrengthFraction(ResourceLocation root) { return 1; }
}
