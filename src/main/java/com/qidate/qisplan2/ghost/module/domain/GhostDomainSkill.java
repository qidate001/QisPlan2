package com.qidate.qisplan2.ghost.module.domain;

import com.qidate.qisplan2.ghost.module.GhostMedium;
import com.qidate.qisplan2.ghost.module.ability.*;
import com.qidate.qisplan2.ghost.module.ability.flow.*;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** 共享鬼域只提供一套通用操作。能力 ID 跟随声明，名称、图标和执行逻辑共用。 */
public record GhostDomainSkill(ResourceLocation getId, GhostDomainShortcut domainShortcut) implements GhostAbility {
    public static List<GhostAbility> appendTo(List<GhostAbility> intrinsic, ResourceLocation module,
                                               GhostDomainDefinition domain) {
        if (domain == null || (!domain.teleport() && !domain.layered())) return List.copyOf(intrinsic);
        var result = new ArrayList<>(intrinsic);
        for (var shortcut : GhostDomainShortcut.values()) {
            if (shortcut == GhostDomainShortcut.TELEPORT ? domain.teleport() : domain.layered()) {
                result.add(new GhostDomainSkill(module.withSuffix("/" + key(shortcut)), shortcut));
            }
        }
        return List.copyOf(result);
    }

    private static String key(GhostDomainShortcut shortcut) {
        return shortcut.name().toLowerCase(Locale.ROOT);
    }

    /** 升降层使用面板的成对按钮，化虹走普通技能按钮。 */
    public String panelKey() {
        return switch (domainShortcut) {
            case TELEPORT, RAISE_TARGET, LOWER_TARGET -> null;
            default -> key(domainShortcut);
        };
    }

    @Override public String translationKey() { return "ability.qisplan2.domain." + key(domainShortcut); }

    @Override public ResourceLocation iconTexture() {
        String icon = switch (domainShortcut) {
            case TELEPORT -> "ender_pearl";
            case RAISE_TARGET, SELF_UP -> "feather";
            case LOWER_TARGET, SELF_DOWN -> "flint";
            case DOMAIN_UP -> "glowstone_dust";
            case DOMAIN_DOWN -> "redstone";
        };
        return ResourceLocation.withDefaultNamespace("textures/item/" + icon + ".png");
    }

    @Override public List<GhostMedium> media(GhostAbilityContext context) {
        return List.of(GhostMedium.of(getId, c -> c.getModuleContext().world().canToggleDomain()));
    }

    @Override public boolean canExecute(GhostAbilityContext context) {
        return context.getModuleContext().world().domain().exists();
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
            case TELEPORT -> domain.teleportToAim();
            case RAISE_TARGET -> target.changeDomainLayer(1);
            case LOWER_TARGET -> target.changeDomainLayer(-1);
            case SELF_UP -> domain.setOccupiedLayer(domain.occupiedLayer() + 1);
            case SELF_DOWN -> domain.setOccupiedLayer(domain.occupiedLayer() - 1);
            case DOMAIN_UP -> domain.setLayer(domain.layer() + 1);
            case DOMAIN_DOWN -> domain.setLayer(domain.layer() - 1);
        };
    }
}
