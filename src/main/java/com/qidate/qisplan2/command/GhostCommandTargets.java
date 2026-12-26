package com.qidate.qisplan2.command;

import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.qidate.qisplan2.core.ModTags;
import com.qidate.qisplan2.entity.ModularGhostEntity;
import com.qidate.qisplan2.ghost.module.GhostModuleHost;
import com.qidate.qisplan2.ghost.module.host.block.GhostBlockHosts;
import com.qidate.qisplan2.ghost.module.host.item.GhostItemModuleHost;
import com.qidate.qisplan2.ghost.module.host.player.PlayerGhostModuleHost;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

import java.util.Collection;
import java.util.List;
import java.util.TreeSet;

/** 补全和执行都按命令中已解析的目标查询。未指定玩家才回退至执行者。 */
enum GhostCommandTargets {
    SELF, PLAYER, ITEM, BLOCK, ENTITIES, ENTITY;

    static boolean specified(CommandContext<CommandSourceStack> context, String name) {
        return context.getNodes().stream().anyMatch(node -> node.getNode().getName().equals(name));
    }

    static Collection<ServerPlayer> players(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        return specified(context, "targets") ? EntityArgument.getPlayers(context, "targets")
                : List.of(context.getSource().getPlayerOrException());
    }

    List<? extends GhostModuleHost> hosts(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        var source = context.getSource();
        return switch (this) {
            case SELF -> List.of(new PlayerGhostModuleHost(source.getPlayerOrException()));
            case PLAYER -> players(context).stream().map(PlayerGhostModuleHost::new).toList();
            case ENTITIES -> EntityArgument.getEntities(context, "targets").stream()
                    .filter(ModularGhostEntity.class::isInstance).map(ModularGhostEntity.class::cast).toList();
            case ENTITY -> {
                var target = EntityArgument.getEntity(context, "target");
                if (target instanceof Player player) yield List.of(new PlayerGhostModuleHost(player));
                yield target instanceof GhostModuleHost host ? List.of(host) : List.of();
            }
            case BLOCK -> {
                var host = GhostBlockHosts.find(source.getLevel(), BlockPosArgument.getLoadedBlockPos(context, "pos"));
                yield host == null ? List.of() : List.of(host);
            }
            case ITEM -> {
                var player = specified(context, "holder") ? EntityArgument.getPlayer(context, "holder") : source.getPlayerOrException();
                var stack = player.getMainHandItem();
                yield stack.is(ModTags.Items.SUPERNATURAL_ITEMS) ? List.of(new GhostItemModuleHost(stack, player)) : List.of();
            }
        };
    }

    RequiredArgumentBuilder<CommandSourceStack, ResourceLocation> installed(String name) {
        return Commands.argument(name, ResourceLocationArgument.id()).suggests((context, builder) -> {
            var ids = new TreeSet<ResourceLocation>();
            try {
                for (var host : hosts(context))
                    for (var entry : host.getModules()) ids.add(entry.id());
            } catch (CommandSyntaxException unavailable) {
                // 补全时选择器可暂时为空，坐标也可能未加载。
                return builder.buildFuture();
            }
            return SharedSuggestionProvider.suggestResource(ids, builder);
        });
    }
}
