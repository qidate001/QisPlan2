package com.qidate.qisplan2.command;

import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType;
import com.qidate.qisplan2.network.payload.TitleCardPayload;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

/** 共用根命令权限，控制台与命令方块也能向选择器指定的玩家播放题名。 */
final class TitleCardCommands {
    private TitleCardCommands() {}

    static void register(LiteralArgumentBuilder<CommandSourceStack> root) {
        root.then(Commands.literal("title")
                .then(Commands.argument("targets", EntityArgument.players())
                        .then(Commands.literal("clear").executes(ctx -> send(ctx, TitleCardPayload.CLEAR)))
                        .then(Commands.argument("text", StringArgumentType.greedyString())
                                .executes(ctx -> send(ctx, parse(StringArgumentType.getString(ctx, "text")))))));
    }

    // Brigadier 的普通未加引号字符串不接受中文。按首个空格切分，带空格的小标题可加引号。
    static TitleCardPayload parse(String text) throws CommandSyntaxException {
        var reader = new StringReader(text.strip());
        var invalid = new SimpleCommandExceptionType(Component.translatable("command.qisplan2.title.usage",
                TitleCardPayload.LABEL_LIMIT, TitleCardPayload.NAME_LIMIT));
        String label;
        if (reader.canRead() && reader.peek() == '"') {
            label = reader.readQuotedString();
        } else {
            while (reader.canRead() && !Character.isWhitespace(reader.peek())) reader.skip();
            label = reader.getRead();
        }
        if (!reader.canRead() || !Character.isWhitespace(reader.peek())) throw invalid.create();
        reader.skipWhitespace();
        boolean quoted = reader.canRead() && reader.peek() == '"';
        String name = quoted ? reader.readQuotedString() : reader.getRemaining();
        if (label.isBlank() || name.isBlank() || label.length() > TitleCardPayload.LABEL_LIMIT
                || name.length() > TitleCardPayload.NAME_LIMIT || (quoted && reader.canRead()))
            throw invalid.create();
        return new TitleCardPayload(label, name);
    }

    private static int send(CommandContext<CommandSourceStack> ctx, TitleCardPayload packet) throws CommandSyntaxException {
        var players = EntityArgument.getPlayers(ctx, "targets");
        for (var player : players) PacketDistributor.sendToPlayer(player, packet);
        String key = packet.name().isEmpty() ? "command.qisplan2.title.cleared" : "command.qisplan2.title.sent";
        ctx.getSource().sendSuccess(() -> Component.translatable(key, players.size()), false);
        return players.size();
    }
}
