package com.qidate.qisplan2.ghost.module;

import com.qidate.qisplan2.ghost.module.data.GhostModuleData;
import com.qidate.qisplan2.ghost.module.event.GhostEvent;
import com.qidate.qisplan2.ghost.module.influence.GhostInfluenceSession;
import net.minecraft.resources.ResourceLocation;

import java.util.List;
import net.minecraft.nbt.CompoundTag;
import com.qidate.qisplan2.ghost.module.environment.GhostWorldAccess;
import com.qidate.qisplan2.ghost.module.environment.GhostEnvironment;

/**
 * 灵异规则运行时。
 *
 * 负责执行指定模块在当前事件中符合条件的规则。
 *
 * 职责范围：
 * 1. 检查模块是否允许执行规则。
 * 2. 查询当前事件已订阅的规则。
 * 3. 检查事件事实与触发条件。
 * 4. 执行满足条件的规则，并将共享的影响会话传递给规则上下文。
 *
 * 本类不负责完整事件分发，不创建或裁决灵异影响会话，
 * 也不负责遍历宿主的全部模块。
 *
 * 完整事件分发由 GhostModuleRuntime 负责。
 */
public final class GhostRuleRuntime {

    /** 为当前实例和规则构建服务端口；实现细节只留在框架，不传给模块。 */
    public static GhostRuleServices services(GhostModuleHost host, ResourceLocation moduleId, ResourceLocation ruleId) {
        var context = new GhostModuleContext(host, moduleId, true);
        return new GhostRuleServices() {
            public GhostWorldAccess world() { return context.world(); }
            public GhostEnvironment environment() { return context.environment(); }
            public CompoundTag state() {
                return context.getData().customData().getCompound("ruleStates").getCompound(ruleId.toString()).copy();
            }
            public boolean saveState(CompoundTag state) {
                var data=context.getData().customData();
                var states=data.getCompound("ruleStates");
                states.put(ruleId.toString(),state.copy());data.put("ruleStates",states);
                return context.setCustomData(data);
            }
        };
    }

    private GhostRuleRuntime() {
    }

    /**
     * 执行指定模块在当前事件中符合条件的规则。
     *
     * 只负责规则筛选与执行，不负责创建会话或裁决影响。
     *
     * @param host 模块宿主
     * @param entry 当前模块的数据条目
     * @param event 当前事件
     * @param session 当前事件共享的灵异影响会话
     */
    public static void dispatchModule(
            GhostModuleHost host,
            GhostModuleData.Entry entry,
            GhostEvent event,
            GhostInfluenceSession session
    ) {
        if (host == null || entry == null
                || event == null || session == null) {
            return;
        }

        dispatchSubscribed(host,entry,event,session,GhostEventSubscriptions.rules(entry.id(),event.getClass()));
    }

    /** 只执行订阅计划中的规则；不再请求模块全部规则或逐条检查事件类型。 */
    static void dispatchSubscribed(GhostModuleHost host,GhostModuleData.Entry entry,GhostEvent event,
            GhostInfluenceSession session,List<GhostRule> rules) {
        if (rules.isEmpty() || entry.manualSleeping() || entry.deadlocked() || !host.allowsRules()) return;
        boolean observingSleep = entry.dormant() && host.carriesModule(entry.id());
        if (!observingSleep && !canRunRules(host, entry.id())) {
            return;
        }

        for (GhostRule rule : rules) {
            if (!host.hasModule(entry.id()) || !observingSleep && !canRunRules(host, entry.id())) {
                break;
            }

            var revival = GhostRevival.of(host, entry.id());
            if (!rule.matches(event) || !observingSleep && (!revival.allows(host,entry.id()) || !rule.unlocked(revival))) {
                continue;
            }

            GhostRuleContext context =
                    new GhostRuleContext(
                            host,
                            entry.id(),
                            rule.getId(),
                            session
                    );

            if (observingSleep) {
                if (rule.disturbedWhileSleeping(context, event)) {
                    GhostModuleCombatState.disturbed(host, entry.id());
                    break;
                }
                continue;
            }
            if (!rule.canTrigger(context, event)) continue;

            // canTrigger 也可能改变模块状态。
            if (!host.hasModule(entry.id()) || !canRunRules(host, entry.id())) break;
            revival = GhostRevival.of(host,entry.id());
            if (revival.allows(host,entry.id()) && rule.unlocked(revival)) {
                rule.onTrigger(context, event);
                com.qidate.qisplan2.ghost.module.host.player.GhostRuntimeMonitor.observeRule(host,entry.id(),rule.getId());
            }
        }
    }

    /**
     * 检查模块是否存在，且没有沉睡或死机。
     */
    private static boolean canRunRules(
            GhostModuleHost host,
            ResourceLocation moduleId
    ) {
        if (!host.carriesModule(moduleId) || !host.suppression(moduleId).canRunRules()
                || !GhostRuleControl.active(host, moduleId)) {
            return false;
        }

        for (GhostModuleData.Entry currentEntry : host.getModules()) {
            if (currentEntry.id().equals(moduleId)) {
                return GhostModuleCombatState.available(currentEntry);
            }
        }

        return false;
    }
}