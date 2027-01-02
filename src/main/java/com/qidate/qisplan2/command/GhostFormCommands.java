package com.qidate.qisplan2.command;

import com.mojang.brigadier.arguments.*;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.qidate.qisplan2.ghost.module.GhostModule;
import com.qidate.qisplan2.ghost.module.GhostModuleRegistry;
import com.qidate.qisplan2.ghost.module.form.GhostFormOverride;
import com.qidate.qisplan2.ghost.module.form.GhostShape;
import com.qidate.qisplan2.ghost.module.host.GhostBodies;
import net.minecraft.commands.*;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/** 模型来自注册声明，禁止直接向客户端传入任意文件路径。主模块和组成共用参数。 */
final class GhostFormCommands {
    private GhostFormCommands() {}

    private static boolean modeled(GhostModule module) {
        return module != null && module.form().shape() != GhostShape.DEFAULT;
    }

    static LiteralArgumentBuilder<CommandSourceStack> branch(GhostCommandTargets target) {
        var form = Commands.literal("form")
                .then(Commands.literal("get").executes(ctx -> edit(ctx,target,"get")))
                .then(Commands.literal("reset").executes(ctx -> edit(ctx,target,"reset")))
                .then(Commands.literal("set").then(Commands.argument("model", ResourceLocationArgument.id())
                        .suggests((ctx,builder) -> SharedSuggestionProvider.suggestResource(
                                GhostModuleRegistry.getAll().stream().filter(GhostFormCommands::modeled)
                                        .map(GhostModule::getId),builder))
                        .executes(ctx -> edit(ctx,target,"model"))));
        parameter(form,target,"active",BoolArgumentType.bool());
        parameter(form,target,"awake",IntegerArgumentType.integer(1,32));
        parameter(form,target,"mask",IntegerArgumentType.integer());
        parameter(form,target,"variant",StringArgumentType.word());
        return form;
    }

    private static <T> void parameter(LiteralArgumentBuilder<CommandSourceStack> form, GhostCommandTargets target,
                                      String key, ArgumentType<T> type) {
        form.then(Commands.literal(key)
                .then(Commands.literal("auto").executes(ctx -> edit(ctx,target,key)))
                .then(Commands.argument("value",type).executes(ctx -> edit(ctx,target,key))));
    }

    private static int edit(CommandContext<CommandSourceStack> ctx, GhostCommandTargets target, String key)
            throws CommandSyntaxException {
        var source = ctx.getSource();
        var id = ResourceLocationArgument.getId(ctx,"module");
        var hosts = target.hosts(ctx);
        int count = 0;
        for (var physical : hosts) {
            var selected = GhostPropertyCommands.resolve(ctx,physical,id);
            if (selected == null) continue;
            var options = GhostFormOverride.read(selected.moduleEntry(id));
            var model = GhostFormOverride.model(id,options);
            var definition = GhostModuleRegistry.get(model);
            if (definition == null) continue;
            if (key.equals("get")) {
                var form = definition.form();
                var message = Component.translatable("command.qisplan2.module.form_info", id.toString(),
                        model.toString(), form.physical().structure().name(), form.physical().handling().name(),
                        options.toString(), net.minecraft.network.chat.ComponentUtils.formatList(
                                GhostModuleRegistry.get(id).form().interactions().stream().map(a -> a.name()).distinct().toList(),
                                name -> Component.translatable("action.qisplan2." + name)));
                source.sendSuccess(() -> message, false);
                count++;
                continue;
            }
            if (key.equals("model")) {
                ResourceLocation requested = ResourceLocationArgument.getId(ctx,"model");
                if (!modeled(GhostModuleRegistry.get(requested))) continue;
                // 切模型时清掉上一套骨架的局部参数，保留第一次换形前的原壳。
                if (!requested.equals(model)) options.getAllKeys().removeIf(name -> !name.equals("original"));
                options.putString(key,requested.toString());
            } else if (key.equals("reset")) options = new net.minecraft.nbt.CompoundTag();
            else if (!GhostCommandTargets.specified(ctx,"value")) options.remove(key);
            else switch (key) {
                case "active" -> options.putBoolean(key,BoolArgumentType.getBool(ctx,"value"));
                case "awake", "mask" -> options.putInt(key,IntegerArgumentType.getInteger(ctx,"value"));
                case "variant" -> {
                    var value = StringArgumentType.getString(ctx,"value");
                    if (definition.form().shape().variant() == null || !value.matches("[a-z0-9_-]{1,48}")) continue;
                    options.putString(key,value);
                }
                default -> throw new IllegalStateException(key);
            }
            if (GhostBodies.editForm(physical,selected,id,options)) count++;
        }
        if (count == 0) source.sendFailure(Component.translatable("command.qisplan2.module.form_failed",id.toString()));
        else if (!key.equals("get")) {
            var message = Component.translatable("command.qisplan2.module.property_changed",id.toString(),count,hosts.size());
            source.sendSuccess(() -> message,true);
        }
        return count;
    }
}
