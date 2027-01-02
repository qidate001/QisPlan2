package com.qidate.qisplan2.ghost.module.host;

import com.qidate.qisplan2.block.entity.ModularGhostBlockEntity;
import com.qidate.qisplan2.entity.ModularGhostEntity;
import com.qidate.qisplan2.ghost.module.*;
import com.qidate.qisplan2.ghost.module.ability.*;
import com.qidate.qisplan2.ghost.module.composition.GhostCompositionView;
import com.qidate.qisplan2.ghost.module.composition.GhostModuleComponents;
import com.qidate.qisplan2.ghost.module.form.GhostFormInput;
import com.qidate.qisplan2.ghost.module.form.GhostInteraction;
import com.qidate.qisplan2.ghost.module.host.attachment.GhostAttachments;
import com.qidate.qisplan2.ghost.module.host.block.GhostBlockHosts;
import com.qidate.qisplan2.ghost.module.host.item.GhostItemModuleHost;
import com.qidate.qisplan2.network.GhostInteractionNetwork;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import java.lang.ref.WeakReference;
import java.util.*;

/** 物品、实体、方块共用一次右键。仅执行选中的动作，绝不向全体规则广播输入。 */
public final class GhostFormInteractions {
    private GhostFormInteractions() {}
    private record Key(ResourceLocation root, ResourceLocation module, String name, boolean held) {}
    private record Choice(Key key, Runnable execute) {}
    private record Request(InteractionHand hand, LivingEntity entity, BlockPos pos) {
        boolean directed() { return entity != null || pos != null; }
    }

    /** 会话不保留玩家、区块和执行闭包。二次提交必须仍指向同一件物品、同一目标。 */
    private record Pending(UUID token, long expires, InteractionHand hand, WeakReference<ItemStack> stack,
                           net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> dimension,
                           UUID target, BlockPos pos, WeakReference<Object> identity, List<Key> keys) {}
    private static final Map<ServerPlayer, Pending> PENDING = new WeakHashMap<>();

    public static void use(ServerPlayer player, InteractionHand hand) {
        start(player,new Request(hand,null,null));
    }
    public static boolean interact(Player player, InteractionHand hand, LivingEntity target, BlockPos pos) {
        if (player.isSpectator()) return false;
        if (player instanceof ServerPlayer server) return start(server,new Request(hand,target,pos));
        return target instanceof ModularGhostEntity || directed(player,hand,target!=null);
    }
    /** 客户端只预测是否消费原版右键。每一项媒介、能力与范围均由服务端再判定。 */
    public static boolean directed(Player player, InteractionHand hand, boolean living) {
        var stack=player.getItemInHand(hand);
        if (stack.isEmpty()) return false;
        for (var entry:new GhostItemModuleHost(stack,player).getModules()) {
            if (directed(entry.id(),living)) return true;
            for (var child:GhostModuleComponents.read(entry)) if (directed(child,living)) return true;
        }
        return false;
    }
    private static boolean directed(ResourceLocation id, boolean living) {
        var def=GhostModuleRegistry.get(id);
        return def!=null && def.form().interactions().stream().anyMatch(a ->
                a.trigger()==GhostInteraction.Trigger.ON_HOST || living && a.trigger()==GhostInteraction.Trigger.ON_LIVING);
    }
    private static Object identity(ServerPlayer player, Request request) {
        if (request.entity!=null) return request.entity;
        if (request.pos==null) return player;
        var level=player.serverLevel();
        if (!level.hasChunkAt(request.pos)) return null;
        var block=GhostBlockHosts.blockEntity(level,request.pos);
        return block!=null ? block : level.getBlockState(request.pos).getBlock();
    }
    private static boolean start(ServerPlayer player, Request request) {
        PENDING.remove(player);
        var choices=choices(player,request);
        if (choices.isEmpty()) return false;
        if (choices.size()==1) choices.getFirst().execute.run();
        else {
            var token=UUID.randomUUID();
            PENDING.put(player,new Pending(token,player.tickCount+300,request.hand,
                    new WeakReference<>(player.getItemInHand(request.hand)),player.level().dimension(),
                    request.entity==null?null:request.entity.getUUID(),request.pos,
                    new WeakReference<>(identity(player,request)),choices.stream().map(Choice::key).toList()));
            GhostInteractionNetwork.open(player,pendingMenu(player));
        }
        return true;
    }
    /** 菜单仅暴露动作名和一次性凭据，服务端保留完整选择键。 */
    static GhostInteractionNetwork.Open pendingMenu(ServerPlayer player) {
        var pending=PENDING.get(player);
        return pending==null ? null : new GhostInteractionNetwork.Open(pending.token,
                pending.keys.stream().map(Key::name).toList());
    }
    public static void select(ServerPlayer player, UUID token, int index) {
        var menu=PENDING.get(player);
        if (menu==null || !menu.token.equals(token)) return;
        PENDING.remove(player);
        if (menu.dimension!=player.level().dimension() || index<0 || index>=menu.keys.size() || menu.expires<player.tickCount || !player.isAlive()
                || player.isSpectator() || player.getItemInHand(menu.hand)!=menu.stack.get()) return;
        var entity=menu.target==null?null:player.serverLevel().getEntity(menu.target);
        if (menu.target!=null && (!(entity instanceof LivingEntity living) || !living.isAlive()
                || !player.canInteractWithEntity(living,0) || !player.hasLineOfSight(living))) return;
        if (menu.pos!=null && (!player.canInteractWithBlock(menu.pos,0) || !player.serverLevel().hasChunkAt(menu.pos)
                || !player.serverLevel().mayInteract(player,menu.pos))) return;
        var request=new Request(menu.hand,(LivingEntity)entity,menu.pos);
        if (menu.identity.get()==null || menu.identity.get()!=identity(player,request)) return;
        var key=menu.keys.get(index);
        for (var choice:choices(player,request)) if (choice.key.equals(key)) {
            choice.execute.run();
            break;
        }
    }

    private static List<Choice> choices(ServerPlayer player, Request request) {
        var choices=new ArrayList<Choice>();
        var stack=player.getItemInHand(request.hand);
        if (!stack.isEmpty()) {
            var held=new GhostItemModuleHost(stack,player);
            var contact=request.directed() ? GhostAttachments.contact(held,request.entity,request.pos) : null;
            collect(choices,held,player,request,true,new GhostFormInput(player,request.entity,contact));
        }
        GhostModuleHost clicked=request.pos!=null ? GhostBlockHosts.find(player.serverLevel(),request.pos)
                : request.entity instanceof ModularGhostEntity ghost ? ghost : null;
        if (clicked!=null) {
            // 机械动作属于当前外壳，空门仍可开合，借来的门壳不赋予原模块鬼门能力。
            if (clicked instanceof ModularGhostBlockEntity block) {
                var shell=block.shell();
                var provider=GhostModuleRegistry.get(shell.id());
                if (provider!=null && shell.block().accepts(block.getBlockState(),request.pos,player)) {
                    for (var action:provider.form().interactions()) if (action.operation()==GhostInteraction.Operation.PHYSICAL
                            && shell.block().canInteract(block,player))
                        choices.add(new Choice(new Key(shell.id(),shell.id(),action.name(),false),
                                () -> shell.block().interact(block,player)));
                }
            }
            collect(choices,clicked,player,request,false,new GhostFormInput(player,null,null));
        }
        return choices;
    }

    private static void collect(List<Choice> out, GhostModuleHost host, ServerPlayer user,
                                Request request, boolean held, GhostFormInput input) {
        for (var entry:host.getModules()) {
            if (!host.carriesModule(entry.id())) continue;
            add(out,host,entry.id(),user,request,held,input);
            for (var id:GhostModuleComponents.read(entry))
                add(out,new GhostCompositionView(host,entry.id(),id),id,user,request,held,input);
        }
    }
    private static void add(List<Choice> out,GhostModuleHost host,ResourceLocation id,ServerPlayer user,
                            Request request, boolean held, GhostFormInput input) {
        var module=GhostModuleRegistry.get(id);
        if (module==null) return;
        for (var action:module.form().interactions()) {
            boolean match=switch (action.trigger()) {
                case USE -> !held || !request.directed();
                case ON_LIVING -> held && request.entity!=null;
                case ON_HOST -> held && input.contact()!=null && input.contact().available();
                case WITH_STYLUS -> !held && request.hand==InteractionHand.MAIN_HAND
                        && GhostPhysicalFacts.canEngrave(user.getMainHandItem());
            };
            if (!match) continue;
            var run=prepare(host,id,action,input);
            if (run!=null) out.add(new Choice(new Key(GhostControl.root(host,id),id,action.name(),held),run));
        }
    }

    /** 私有技能只在可信的声明处绑定，仍走原来的解锁、压制、媒介、复苏和影响裁决。 */
    private static Runnable prepare(GhostModuleHost host, ResourceLocation id,GhostInteraction action,GhostFormInput input) {
        var physical=GhostCompositionView.physical(host);
        var root=GhostControl.root(host,id);
        return switch (action.operation()) {
            case PHYSICAL -> null;
            case FACT -> {
                var entry=host.moduleEntry(id);
                yield entry!=null && GhostModuleCombatState.available(entry) && host.suppression(id).canRunRules()
                        && GhostRevival.of(host,id).allows(host,id)
                        ? () -> GhostModuleRuntime.dispatch(host,action.fact().apply(input.user())) : null;
            }
            case IGNITION -> {
                var entry=host.moduleEntry(id);
                if (entry==null || entry.dormant() || entry.deadlocked() || !host.suppression(id).canUseAbility(false)) yield null;
                yield () -> {
                    if (physical instanceof GhostItemModuleHost item) GhostIgnitionInputs.initialize(item);
                    GhostIgnitionInputs.setLit(host,id,!host.moduleEntry(id).customFlag("lit"));
                    if (physical instanceof GhostItemModuleHost item) GhostIgnitionInputs.syncModel(item);
                };
            }
            case DOMAIN -> {
                var toggle=GhostAbilityDefinitions.abilities(physical,GhostModuleRegistry.get(root)).stream()
                        .filter(a->a.domainShortcut()==GhostDomainShortcut.TOGGLE).findFirst().orElse(null);
                yield toggle==null ? null : ability(physical,root,toggle.getId(),input);
            }
            case ABILITY -> ability(host,id,action.ability(),input);
        };
    }
    private static Runnable ability(GhostModuleHost host, ResourceLocation id,ResourceLocation skill,GhostFormInput input) {
        if (GhostAbilityDefinitions.abilities(host,GhostModuleRegistry.get(id)).stream().noneMatch(a->a.getId().equals(skill)))
            return null;
        return GhostAbilityExecutor.prepareDeferred(new GhostAbilityContext(host,id,skill,
                GhostAbilityContext.Source.CONTINUATION,null,()->{},input));
    }
}
