package com.qidate.qisplan2.ghost.module;

import com.qidate.qisplan2.ghost.module.ability.GhostDomainShortcut;
import com.qidate.qisplan2.ghost.module.composition.GhostModuleComposition;
import com.qidate.qisplan2.ghost.module.composition.GhostCompositionView;
import com.qidate.qisplan2.ghost.module.event.GhostEvent;
import com.qidate.qisplan2.ghost.module.event.ModuleTickEvent;
import net.minecraft.resources.ResourceLocation;

import java.util.Set;

/** 只有主导鬼域订阅的规则能推进共享空间。每秒尝试一次，通过普通能力执行器逐层叠加。 */
record GhostAutomaticDomainRule(GhostModule module) implements GhostRule {
    public ResourceLocation getId() { return module.getId().withSuffix("/automatic_domain"); }
    public Set<Class<? extends GhostEvent>> eventTypes() { return Set.of(ModuleTickEvent.class); }
    public boolean unlocked(GhostRevival revival) { return module.unlockedDomainLayers(revival) > 0; }

    public boolean canTrigger(GhostRuleContext context, GhostEvent event) {
        var host = context.host();
        if (!GhostCompositionView.physical(host).autonomousDomains() || !host.allowsAutomaticAbilities()
                || host.controlsIntrinsicModules()) return false;
        var id = module.getId();
        var world = context.getModuleContext().world();
        if (world.gameTime() % 20 != 0 || !id.equals(GhostModuleComposition.dominantDomain(host,id).orElse(null))
                || !context.getModuleContext().environment().exposed()) return false;
        var space = world.domain();
        return !space.exists() || space.layer() < module.unlockedDomainLayers(context.getModuleContext().progress());
    }

    public void onTrigger(GhostRuleContext context, GhostEvent event) {
        var shortcut = context.getModuleContext().world().domain().exists()
                ? GhostDomainShortcut.STACK : GhostDomainShortcut.TOGGLE;
        for (var skill : GhostModuleComposition.abilities(context.host(),module)) {
            if (skill.domainShortcut() == shortcut) {
                context.tryExecuteAbility(skill.getId(),event);
                return;
            }
        }
    }
}
