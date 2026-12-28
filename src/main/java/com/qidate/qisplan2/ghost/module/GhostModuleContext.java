package com.qidate.qisplan2.ghost.module;

import com.qidate.qisplan2.ghost.module.composition.GhostModuleComponents;
import com.qidate.qisplan2.ghost.module.composition.GhostCompositionView;

import com.qidate.qisplan2.ghost.module.host.GhostEnvironmentAdapters;
import com.qidate.qisplan2.ghost.module.form.GhostPower;
import com.qidate.qisplan2.ghost.curse.CurseManager;
import net.minecraft.nbt.Tag;

import com.qidate.qisplan2.ghost.module.ability.GhostAbilityParameters;
import com.qidate.qisplan2.ghost.module.ability.GhostAbilityDefinitions;
import com.qidate.qisplan2.ghost.module.ability.GhostDomainShortcut;
import com.qidate.qisplan2.ghost.module.ability.GhostAbilityExecutor;
import com.qidate.qisplan2.ghost.module.ability.GhostAbilityContext;
import com.qidate.qisplan2.ghost.module.event.GhostEvent;
import com.qidate.qisplan2.ghost.module.data.GhostModuleData;
import com.qidate.qisplan2.ghost.module.environment.GhostEnvironment;
import net.minecraft.nbt.CompoundTag;
import com.qidate.qisplan2.ghost.module.environment.GhostWorldAccess;
import net.minecraft.resources.ResourceLocation;

import java.util.Objects;
import com.qidate.qisplan2.ghost.module.environment.GhostTargetState;

/**
 * 单次模块执行的上下文。
 *
 * 保存当前模块的宿主与模块 ID。
 * 模块属性与专属数据均通过宿主接口访问，
 * 避免模块依赖具体宿主类型。
 */
public final class GhostModuleContext {
    private final GhostModuleHost host;
    private final boolean autonomous;
    private final ResourceLocation moduleId;

    public ResourceLocation moduleId() { return moduleId; }

    public GhostModuleContext(GhostModuleHost host,
            ResourceLocation moduleId) {
        this(host, moduleId, false);
    }

    /** 规则发出的物理请求必须经过身体控制仲裁，主动能力仍保留原行为。 */
    public GhostModuleContext(GhostModuleHost host, ResourceLocation moduleId, boolean autonomous) {
        this.autonomous = autonomous;
        this.host = host;
        this.moduleId = moduleId;
        Objects.requireNonNull(host, "host");
        Objects.requireNonNull(moduleId, "moduleId");

        if (!host.hasModule(moduleId)) {
            throw new IllegalArgumentException(
                    "Host does not contain module: " + moduleId
            );
        }
    }

    private GhostModuleContext stateContext() {
        return host instanceof GhostCompositionView view
                ? new GhostModuleContext(view.parent(),view.rootId()) : this;
    }

    /** 按当前宿主的可变性读取力量；不可变定义不创建消耗状态。 */
    public double remainingPower() {
        return host instanceof GhostModuleCustomDataModifier ? GhostPower.remaining(stateContext().getData()) : Double.POSITIVE_INFINITY;
    }
    /** 能力只提交消耗，不读取宿主身份；耗尽后的移除由存在运行时完成。 */
    public boolean spendPower(double amount) {
        if(!GhostPower.canSpend(this,amount))return false;
        double left=remainingPower();
        if(Double.isInfinite(left)||amount==0)return true;
        if(!(host instanceof GhostModuleDataModifier modifier))return false;
        var data=getCustomData();
        data.putDouble(GhostPower.KEY,Math.max(0,left-amount));
        if(!setCustomData(data))return false;
        if(left-amount<=1.0E-8)modifier.removeModule(moduleId);
        return true;
    }

    /**
     * 获取当前模块的目标关联状态接口。
     * 目标进度的存储位置由适配层决定，模块不识别自己的载体。
     */
    public GhostTargetState targetState() { return host.moduleTargetState(moduleId); }

    /** 发布观察到的语义事实，来源宿主由中间层补全。 */
    public void dispatchEvent(GhostEvent event) { GhostModuleRuntime.dispatch(host, event); }

    /** 自动对抗触发能力，遵守死机、沉睡和媒介限制，不伪装为玩家主动调用。 */
    public boolean reactAbility(ResourceLocation abilityId, GhostEvent event) {
        return GhostAbilityExecutor.tryExecuteWithResult(new GhostAbilityContext(host, moduleId,
                abilityId, GhostAbilityContext.Source.RULE, event));
    }

    /** 组成的使用规则也请求同一套共享鬼域技能。 */
    public boolean reactDomainToggle(GhostEvent event) {
        var root = host instanceof GhostCompositionView child ? child.parent() : host;
        var id = host instanceof GhostCompositionView child ? child.rootId() : moduleId;
        var module = GhostModuleRegistry.get(id);
        if (module == null) return false;
        var toggle = GhostAbilityDefinitions.abilities(root,module).stream()
                .filter(a -> a.domainShortcut() == GhostDomainShortcut.TOGGLE).findFirst().orElse(null);
        return toggle != null && new GhostModuleContext(root,id).reactAbility(toggle.getId(),event);
    }

    /** 延续模块已经启动的能力，允许内部私有能力，但不能成为网络释放入口。 */
    public boolean continueAbility(ResourceLocation abilityId, GhostEvent event) {
        return GhostAbilityExecutor.tryExecuteWithResult(
                new GhostAbilityContext(host, moduleId, abilityId,
                        GhostAbilityContext.Source.CONTINUATION, event));
    }

    /** 延续已有能力并携带可信目标参数，仍经过统一媒介和灵异裁决。 */
    public boolean continueAbility(ResourceLocation abilityId, GhostEvent event,
                                   GhostAbilityParameters parameters) {
        return GhostAbilityExecutor.tryExecuteWithResult(new GhostAbilityContext(host, moduleId, abilityId,
                GhostAbilityContext.Source.CONTINUATION, event, () -> {}, parameters));
    }

    /**
     * 让同一事实触发后续能力。自主行为在事件会话中裁决，不能借延续权限绕过沉睡。
     * 已获准的技能链无需唤醒规则，延迟到期仍由执行器重新校验媒介和灵异裁决。
     */
    public void respondTo(GhostEvent fact, ResourceLocation ability, java.util.function.Consumer<Runnable> schedule) {
        if (autonomous) {
            // 这是本次能力的私有事实。只投递给原实例，避免同一身体的其他组成重复响应。
            var entry = host.moduleEntry(moduleId);
            if (entry == null) return;
            var session = new com.qidate.qisplan2.ghost.module.influence.GhostInfluenceSession();
            try {
                GhostRuleRuntime.dispatchModule(host, entry, fact, session);
            } finally {
                session.resolveAndApply();
            }
            return;
        }
        Runnable task = GhostAbilityExecutor.prepareDeferred(new GhostAbilityContext(host, moduleId, ability,
                GhostAbilityContext.Source.CONTINUATION, fact));
        if (task != null) schedule.accept(task);
    }

    /** 获取当前模块的世界操作接口，不返回具体载体。 */
    public GhostWorldAccess world() {
        return autonomous ? com.qidate.qisplan2.ghost.module.host.GhostWorldAdapters.ruleWorld(host,moduleId)
                : host.moduleWorld(moduleId);
    }

    /**
     * 获取当前模块绑定的环境接口，统一查询暴露状态、燃烧压力和效果输出。
     */
    public GhostEnvironment environment() { return host.moduleEnvironment(moduleId); }

    /** 只查询本模块实例是否仍存在；用于耗尽或移除后的收尾，不暴露宿主类型。 */
    public boolean exists() { return host.hasModule(moduleId); }

    /**
     * 获取当前模块的实时数据。
     */
    public GhostModuleData.Entry getData() {
        var entry = host.moduleEntry(moduleId);
        if (entry == null) throw new IllegalStateException("Module data disappeared: " + moduleId);
        return entry;
    }

    /**
     * 获取可由 setIntensity 写回的持久基数，不含复苏数量与临时叠加。
     */
    public double intensity() {
        return getData().intensity();
    }

    /** 按当前驾驭关系和复苏进度折算的实际强度。 */
    public double effectiveIntensity() { return GhostModuleHosts.strength(host, moduleId); }

    /**
     * 读取模块当前的复苏值，数值以模块实例保存的数据为准。
     */
    public GhostRevival progress() { return GhostRevival.of(host, moduleId); }

    public double revival() {
        return getData().revival();
    }

    /**
     * 修改当前模块的灵异强度。
     *
     * 只有支持修改数据的宿主才能执行修改。
     */
    public boolean setIntensity(double value) {
        return getModifier().setIntensity(moduleId, value);
    }

    /**
     * 修改当前模块的复苏值。
     */
    public boolean setRevival(double value) {
        return getModifier().setRevival(moduleId, value);
    }

    /**
     * 增加当前模块的复苏值。
     *
     * 允许从负值恢复，封顶于主实例的复苏上限。
     *
     * @param amount 增加量
     * @return 是否成功提交复苏值
     */
    public boolean addRevival(double amount) {
        if (!Double.isFinite(amount) || amount < 0.0D) {
            throw new IllegalArgumentException(
                    "Revival amount must be finite and non-negative"
            );
        }

        if (host instanceof GhostCompositionView)
            return exists() && stateContext().addRevival(amount);
        GhostModule module = GhostModuleRegistry.get(moduleId);

        if (module == null || !host.hasModule(moduleId)) {
            return false;
        }

        double maxRevival = module.getMaxRevival();

        if (!Double.isFinite(maxRevival) || maxRevival < 0.0D) {
            throw new IllegalStateException(
                    "Invalid maximum revival for module: " + moduleId
            );
        }

        // 死机时跳过刺激，也不消耗主实例的复苏缓冲。
        var entry = getData();
        if (entry.deadlocked() || amount == 0 || entry.revival() >= maxRevival) return false;
        amount *= 1 - Math.clamp(host.revivalSuppression(moduleId), 0, 1);
        var body = GhostEnvironmentAdapters.bearer(host);
        if (body != null) amount *= CurseManager.revivalMultiplier(body);
        // 所有载体共享复苏缓冲；百分比储备按当前模块的复苏上限换算。
        if (host instanceof GhostModuleCustomDataModifier modifier && maxRevival > 0 && amount > 0) {
            double reserve = Math.clamp(entry.customDataKeys(GhostModuleOperations.REVIVAL_RESERVE).getDouble(GhostModuleOperations.REVIVAL_RESERVE), 0, 100);
            double consumed = Math.min(reserve, amount * 100 / maxRevival);
            if (consumed > 0) {
                var custom = modifier.getModuleCustomData(moduleId);
                custom.putDouble(GhostModuleOperations.REVIVAL_RESERVE, reserve - consumed);
                modifier.setModuleCustomData(moduleId, custom);
                amount = Math.max(0, amount - consumed * maxRevival / 100);
            }
        }
        double currentRevival = entry.revival();

        double newRevival = Math.min(
                maxRevival,
                currentRevival + amount
        );

        // 避免逐秒累加后的浮点误差使恰好到达的整点解锁晚一秒。
        double nearest = Math.rint(newRevival);
        if (Math.abs(newRevival - nearest) < 1e-10) newRevival = nearest;
        return newRevival > currentRevival && setRevival(maxRevival - newRevival < 1e-10 ? maxRevival : newRevival);
    }

    /**
     * 获取当前模块的专属数据副本。
     */
    public CompoundTag getCustomData() {
        return getCustomDataModifier().getModuleCustomData(moduleId);
    }

    /**
     * 替换当前模块的全部专属数据。
     */
    public boolean setCustomData(CompoundTag customData) {
        Objects.requireNonNull(customData, "customData");

        var next=customData.copy();
        var current=getCustomDataModifier().getModuleCustomData(moduleId);
        String components=GhostModuleComponents.DATA;
        if(current.contains(components))next.put(components,current.get(components).copy());else next.remove(components);
        String children=GhostModuleComponents.KEY;
        if(current.contains(children))next.put(children,current.get(children).copy());else next.remove(children);
        return getCustomDataModifier().setModuleCustomData(moduleId,next);
    }

    /**
     * 读取字符串。
     */
    public String getCustomString(String key, String defaultValue) {
        Objects.requireNonNull(key, "key");

        CompoundTag data = getCustomData();

        return data.contains(key, Tag.TAG_STRING)
                ? data.getString(key)
                : defaultValue;
    }

    /**
     * 写入字符串。
     */
    public boolean setCustomString(String key, String value) {
        Objects.requireNonNull(key, "key");
        Objects.requireNonNull(value, "value");

        CompoundTag data = getCustomData();
        data.putString(key, value);

        return setCustomData(data);
    }

    /**
     * 读取数值。
     */
    public double getCustomDouble(String key, double defaultValue) {
        Objects.requireNonNull(key, "key");

        CompoundTag data = getCustomData();

        return data.contains(key, Tag.TAG_DOUBLE)
                ? data.getDouble(key)
                : defaultValue;
    }

    /**
     * 写入数值。
     */
    public boolean setCustomDouble(String key, double value) {
        Objects.requireNonNull(key, "key");

        if (!Double.isFinite(value)) {
            throw new IllegalArgumentException(
                    "Custom data value must be finite: " + value
            );
        }

        CompoundTag data = getCustomData();
        data.putDouble(key, value);

        return setCustomData(data);
    }

    /**
     * 读取布尔值。
     */
    public boolean getCustomBoolean(String key, boolean defaultValue) {
        Objects.requireNonNull(key, "key");

        CompoundTag data = getCustomData();

        return data.contains(key, Tag.TAG_BYTE)
                ? data.getBoolean(key)
                : defaultValue;
    }

    /**
     * 写入布尔值。
     */
    public boolean setCustomBoolean(String key, boolean value) {
        Objects.requireNonNull(key, "key");

        CompoundTag data = getCustomData();
        data.putBoolean(key, value);

        return setCustomData(data);
    }

    /**
     * 删除指定专属字段。
     */
    public boolean removeCustomData(String key) {
        Objects.requireNonNull(key, "key");

        CompoundTag data = getCustomData();

        if (!data.contains(key)) {
            return false;
        }

        data.remove(key);

        return setCustomData(data);
    }

    /**
     * 取得模块通用数据修改接口。
     * 载体不支持修改时抛出异常，避免静默丢弃状态变更。
     */
    private GhostModuleDataModifier getModifier() {
        if (host instanceof GhostModuleDataModifier modifier) {
            return modifier;
        }

        throw new IllegalStateException(
                "Host does not support module data modification: " + moduleId
        );
    }

    /**
     * 取得模块专属数据修改接口。
     * 载体不支持 customData 写入时抛出异常。
     */
    private GhostModuleCustomDataModifier getCustomDataModifier() {
        if (host instanceof GhostModuleCustomDataModifier modifier) {
            return modifier;
        }

        throw new IllegalStateException(
                "Host does not support module custom data: " + moduleId
        );
    }
}
