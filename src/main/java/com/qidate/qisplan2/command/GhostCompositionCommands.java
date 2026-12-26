package com.qidate.qisplan2.command;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.qidate.qisplan2.ghost.module.GhostModuleCustomDataModifier;
import com.qidate.qisplan2.ghost.module.GhostModuleDataModifier;
import com.qidate.qisplan2.ghost.module.GhostModuleHost;
import com.qidate.qisplan2.ghost.module.GhostModuleRegistry;
import com.qidate.qisplan2.ghost.module.composition.GhostModuleComponents;
import com.qidate.qisplan2.ghost.module.composition.GhostModuleComposition;
import com.qidate.qisplan2.ghost.module.host.player.PlayerGhostModuleHost;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

import static com.qidate.qisplan2.command.GhostCommandTargets.*;

/** 组合命令只要求宿主已经承载主模块。 */
public final class GhostCompositionCommands {
    private GhostCompositionCommands() {}

    public static void register(LiteralArgumentBuilder<CommandSourceStack> root) {
        root.then(Commands.literal("module")
                .then(Commands.literal("player").then(operations()
                        .then(Commands.argument("targets", EntityArgument.players()).then(actions(PLAYER)))
                        .then(actions(SELF))))
                .then(Commands.literal("item").then(operations()
                        .then(Commands.argument("holder", EntityArgument.player()).then(actions(ITEM)))
                        .then(actions(ITEM))))
                .then(Commands.literal("entity").then(operations()
                        .then(Commands.argument("target", EntityArgument.entity()).then(actions(ENTITY)))))
                .then(Commands.literal("block").then(operations()
                        .then(Commands.argument("pos", BlockPosArgument.blockPos()).then(actions(BLOCK))))));
    }

    private static LiteralArgumentBuilder<CommandSourceStack> operations() {
        return Commands.literal("composition").requires(source -> source.hasPermission(2));
    }

    private static RequiredArgumentBuilder<CommandSourceStack, ResourceLocation> actions(GhostCommandTargets targets) {
        return targets.installed("parent")
                .then(Commands.literal("fuse").then(Commands.argument("child", ResourceLocationArgument.id())
                        .suggests((context, builder) -> {
                            var parent = ResourceLocationArgument.getId(context, "parent");
                            return SharedSuggestionProvider.suggestResource(GhostModuleRegistry.ids().stream()
                                    .filter(id -> !id.equals(parent)), builder);
                        })
                        .executes(context -> run(context, targets, true))))
                .then(Commands.literal("property").then(GhostPropertyCommands.componentProperties(targets)))
                .then(Commands.literal("info").executes(context -> run(context, targets, false)));
    }

    private static int run(CommandContext<CommandSourceStack> context, GhostCommandTargets targets, boolean fuse)
            throws CommandSyntaxException {
        var source = context.getSource();
        var parent = ResourceLocationArgument.getId(context, "parent");
        var child = fuse ? ResourceLocationArgument.getId(context, "child") : null;
        if (parent.equals(child)) return failure(source, "same_module");
        if (fuse && GhostModuleRegistry.get(child) == null) return failure(source, "missing_child", child.toString());
        var hosts = targets.hosts(context);
        if (hosts.isEmpty()) return failure(source, "unsupported_host");
        int result = 0;
        for (var host : hosts) {
            if (hosts.size() > 1 && host instanceof PlayerGhostModuleHost player)
                source.sendSuccess(() -> player.player().getDisplayName(), false);
            if (!host.hasModule(parent)) failure(source, "missing_parent", parent.toString());
            else if (fuse) result += modify(source, host, parent, child);
            else {
                var children = GhostModuleComposition.components(host, parent);
                source.sendSuccess(() -> text("header", parent.toString(), children.size()), false);
                for (var component : children)
                    source.sendSuccess(() -> text("entry", component.componentId().toString(), component.entry().intensity()), false);
                result += children.size();
            }
        }
        return result;
    }

    private static int modify(CommandSourceStack source, GhostModuleHost host, ResourceLocation parent, ResourceLocation child) {
        if (!(host instanceof GhostModuleDataModifier && host instanceof GhostModuleCustomDataModifier))
            return failure(source, "immutable");
        if (!host.carriesModule(parent)) return failure(source, "unborne", parent.toString());
        boolean installed = host.hasModule(child);
        if (installed && !host.carriesModule(child)) return failure(source, "unborne", child.toString());
        boolean success = installed ? GhostModuleComponents.fuse(host, parent, child)
                : GhostModuleComponents.fuseDefinition(host, parent, child);
        if (!success) return failure(source, "failed");
        source.sendSuccess(() -> text("fused", parent.toString(), child.toString()), true);
        return 1;
    }

    private static int failure(CommandSourceStack source, String key, Object... args) {
        source.sendFailure(text(key, args));
        return 0;
    }

    private static Component text(String key, Object... args) {
        return Component.translatable("command.qisplan2.composition." + key, args);
    }
}
