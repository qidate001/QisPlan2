package com.qidate.qisplan2.ghost.module.host;

import com.qidate.qisplan2.ghost.module.*;
import com.qidate.qisplan2.ghost.module.ability.*;
import com.qidate.qisplan2.ghost.module.ability.flow.GhostEffectTarget;
import com.qidate.qisplan2.ghost.module.ability.flow.GhostAbilityActions;
import com.qidate.qisplan2.ghost.module.event.GhostUseEvent;
import com.qidate.qisplan2.ghost.module.host.item.GhostItemModuleHost;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import com.qidate.qisplan2.ghost.module.environment.BlockSpreadSpec;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.phys.Vec3;
import com.qidate.qisplan2.death.GhostAttackMode;
import com.qidate.qisplan2.ghost.curse.Curse;
import com.qidate.qisplan2.ghost.curse.CurseManager;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import com.qidate.qisplan2.ghost.module.event.DoorKnockHeardEvent;
import com.qidate.qisplan2.ghost.module.event.GhostEvent;
import com.qidate.qisplan2.ghost.module.event.SourceSeenEvent;
import com.qidate.qisplan2.ghost.module.environment.GhostDeathCurseAccess;
import net.minecraft.core.BlockPos;
import com.qidate.qisplan2.ghost.module.environment.GhostDoorAccess;
import com.qidate.qisplan2.ghost.layer.GhostLayerHandler;

/** 世界对象只在此边界转换成目标能力端口，定义不能反向取得物理对象。 */
public final class GhostEffectTargets {
    private GhostEffectTargets(){}
    /** 将查询所得对象包装成只暴露作用能力的目标。 */
    public static GhostEffectTarget entity(GhostModuleHost source,ResourceLocation module,LivingEntity target){
        if(target==null)return null;
        return new GhostEffectTarget(){
            public Object identity(){return target.getUUID();}
            public String displayName(){return target.getName().getString();}
            public boolean available(){return target.isAlive()&&!target.isRemoved();}
            public boolean attack(ResourceKey<DamageType> type,double intensity){return source.moduleWorld(module).attack(target,type,intensity);}
            public boolean affect(ResourceKey<DamageType> type,double intensity,GhostAttackMode mode){return source.moduleWorld(module).affect(target,type,intensity,mode);}
            public boolean hurt(ResourceKey<DamageType> type,float amount){return source.moduleWorld(module).hurt(target,type,amount);}
            public void contactFeedback(){source.moduleWorld(module).contactAttackFeedback(target);}
            public void feedback(SimpleParticleType particle,SoundEvent sound){source.moduleWorld(module).attackFeedback(target,particle,sound);}
            public void spread(BlockSpreadSpec spec,double intensity){source.moduleWorld(module).spreadBlocks(target,spec,intensity);}
            public boolean openScreen(ResourceLocation screen){return source.moduleWorld(module).openScreen(screen,target);}
            public boolean openWorkstation(ResourceLocation workstation){return source.moduleWorld(module).workstations().open(workstation,target);}
            public boolean setDomainLayer(int layer,double intensity){return source.moduleWorld(module).domain().setTargetLayer(target,layer,intensity);}
            public boolean changeDomainLayer(int delta,double intensity){return setDomainLayer(GhostLayerHandler.getLayer(target)+delta,intensity);}
            public boolean embed(){return source.moduleWorld(module).attachments().embed(target);}
            public boolean inscribe(){source.moduleWorld(module).inscribe(target);return true;}
            public boolean travel(GhostDoorAccess.Destination destination,boolean voidRoute,double intensity){return source.moduleWorld(module).doors().travel(target,destination,voidRoute,intensity);}
            public void doorCooldown(){source.moduleWorld(module).doors().cooldown(target);}
            public void clearDoorMark(){var state=source.moduleTargetState(module).read(target);state.remove("doorMarkExpires");source.moduleTargetState(module).write(target,state);}
            public List<Curse> curses(){return List.copyOf(CurseManager.getByTarget(target.getUUID()));}
            public boolean addCurse(Curse curse){if(target.getServer()==null || !target.getUUID().equals(curse.getTarget()))return false;CurseManager.add(target.getServer(),curse);return true;}
            public void curseChanged(Curse curse){if(target.getServer()!=null)CurseManager.changed(target.getServer(),curse);}
            public boolean trackable(){return source.moduleWorld(module).canTrack(target);}
            public float yaw(){return target.getYRot();}
            public boolean hearsCall(){return source.moduleWorld(module).canHearCall(target);}
            public boolean seesSource(){return source.moduleWorld(module).sourceVisibleTo(target);}
            public float turnTowardSource(float degrees){return source.moduleWorld(module).turnTargetTowardSource(target,degrees);}
            public void hearCall(){source.moduleWorld(module).playCall(target);}
            public void relocateSource(Vec3 position){source.moduleWorld(module).teleport(position.x,position.y,position.z,target);}
            public GhostEvent sourceSeenEvent(){return new SourceSeenEvent(target);}
            public GhostDeathCurseAccess.Subject deathCurse(){return source.moduleWorld(module).deathCurses().target(target);}
            public Vec3 position(){return target.position();}
        };
    }
    /** 方块目标以世界和坐标作身份；不要求模块识别某种方块实体。 */
    public static GhostEffectTarget block(GhostModuleHost source,ResourceLocation module,BlockPos position){
        var level=ModuleGhostDomains.level(source);
        if(level==null || position==null)return null;
        var pos=position.immutable();
        return new GhostEffectTarget(){
            public Object identity(){return List.of(level.dimension(),pos);}
            public boolean available(){return level.hasChunkAt(pos) && !level.isEmptyBlock(pos);}
            public Vec3 position(){return Vec3.atCenterOf(pos);}
            public boolean knock(double intensity,BooleanSupplier valid,Consumer<DoorKnockHeardEvent> heard){
                var world=source.moduleWorld(module);if(!world.isDoor(pos))return false;
                world.knock(pos,intensity,valid,heard);return true;
            }
            public void breakOrdinaryDoor(double intensity){var world=source.moduleWorld(module);if(!world.supernaturalDoor(pos))world.destroyBlock(pos,intensity);}
        };
    }
    /** 输入如何确定认证对象只由交互适配器解释。 */
    public static GhostEffectTarget interaction(GhostAbilityContext context){
        LivingEntity target=null;
        if(context.event() instanceof GhostUseEvent use)target=use.target()!=null?use.target():use.user();
        else if(context.parameters() instanceof GhostInvocationParameters input)target=input.recipient();
        return context.getModuleContext().world().effectTarget(target);
    }
    /** 力量承受目标：结果抵达该存在时才扣除力量，耗尽后按物理载体收尾。 */
    public static GhostEffectTarget powerRecipient(GhostModuleHost host,ResourceLocation module,boolean shatter){
        return new GhostEffectTarget(){
            private final Object identity = GhostAbilityActions.opaqueKey(GhostAbilityHostAccess.owner(host));
            public Object identity(){return identity;}
            public boolean available(){return host.hasModule(module)&&GhostAbilityHostAccess.alive(host);}
            public boolean receive(double intensity){
                if(!available())return false;
                var context=new GhostModuleContext(host,module);
                if(!context.spendPower(intensity))return false;
                if(shatter&&!host.hasModule(module)&&host.getModules().isEmpty()&&!host.controlsIntrinsicModules()){
                    if(host instanceof GhostItemModuleHost item)item.stack().shrink(1);
                    else if(host instanceof BlockEntity block&&block.getLevel()!=null)block.getLevel().destroyBlock(block.getBlockPos(),false);
                    else {var body=GhostEnvironmentAdapters.bearer(host);if(body!=null)body.discard();}
                }
                return true;
            }
        };
    }
}
