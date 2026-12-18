package com.qidate.qisplan2.network;
import com.qidate.qisplan2.ghost.module.GhostModuleContext;
import com.qidate.qisplan2.ghost.module.domain.GhostDirectory;
import net.neoforged.neoforge.network.PacketDistributor;
import java.util.stream.Collectors;
import com.qidate.qisplan2.ghost.module.composition.GhostModuleComposition;

import com.qidate.qisplan2.ghost.module.GhostModuleRegistry;
import com.qidate.qisplan2.ghost.module.ability.*;
import com.qidate.qisplan2.ghost.module.domain.GhostDomainSettings;
import com.qidate.qisplan2.ghost.module.host.player.PlayerGhostModuleHost;
import com.qidate.qisplan2.network.payload.GhostDomainPanelPayload;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import java.util.ArrayList;
import java.util.Map;
import java.util.WeakHashMap;

/** 鬼域面板服务器入口；配置修改与能力释放严格分离，开关和层数不能靠修改 NBT 绕过媒介。 */
public final class GhostDomainPanelNetwork {
    private static final Map<ServerPlayer,Long> LAST=new WeakHashMap<>();
    private GhostDomainPanelNetwork(){}
    /** 客户端只缓存最后一页；服务器始终从实时目录取数，不信任客户端行号和名称。 */
    public static final int PAGE_SIZE=7;
    private static GhostDomainPanelPayload received;
    public static GhostDomainPanelPayload page(){return received;}
    private static GhostDomainPanelPayload notice;
    public static void resetPage(){received=null;notice=null;}
    public static void clearNotice(){notice=null;}
    public static String notice(ResourceLocation module){
        return notice!=null && notice.module().equals(module)?notice.key():null;
    }

    private static void reply(ServerPlayer player,GhostDomainPanelPayload packet,GhostDirectory directory,GhostModuleContext context){
        var rows=directory.rows(context);
        int pages=Math.max(1,Math.ceilDiv(rows.size(),PAGE_SIZE));
        int page=Math.clamp(packet.value(),0,pages-1);
        var slice=rows.stream().skip((long)page*PAGE_SIZE).limit(PAGE_SIZE).toList();
        String keys=slice.stream().map(GhostDirectory.Row::key).collect(Collectors.joining("\n"));
        String labels=slice.stream().map(GhostDirectory.Row::name).collect(Collectors.joining("\n"));
        PacketDistributor.sendToPlayer(player,new GhostDomainPanelPayload(packet.module(),"rows",Integer.toString(pages),page,keys,labels));
    }
    /** 在主线程处理，拒绝其他玩家、无承载模块、伪造控件和超出目录的自动化功能。 */
    public static void register(RegisterPayloadHandlersEvent event){
        event.registrar("1").playBidirectional(GhostDomainPanelPayload.TYPE,GhostDomainPanelPayload.STREAM_CODEC,(packet,context)->context.enqueueWork(()->{
            if(context.flow().isClientbound()){
                if(packet.action().equals("rows"))received=packet;
                if(packet.action().equals("notice"))notice=packet;
                return;
            }
            if(!(context.player() instanceof ServerPlayer player)||!player.isAlive()||player.isSpectator())return;
            // 读目录不占用操作的限流额度，避免同 tick 到达的确认包被吞掉。
            if(!packet.action().equals("directory")){
                long now=player.serverLevel().getGameTime();
                Long last=LAST.put(player,now);
                if(last!=null && last==now)return;
            }
            boolean success=false;try{success=apply(player,packet);}catch(IllegalArgumentException ignored){}
            if(!success)player.displayClientMessage(Component.translatable("hud.qisplan2.ability_wheel.unavailable"),true);
        }));
    }
    /** 应用单个白名单操作；规则索引在当前服务器列表中校验。 */
    private static boolean apply(ServerPlayer player,GhostDomainPanelPayload p){
        var host=new PlayerGhostModuleHost(player);var module=GhostModuleRegistry.get(p.module());
        if(module==null||!host.carriesModule(p.module()))return false;
        var directory=module.directory();
        if(directory!=null && (p.action().equals("directory")||p.action().equals("operate"))){
            var context=new GhostModuleContext(host,p.module());
            if(p.action().equals("directory")){reply(player,p,directory,context);return true;}
            var id=ResourceLocation.tryParse(p.key());
            if(id==null || !directory.actions(context.getData()).contains(id) || p.extra().length()>32
                    || directory.rows(context).stream().noneMatch(row->row.key().equals(p.text())))return false;
            var input=new GhostDirectory.Input(p.text(),p.extra());
            boolean ok=GhostAbilityExecutor.tryExecuteWithResult(new GhostAbilityContext(host,p.module(),id,
                    GhostAbilityContext.Source.POSSESSION,null,()->{},input));
            if(!ok){
                var message=input.error()==null?"hud.qisplan2.ability_wheel.unavailable":input.error();
                PacketDistributor.sendToPlayer(player,new GhostDomainPanelPayload(p.module(),"notice",message,0,"",""));
                return true; // 已向目录反馈失败，不重复弹出通用提示。
            }
            if(host.hasModule(p.module()))reply(player,p,directory,context);
            return true;
        }
        if(GhostModuleComposition.domain(host,p.module()).isEmpty())return false;
        var panel=GhostModuleComposition.panel(host,module);ResourceLocation ability=null;Integer number=null;
        if(p.action().equals("control")){
            if(p.value()<0||p.value()>=panel.controls().size())return false;
            var control=panel.controls().get(p.value());ability=control.ability();number=control.integer();
        }else if(p.action().equals("common")){ability=panel.common().get(p.key());}
        else if(p.action().equals("ability")){
            var id=ResourceLocation.tryParse(p.key());if(id!=null&&panel.buttons().stream().limit(5).anyMatch(id::equals))ability=id;
        }else {
            var custom=host.getModuleCustomData(p.module());var settings=GhostDomainSettings.forModule(host,p.module(),custom);
            var enter=settings.enter();var leave=settings.leave();var rules=new ArrayList<>(settings.rules());
            switch(p.action()){
                case "enter" -> enter=new GhostDomainSettings.Access(p.value(),p.text(),p.extra());
                case "leave" -> leave=new GhostDomainSettings.Access(p.value(),p.text(),p.extra());
                case "add" -> {
                    var id=ResourceLocation.tryParse(p.key());
                    if(id==null||rules.size()>=GhostDomainSettings.MAX_RULES||p.text().isBlank()||panel.automations().stream().noneMatch(a->a.ability().equals(id)))return false;
                    rules.add(new GhostDomainSettings.Rule(id,p.text(),true));
                }
                case "toggle", "delete" -> {
                    if(p.value()<0||p.value()>=rules.size())return false;
                    var rule=rules.get(p.value());if(p.action().equals("delete"))rules.remove(p.value());
                    else rules.set(p.value(),new GhostDomainSettings.Rule(rule.ability(),rule.targets(),!rule.enabled()));
                }
                default -> {return false;}
            }
            return host.setModuleCustomData(p.module(),new GhostDomainSettings(enter,leave,rules).write(custom));
        }
        if(ability==null)return false;
        final ResourceLocation selected=ability;
        var definition=GhostAbilityDefinitions.abilities(host,module).stream().filter(a->a.getId().equals(selected)&&a.isPublicSkill()).findFirst().orElse(null);
        if(definition==null)return false;
        var input=definition.integerInput();if(input!=null?(number==null||!input.accepts(number)):number!=null)return false;
        return GhostAbilityExecutor.tryExecuteWithResult(new GhostAbilityContext(host,p.module(),ability,GhostAbilityContext.Source.POSSESSION,null,()->{},new GhostInvocationParameters(player,number)));
    }
}
