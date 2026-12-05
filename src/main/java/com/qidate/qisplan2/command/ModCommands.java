package com.qidate.qisplan2.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;

import com.qidate.qisplan2.QisPlan2;
import com.qidate.qisplan2.agent.AgentExecutor;
import com.qidate.qisplan2.agent.DeepSeekService;
import com.qidate.qisplan2.core.ModGameRules;
import com.qidate.qisplan2.core.QisConfig;

import com.qidate.qisplan2.worldgen.city.MortalCityCommands;
import com.qidate.qisplan2.worldgen.city.MortalCityReset;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;

import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

import java.util.concurrent.CompletableFuture;

@EventBusSubscriber(
        modid = QisPlan2.MODID
)
public final class ModCommands {

    private ModCommands() {
    }

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {

        CommandDispatcher<CommandSourceStack> dispatcher = event.getDispatcher();

        /*
         * ========================================================
         * /qisplan2
         * ========================================================
         */

        LiteralArgumentBuilder<CommandSourceStack> root =
                Commands.literal("qisplan2")
                        .requires(
                                source ->
                                        source.hasPermission(2)
                        );

        /*
         * 鬼相关命令
         */
        GhostCommands.register(root);

        /*
         * 世界 / 调试相关命令
         */
        WorldCommands.register(root);

        /*
         * 鬼画世界
         */
        MortalCityReset.register(root);
        MortalCityCommands.register(root);

        /*
         * 子父模块
         */
        GhostCompositionCommands.register(root);

        /*
         * 最终注册一次。
         */
        dispatcher.register(root);


        /*
         * ========================================================
         * /isay
         *
         * 独立保留。
         * ========================================================
         */

        dispatcher.register(
                Commands.literal("isay")
                        .then(
                                Commands.argument(
                                                "message",
                                                StringArgumentType.greedyString()
                                        )
                                        .executes(
                                                ModCommands::executeIsay
                                        )
                        )
        );
    }

    private static int executeIsay(
            CommandContext<CommandSourceStack> context
    ) {

        String message =
                StringArgumentType.getString(
                        context,
                        "message"
                );

        CommandSourceStack source =
                context.getSource();

        /*
         * 检查是否由玩家执行。
         */
        ServerPlayer player =
                source.getPlayer();

        if (player == null) {

            source.sendFailure(
                    Component.translatable(
                            "command.qisplan2.player_only"
                    )
            );

            return 0;
        }

        /*
         * 检查游戏规则。
         */
        if (!source.getLevel()
                .getGameRules()
                .getBoolean(
                        ModGameRules.ISAY_ENABLED
                )) {

            source.sendFailure(
                    Component.translatable(
                            "command.qisplan2.isay.disabled"
                    )
            );

            return 0;
        }

        /*
         * 检查 API Key。
         */
        String apiKey =
                QisConfig.CLIENT.API_KEY.get();

        String modelName =
                QisConfig.CLIENT.MODEL_NAME.get();

        if (apiKey == null
                || apiKey.isEmpty()) {

            source.sendFailure(
                    Component.translatable(
                            "command.qisplan2.isay.api_key_missing"
                    )
            );

            return 0;
        }

        source.sendSuccess(
                () -> Component.translatable(
                        "command.qisplan2.isay.thinking"
                ),
                false
        );

        /*
         * 异步请求 DeepSeek。
         */
        CompletableFuture<String> future =
                DeepSeekService.sendMessage(
                        message,
                        apiKey,
                        modelName,
                        DeepSeekService.PromptProfile.WISH_GHOST
                );

        future.thenAcceptAsync(
                reply ->
                        AgentExecutor.execute(
                                reply,
                                source
                        )
        ).exceptionally(
                throwable -> {

                    source.sendFailure(
                            Component.translatable(
                                    "command.qisplan2.isay.error",
                                    throwable.getMessage()
                            )
                    );

                    return null;
                }
        );

        return 1;
    }
}