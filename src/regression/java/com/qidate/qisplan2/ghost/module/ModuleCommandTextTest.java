package com.qidate.qisplan2.ghost.module;

import com.qidate.qisplan2.command.GhostCommands;
import com.qidate.qisplan2.command.GhostCompositionCommands;
import net.minecraft.commands.Commands;
import java.util.List;
import java.util.UUID;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;

/** 使用真实原版翻译组件重现命令 ID、UUID 参数引起的构造异常。 */
public final class ModuleCommandTextTest {
    /** 测试类无需实例化。 */
    private ModuleCommandTextTest() {}

    private static void propertyTree() {
        var root = Commands.literal("qisplan2");
        GhostCommands.register(root);
        GhostCompositionCommands.register(root);
        var module = root.build().getChild("module");
        for (String host : List.of("player", "item", "block", "entity")) {
            var node = module.getChild(host);
            if (node.getChild("revival") != null) throw new AssertionError("legacy revival " + host);
            String target = switch (host) {
                case "item" -> "holder";
                case "block" -> "pos";
                default -> "targets";
            };
            var composition = node.getChild("composition");
            var component = composition.getChild(host.equals("entity") ? "target" : target)
                    .getChild("parent").getChild("property").getChild("module");
            if (component.getChildren().size() != 3 || component.getChild("intensity") == null
                    || component.getChild("custom") == null || ((com.mojang.brigadier.tree.ArgumentCommandNode<?, ?>) component).getCustomSuggestions() == null)
                throw new AssertionError("component properties " + host);
            var property = node.getChild("property");
            var entry = property.getChild(target).getChild("module");
            if ((property.getChild("module") != null) != (host.equals("player") || host.equals("item")))
                throw new AssertionError("implicit targeting " + host);
            // 主模块与组成拥有相同的形态操作，模型补全必须挂在参数节点。
            for (var selected : List.of(entry,component)) {
                var form = selected.getChild("form");
                if (form == null || form.getChild("get").getCommand() == null || form.getChild("reset").getCommand() == null
                        || !(form.getChild("set").getChild("model") instanceof com.mojang.brigadier.tree.ArgumentCommandNode<?, ?> model)
                        || model.getCustomSuggestions() == null || model.getCommand() == null)
                    throw new AssertionError("form commands " + host);
                for (String key : List.of("active","awake","variant","mask"))
                    if (form.getChild(key).getChild("auto").getCommand() == null
                            || form.getChild(key).getChild("value").getCommand() == null)
                        throw new AssertionError("form parameter " + key);
            }
            for (String field : List.of("intensity", "revival", "sleeping", "deadlocked"))
                if (entry.getChild(field).getChild("value").getCommand() == null) throw new AssertionError(field);
            for (String op : List.of("get", "merge", "set", "replace", "remove"))
                if (entry.getChild("custom").getChild(op) == null) throw new AssertionError(op);
        }
        for (String op : List.of("add", "remove", "info", "composition"))
            if (module.getChild("item").getChild(op).getChild("holder") == null) throw new AssertionError(op);
    }

    /** 验证对象参数转换且嵌套译名仍保留为组件，避免服务端提前翻译。 */
    public static void run() {
        propertyTree();
        try {
            var method = GhostCommands.class.getDeclaredMethod("moduleText", String.class, Object[].class);
            method.setAccessible(true);
            var id = ResourceLocation.fromNamespaceAndPath("qisplan2", "calling_ghost");
            var uuid = UUID.randomUUID();
            var name = Component.translatable("module.qisplan2.calling_ghost");
            Object[] input = {name, id, uuid, 30, 0.5D, true, "text"};
            var result = (Component) method.invoke(null, "name", input);
            var contents = (TranslatableContents) result.getContents();
            var args = contents.getArgs();
            if (args[0] != name || !args[1].equals(id.toString()) || !args[2].equals(uuid.toString())
                    || !args[3].equals(30) || !args[4].equals(0.5D) || !args[5].equals(true)
                    || !args[6].equals("text") || input[1] != id
                    || !contents.getKey().equals("command.qisplan2.module.name"))
                throw new AssertionError("Module command translation arguments changed unexpectedly");
            System.out.println("Module command translation regression checks passed");
        } catch (ReflectiveOperationException failure) {
            throw new AssertionError("Module command text construction failed", failure);
        }
    }
}
