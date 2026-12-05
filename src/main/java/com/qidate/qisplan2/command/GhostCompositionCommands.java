package com.qidate.qisplan2.command;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.qidate.qisplan2.core.ModTags;
import com.qidate.qisplan2.ghost.module.*;
import com.qidate.qisplan2.ghost.module.composition.*;
import com.qidate.qisplan2.ghost.module.host.item.GhostItemModuleHost;
import com.qidate.qisplan2.ghost.module.host.player.PlayerGhostModuleHost;
import net.minecraft.commands.*;
import net.minecraft.commands.arguments.*;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;

/** 实验性组合入口。只操作同一宿主已有实例，不创建免费的新子模块。 */
public final class GhostCompositionCommands {
    private GhostCompositionCommands(){}
    /** 物品、玩家和实体复用同一操作，不增加玩家专属融合系统。 */
    public static void register(LiteralArgumentBuilder<CommandSourceStack> root){
        var module=Commands.literal("module");
        module.then(Commands.literal("player").then(operations("self")));
        module.then(Commands.literal("item").then(operations("item")));
        module.then(Commands.literal("entity").then(Commands.literal("composition").requires(s->s.hasPermission(2))
            .then(Commands.argument("target",EntityArgument.entity()).then(actions("entity")))));
        root.then(module);
    }
    /** 为指定宿主类别创建权限受控的组合命令节点。 */
    private static LiteralArgumentBuilder<CommandSourceStack> operations(String kind){
        return Commands.literal("composition").requires(s->s.hasPermission(2)).then(actions(kind));
    }
    /** 统一的父模块参数下提供 fuse、detach、info，UUID 可从 info 复制。 */
    private static RequiredArgumentBuilder<CommandSourceStack,ResourceLocation> actions(String kind){
        return Commands.argument("parent",ResourceLocationArgument.id()).suggests((c,b)->{for(var m:GhostModuleRegistry.getAll())b.suggest(m.getId().toString());return b.buildFuture();})
            .then(Commands.literal("fuse").then(Commands.argument("child",ResourceLocationArgument.id()).suggests((c,b)->{for(var m:GhostModuleRegistry.getAll())b.suggest(m.getId().toString());return b.buildFuture();})
                .executes(c->modify(c,kind,true))))
            .then(Commands.literal("detach").then(Commands.argument("instance",UuidArgument.uuid()).executes(c->modify(c,kind,false))))
            .then(Commands.literal("info").executes(c->info(c,kind)));
    }
    /** 命令边界选择真实宿主，模块定义不会接收或判断此类别。 */
    private static GhostModuleHost host(CommandContext<CommandSourceStack> c,String kind)throws CommandSyntaxException{
        if(kind.equals("entity")){var target=EntityArgument.getEntity(c,"target");return target instanceof Player player?new PlayerGhostModuleHost(player):target instanceof GhostModuleHost host?host:null;}
        var player=c.getSource().getPlayerOrException();
        if(kind.equals("self"))return new PlayerGhostModuleHost(player);
        return player.getMainHandItem().is(ModTags.Items.SUPERNATURAL_ITEMS)?new GhostItemModuleHost(player.getMainHandItem(),player):null;
    }
    /** 执行同一宿主内的实例转移；仅报告实际成功写入的操作。 */
    private static int modify(CommandContext<CommandSourceStack> c,String kind,boolean fuse)throws CommandSyntaxException{
        var host=host(c,kind);var parent=ResourceLocationArgument.getId(c,"parent");
        if(host==null)return failure(c,"unsupported_host");
        if(!host.hasModule(parent))return failure(c,"missing_parent",parent.toString());
        if(fuse){
            var child=ResourceLocationArgument.getId(c,"child");
            if(parent.equals(child))return failure(c,"same_module");
            if(!host.hasModule(child))return failure(c,"missing_child",child.toString());
            if(!host.carriesModule(parent))return failure(c,"unborne",parent.toString());
            if(!host.carriesModule(child))return failure(c,"unborne",child.toString());
        }
        boolean ok=fuse?GhostModuleChildren.fuse(host,parent,ResourceLocationArgument.getId(c,"child"))
            :GhostModuleChildren.detach(host,parent,UuidArgument.getUuid(c,"instance"));
        if(ok)c.getSource().sendSuccess(()->text(fuse?"fused":"detached",parent.toString()),true);
        else c.getSource().sendFailure(text("failed"));return ok?1:0;
    }
    /** 列出整个子树以及可用于拆分的实例身份。 */
    private static int info(CommandContext<CommandSourceStack> c,String kind)throws CommandSyntaxException{
        var host=host(c,kind);var id=ResourceLocationArgument.getId(c,"parent");
        if(host==null||!host.hasModule(id)){c.getSource().sendFailure(text("failed"));return 0;}
        var children=GhostModuleComposition.children(host,id);
        c.getSource().sendSuccess(()->text("header",id.toString(),children.size()),false);
        for(var child:children){var e=child.entry();c.getSource().sendSuccess(()->text("entry",child.path().size(),child.path().getLast().toString(),e.id().toString(),e.intensity(),e.revival(),e.sleeping(),e.deadlocked()),false);}
        return children.size();
    }
    /** 在执行转移前报告明确缺失条件，不把缺少模块混同为存档或容量错误。 */
    private static int failure(CommandContext<CommandSourceStack> c,String key,Object... args){
        c.getSource().sendFailure(text(key,args));return 0;
    }
    /** 所有命令显示文本统一交给语言资源。 */
    private static Component text(String key,Object... args){return Component.translatable("command.qisplan2.composition."+key,args);}
}
