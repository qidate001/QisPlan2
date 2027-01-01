package com.qidate.qisplan2.ghost.module;

import com.qidate.qisplan2.ghost.module.composition.GhostCompositionView;
import net.minecraft.resources.ResourceLocation;

/** 主导权只裁决身体动作。普通规则、能力、形态主体和驾驭身份分别结算。 */
public record GhostControl(Kind kind, ResourceLocation module, float grip) {
    public enum Kind { BODY, PLAYER, CONTAINER }

    public boolean moduleLed() { return module != null && grip >= 1; }

    public static ResourceLocation root(GhostModuleHost host, ResourceLocation id) {
        return host instanceof GhostCompositionView child ? child.rootId() : id;
    }

    public static GhostControl resolve(GhostModuleHost logical) {
        var host = GhostCompositionView.physical(logical);
        if (host!=logical) return host.control();
        var kind = host.hostKind();
        if (kind != Kind.BODY) return new GhostControl(kind,null,0);
        // 只比较根实例的实际强度。相等时保持存储顺序，沉睡、死机和压制仍由执行层拦截。
        ResourceLocation winner = null;
        double best = -1;
        var entries = host.getModules();
        // 单模块无需构造占位表或计算强度，多模块也只分配一次部位。
        if (entries.size()==1) {
            var id = entries.getFirst().id();
            return host.carriesModule(id) ? new GhostControl(kind,id,1) : new GhostControl(kind,null,0);
        }
        var accepted = host.bearing().accepted();
        for (var entry : entries) {
            var definition = GhostModuleRegistry.get(entry.id());
            if (definition == null || !accepted.contains(entry.id())) continue;
            double power = GhostHostProperties.actualStrength(host,definition,entry);
            if (power > best) {
                best = power;
                winner = entry.id();
            }
        }
        return new GhostControl(kind,winner,winner == null ? 0 : 1);
    }

    /** 玩家通过逐刻输入争夺控制，身体只接受主导实例及其组成发出的运动指令。 */
    public static float input(GhostModuleHost logical, ResourceLocation id) {
        var host = GhostCompositionView.physical(logical);
        return switch (host.hostKind()) {
            case BODY -> root(logical,id).equals(host.control().module()) ? 1 : 0;
            case PLAYER -> GhostRuleControl.grip(GhostRevival.of(logical,id));
            case CONTAINER -> 0;
        };
    }
}
