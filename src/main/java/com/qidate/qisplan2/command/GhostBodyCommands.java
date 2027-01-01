package com.qidate.qisplan2.command;

import com.mojang.brigadier.builder.ArgumentBuilder;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType;
import com.qidate.qisplan2.entity.ModularGhostEntity;
import com.qidate.qisplan2.ghost.module.GhostModuleHost;
import com.qidate.qisplan2.ghost.module.host.GhostBodies;
import com.qidate.qisplan2.ghost.module.host.GhostBodies.Medium;
import com.qidate.qisplan2.ghost.module.host.block.GhostBlockHosts;
import com.qidate.qisplan2.ghost.module.host.item.GhostItemModuleHost;
import com.qidate.qisplan2.ghost.module.host.player.PlayerGhostModuleHost;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import java.util.Locale;

/** 显式指定来源，允许控制台、命令方块及单目标选择器。只转换身体，绝不转换持有者。 */
final class GhostBodyCommands {
    private static final String KEY = "command.qisplan2.body.";
    private static final SimpleCommandExceptionType INVALID = new SimpleCommandExceptionType(Component.translatable(KEY+"invalid"));
    private GhostBodyCommands() {}

    static void register(LiteralArgumentBuilder<CommandSourceStack> root) {
        root.then(Commands.literal("body")
                .then(Commands.literal("item").then(actions(Commands.argument("holder",EntityArgument.player()),ctx -> {
                    var player = EntityArgument.getPlayer(ctx,"holder");
                    return new GhostItemModuleHost(player.getMainHandItem(),player);
                })))
                .then(Commands.literal("block").then(actions(Commands.argument("source",BlockPosArgument.blockPos()),
                        ctx -> GhostBlockHosts.find(ctx.getSource().getLevel(),BlockPosArgument.getLoadedBlockPos(ctx,"source")))))
                .then(Commands.literal("entity").then(actions(Commands.argument("target",EntityArgument.entity()),ctx ->
                        switch (EntityArgument.getEntity(ctx,"target")) {
                            case ModularGhostEntity ghost -> ghost;
                            case ItemEntity item -> new GhostItemModuleHost(item.getItem(),item);
                            case ServerPlayer player -> new PlayerGhostModuleHost(player);
                            default -> null;
                        }))));
    }

    @FunctionalInterface private interface Source {
        GhostModuleHost read(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException;
    }

    private static ArgumentBuilder<CommandSourceStack,?> actions(ArgumentBuilder<CommandSourceStack,?> arg, Source source) {
        arg.then(Commands.literal("info").executes(ctx -> {
            var host = source.read(ctx);
            if (host == null) throw INVALID.create();
            var control = host.control();
            var lead = control.module()==null ? "-" : control.module().toString();
            var kind = Component.translatable(KEY+control.kind().name().toLowerCase(Locale.ROOT));
            ctx.getSource().sendSuccess(() -> Component.translatable(KEY+"info",kind,host.getModules().size(),
                    lead,Math.round(100*control.grip())),false);
            return 1;
        }));
        var to = Commands.literal("to");
        for (var medium : Medium.values()) {
            var mode = Commands.literal(medium.name().toLowerCase(Locale.ROOT));
            if (medium!=Medium.BLOCK)
                mode.executes(ctx -> change(ctx,source,medium,null,Direction.NORTH));
            var pos = Commands.argument("destination",BlockPosArgument.blockPos())
                    .executes(ctx -> change(ctx,source,medium,BlockPosArgument.getLoadedBlockPos(ctx,"destination"),Direction.NORTH));
            if (medium!=Medium.ITEM) for (var facing : Direction.Plane.HORIZONTAL)
                pos.then(Commands.literal(facing.getName()).executes(ctx -> change(ctx,source,medium,
                        BlockPosArgument.getLoadedBlockPos(ctx,"destination"),facing)));
            to.then(mode.then(pos));
        }
        return arg.then(to);
    }

    private static int change(CommandContext<CommandSourceStack> ctx,Source source,Medium target,BlockPos pos,Direction facing)
            throws CommandSyntaxException {
        var host = source.read(ctx);
        if (GhostBodies.medium(host)==null) throw INVALID.create();
        if (pos!=null && com.qidate.qisplan2.ghost.module.host.ModuleGhostDomains.level(host)!=ctx.getSource().getLevel())
            throw INVALID.create();
        if (!GhostBodies.convert(host,target,pos,facing))
            throw new SimpleCommandExceptionType(Component.translatable(KEY+"failed")).create();
        ctx.getSource().sendSuccess(() -> Component.translatable(KEY+"changed",target.name().toLowerCase(Locale.ROOT)),true);
        return 1;
    }
}
