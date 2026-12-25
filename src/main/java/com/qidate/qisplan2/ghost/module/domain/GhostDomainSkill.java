package com.qidate.qisplan2.ghost.module.domain;
import com.qidate.qisplan2.ghost.module.GhostRevival;

import com.qidate.qisplan2.ghost.module.GhostMedium;
import com.qidate.qisplan2.ghost.module.GhostModule;
import com.qidate.qisplan2.ghost.module.ability.*;
import com.qidate.qisplan2.ghost.module.ability.flow.*;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** 共享鬼域只提供一套通用操作。能力 ID 跟随声明，名称、图标和执行逻辑共用。 */
public record GhostDomainSkill(ResourceLocation getId, GhostDomainShortcut domainShortcut, int minimumOpenTicks,
                               GhostStrengthEstimate strengthEstimate, GhostModule owner) implements GhostAbility {
    @Override public boolean unlocked(GhostRevival revival) { return owner.unlockedDomainLayers(revival) > 0; }
    public static List<GhostAbility> appendTo(List<GhostAbility> intrinsic, GhostModule module,
                                               GhostDomainDefinition domain) {
        if (domain == null) return List.copyOf(intrinsic);
        var result = new ArrayList<>(intrinsic);
        for (var shortcut : GhostDomainShortcut.values()) {
            boolean enabled = switch (shortcut) {
                case TOGGLE -> true;
                case TELEPORT -> domain.teleport();
                default -> domain.layered();
            };
            if (!enabled) continue;
            var id = shortcut == GhostDomainShortcut.TOGGLE ? module.domainToggleId()
                    : module.getId().withSuffix("/" + key(shortcut));
            result.add(new GhostDomainSkill(id, shortcut, module.minimumDomainOpenTicks(), module.domainEstimate(shortcut), module));
        }
        return List.copyOf(result);
    }

    private static String key(GhostDomainShortcut shortcut) {
        return shortcut.name().toLowerCase(Locale.ROOT);
    }

    /** 叠加与解除叠加使用面板的成对按钮，化虹走普通技能按钮。 */
    public String panelKey() {
        return switch (domainShortcut) {
            case TELEPORT, RAISE_TARGET, LOWER_TARGET -> null;
            default -> key(domainShortcut);
        };
    }

    @Override public String translationKey() { return "ability.qisplan2.domain." + key(domainShortcut); }

    @Override public ResourceLocation iconTexture() {
        String icon = switch (domainShortcut) {
            case TOGGLE -> "ender_eye";
            case TELEPORT -> "ender_pearl";
            case RAISE_TARGET, SELF_UP -> "feather";
            case LOWER_TARGET, SELF_DOWN -> "flint";
            case STACK -> "glowstone_dust";
            case UNSTACK -> "redstone";
        };
        return ResourceLocation.withDefaultNamespace("textures/item/" + icon + ".png");
    }

    @Override public List<GhostMedium> media(GhostAbilityContext context) {
        return List.of(GhostMedium.of(getId, c -> c.getModuleContext().world().canToggleDomain()));
    }

    @Override public boolean domainBound() { return domainShortcut != GhostDomainShortcut.TOGGLE; }

    @Override public boolean canExecute(GhostAbilityContext context) {
        var module = context.getModuleContext();
        var world = module.world();
        if (domainShortcut == GhostDomainShortcut.STACK)
            return world.domain().exists() && world.domain().layer() < owner.unlockedDomainLayers(module.progress());
        if (domainShortcut == GhostDomainShortcut.UNSTACK)
            return world.domain().exists() && world.domain().layer() > 1;
        if (domainShortcut != GhostDomainShortcut.TOGGLE) return world.domain().exists();
        return minimumOpenTicks <= 0 || !world.domain().exists()
                || world.gameTime() - module.getCustomData().getLong("domainOpenedAt") >= minimumOpenTicks;
    }

    @Override public GhostAbilityBehavior<GhostAbilityContext> behavior() { return GhostAbilityBehavior.instant(); }

    @Override public List<GhostEffectTarget> targets(GhostAbilityContext context) {
        var world = context.getModuleContext().world();
        return switch (domainShortcut) {
            case RAISE_TARGET, LOWER_TARGET -> GhostAbilityTargets.one(world.effectTarget(world.aimedTarget(64)));
            default -> List.of(GhostAbilityFlow.LOCAL);
        };
    }

    @Override public boolean result(GhostAbilityContext context, GhostEffectTarget target, double intensity) {
        var domain = context.getModuleContext().world().domain();
        return switch (domainShortcut) {
            case TOGGLE -> {
                var module = context.getModuleContext();
                if (!module.world().toggleDomain()) yield false;
                if (minimumOpenTicks > 0 && domain.exists()) {
                    var data = module.getCustomData();
                    data.putLong("domainOpenedAt", module.world().gameTime());
                    module.setCustomData(data);
                }
                yield true;
            }
            case TELEPORT -> domain.teleportToAim();
            case RAISE_TARGET -> target.changeDomainLayer(1,intensity);
            case LOWER_TARGET -> target.changeDomainLayer(-1,intensity);
            case SELF_UP -> domain.setOccupiedLayer(domain.occupiedLayer() + 1);
            case SELF_DOWN -> domain.setOccupiedLayer(domain.occupiedLayer() - 1);
            case STACK -> domain.setLayer(domain.layer() + 1);
            case UNSTACK -> domain.setLayer(domain.layer() - 1);
        };
    }
}
