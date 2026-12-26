package com.qidate.qisplan2.command;

import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.qidate.qisplan2.ghost.module.*;
import com.qidate.qisplan2.ghost.module.host.ModuleGhostDomains;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.*;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

import java.util.Set;
import java.util.TreeSet;

/** 四类宿主共用同一组操作，写入始终走宿主提供的修改接口。 */
final class GhostPropertyCommands {
    private GhostPropertyCommands() {}

    private enum Field { INTENSITY, REVIVAL, SLEEPING, DEADLOCKED, MERGE, REPLACE, SET, REMOVE, GET }

    static RequiredArgumentBuilder<CommandSourceStack, ResourceLocation> properties(GhostCommandTargets target) {
        var module = target.installed("module");
        module.then(Commands.literal("intensity").then(Commands.argument("value", DoubleArgumentType.doubleArg(0))
                .executes(ctx -> apply(ctx, target, Field.INTENSITY))));
        module.then(Commands.literal("revival").then(Commands.argument("value", DoubleArgumentType.doubleArg())
                .executes(ctx -> apply(ctx, target, Field.REVIVAL))));
        module.then(Commands.literal("sleeping").then(Commands.argument("value", BoolArgumentType.bool())
                .executes(ctx -> apply(ctx, target, Field.SLEEPING))));
        module.then(Commands.literal("deadlocked").then(Commands.argument("value", BoolArgumentType.bool())
                .executes(ctx -> apply(ctx, target, Field.DEADLOCKED))));
        return module.then(Commands.literal("custom")
                .then(Commands.literal("get").executes(ctx -> apply(ctx, target, Field.GET))
                        .then(path(target).executes(ctx -> apply(ctx, target, Field.GET))))
                .then(Commands.literal("set").then(path(target)
                        .then(Commands.argument("value", NbtTagArgument.nbtTag()).executes(ctx -> apply(ctx, target, Field.SET)))))
                .then(Commands.literal("remove").then(path(target).executes(ctx -> apply(ctx, target, Field.REMOVE))))
                .then(Commands.literal("merge").then(Commands.argument("data", CompoundTagArgument.compoundTag())
                        .executes(ctx -> apply(ctx, target, Field.MERGE))))
                .then(Commands.literal("replace").then(Commands.argument("data", CompoundTagArgument.compoundTag())
                        .executes(ctx -> apply(ctx, target, Field.REPLACE)))));
    }

    private static RequiredArgumentBuilder<CommandSourceStack, NbtPathArgument.NbtPath> path(GhostCommandTargets target) {
        return Commands.argument("path", NbtPathArgument.nbtPath()).suggests((ctx, builder) -> {
            var id = ResourceLocationArgument.getId(ctx, "module");
            var paths = new TreeSet<String>();
            try {
                for (var host : target.hosts(ctx)) {
                    if (paths.size() >= 256) break;
                    if (host instanceof GhostModuleCustomDataModifier data && host.hasModule(id))
                        suggestPaths(data.getModuleCustomData(id), "", paths, 0);
                }
            } catch (CommandSyntaxException unavailable) {
                return builder.buildFuture();
            }
            return SharedSuggestionProvider.suggest(paths, builder);
        });
    }

    private static void suggestPaths(Tag tag, String prefix, Set<String> paths, int depth) {
        if (depth >= 12 || paths.size() >= 256) return;
        if (tag instanceof CompoundTag compound) {
            for (String key : compound.getAllKeys()) {
                if (paths.size() >= 256) break;
                String part = key.matches("[a-zA-Z0-9_:+-]+") ? key : StringTag.quoteAndEscape(key);
                String name = prefix.isEmpty() ? part : prefix + "." + part;
                paths.add(name);
                suggestPaths(compound.get(key), name, paths, depth + 1);
            }
        } else if (tag instanceof ListTag list && !list.isEmpty()) {
            paths.add(prefix + "[]");
            for (int i = 0; i < Math.min(16, list.size()) && paths.size() < 256; i++) {
                String name = prefix + "[" + i + "]";
                paths.add(name);
                suggestPaths(list.get(i), name, paths, depth + 1);
            }
        }
    }

    private static int apply(CommandContext<CommandSourceStack> ctx, GhostCommandTargets target, Field field)
            throws CommandSyntaxException {
        var id = ResourceLocationArgument.getId(ctx, "module");
        var source = ctx.getSource();
        var hosts = target.hosts(ctx);
        int count = 0;
        for (var host : hosts) {
            if (!host.hasModule(id)) continue;
            if (field == Field.GET) {
                var entry = host.getModules().stream().filter(e -> e.id().equals(id)).findFirst().orElseThrow();
                var data = entry.customData();
                if (GhostCommandTargets.specified(ctx, "path")) {
                    var path = NbtPathArgument.getPath(ctx, "path");
                    if (path.countMatching(data) == 0) continue;
                    for (Tag value : path.get(data))
                        source.sendSuccess(() -> Component.literal(value.toString()), false);
                } else source.sendSuccess(() -> Component.literal(data.toString()), false);
                count++;
                continue;
            }
            if (modify(ctx, host, id, field)) {
                ModuleGhostDomains.sync(host, id);
                count++;
            }
        }
        if (count == 0) source.sendFailure(Component.translatable("command.qisplan2.module.property_failed", id.toString()));
        else if (field != Field.GET) {
            var message = Component.translatable("command.qisplan2.module.property_changed", id.toString(), count, hosts.size());
            source.sendSuccess(() -> message, true);
        }
        return count;
    }

    private static boolean modify(CommandContext<CommandSourceStack> ctx, GhostModuleHost host,
                                  ResourceLocation id, Field field) throws CommandSyntaxException {
        if (!(host instanceof GhostModuleDataModifier mutable)) return false;
        return switch (field) {
            case INTENSITY -> mutable.setIntensity(id, DoubleArgumentType.getDouble(ctx, "value"));
            case REVIVAL -> mutable.setRevival(id, Math.min(GhostRevival.maximum(id), DoubleArgumentType.getDouble(ctx, "value")));
            case SLEEPING -> mutable.setSleeping(id, BoolArgumentType.getBool(ctx, "value"));
            case DEADLOCKED -> mutable.setDeadlocked(id, BoolArgumentType.getBool(ctx, "value"));
            case SET, REMOVE, MERGE, REPLACE -> {
                if (!(host instanceof GhostModuleCustomDataModifier custom)) yield false;
                var data = custom.getModuleCustomData(id);
                switch (field) {
                    case MERGE -> data.merge(CompoundTagArgument.getCompoundTag(ctx, "data"));
                    case REPLACE -> data = CompoundTagArgument.getCompoundTag(ctx, "data").copy();
                    case SET -> {
                        if (NbtPathArgument.getPath(ctx, "path").set(data, NbtTagArgument.getNbtTag(ctx, "value")) == 0) yield false;
                    }
                    case REMOVE -> {
                        if (NbtPathArgument.getPath(ctx, "path").remove(data) == 0) yield false;
                    }
                }
                yield custom.setModuleCustomData(id, data);
            }
            case GET -> throw new IllegalStateException();
        };
    }
}
