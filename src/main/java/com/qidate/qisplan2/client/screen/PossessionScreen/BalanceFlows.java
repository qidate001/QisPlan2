package com.qidate.qisplan2.client.screen.PossessionScreen;

import com.qidate.qisplan2.ghost.possession.manager.BalancePlan;
import net.minecraft.resources.ResourceLocation;

import java.util.LinkedHashMap;
import java.util.Map;

/** 从结算快照生成目标的分色边框。同一来源的多条生效分配只占一段。 */
final class BalanceFlows {
    private BalanceFlows() {}

    static Map<ResourceLocation, Map<ResourceLocation,Double>> incoming(BalancePlan plan, BalancePlan.Result result) {
        Map<ResourceLocation, Map<ResourceLocation,Double>> byTarget = new LinkedHashMap<>();
        for (int i=0; i<plan.links().size(); i++) {
            var link=plan.links().get(i);
            double strength=result.shares().get(i).each();
            if (strength<=0) continue;
            if (!link.area()) {
                byTarget.computeIfAbsent(link.target(),k->new LinkedHashMap<>()).merge(link.source(),strength,Double::sum);
            } else {
                plan.cards().forEach((id, at)->{
                    if (link.includes(id,at))
                        byTarget.computeIfAbsent(id,k->new LinkedHashMap<>()).merge(link.source(),strength,Double::sum);
                });
            }
        }
        return byTarget;
    }
}
