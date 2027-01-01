package com.qidate.qisplan2.ghost.module.host;

import net.minecraft.world.entity.ai.util.LandRandomPos;

import com.qidate.qisplan2.entity.ModularGhostEntity;
import com.qidate.qisplan2.ghost.GhostAvoidanceSystem;
import com.qidate.qisplan2.ghost.module.*;
import com.qidate.qisplan2.ghost.module.ability.*;
import com.qidate.qisplan2.ghost.module.ability.flow.GhostAbilityActions;
import com.qidate.qisplan2.ghost.module.environment.GhostActor;
import com.qidate.qisplan2.ghost.module.event.EntityNearbyEvent;
import net.minecraft.core.Holder;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import java.util.UUID;
import java.util.function.Predicate;

/** 行动适配只由框架创建。手持物有位置，但不能借用持有者的身体。 */
final class GhostActorAdapter implements GhostActor {
    private final GhostModuleHost host;
    private final ResourceLocation module;
    private final LivingEntity body;
    private final PathfinderMob mob;
    private final GhostBodyGoals goals;
    private final UUID origin;
    private LivingEntity target;

    private GhostActorAdapter(GhostModuleHost host, ResourceLocation module, LivingEntity body, GhostBodyGoals goals) {
        this.host = host;
        this.module = module;
        this.body = body;
        this.mob = body instanceof PathfinderMob m ? m : null;
        this.goals = goals;
        this.origin = body == null ? UUID.randomUUID() : body.getUUID();
    }

    static GhostActor bind(GhostModuleHost host, ResourceLocation module) {
        var physical = com.qidate.qisplan2.ghost.module.composition.GhostCompositionView.physical(host);
        if (physical instanceof PathfinderMob mob) return new GhostActorAdapter(host, module, mob, null);
        var goals = GhostBodyGoals.forHost(physical);
        return goals == null ? null : new GhostActorAdapter(host, module, GhostEnvironmentAdapters.bearer(host), goals);
    }

    public Level level() { return body == null ? ModuleGhostDomains.level(host) : body.level(); }
    public Vec3 position() { return body == null ? host.moduleWorld(module).position() : body.position(); }
    public AABB getBoundingBox() { return body == null ? AABB.ofSize(position(), 1, 1, 1) : body.getBoundingBox(); }
    public UUID getUUID() { return body == null ? origin : body.getUUID(); }
    public boolean canBlink() { return mob != null; }
    public boolean isAnchor(net.minecraft.core.BlockPos pos) { return body == null && blockPosition().equals(pos); }
    ResourceLocation moduleId() { return GhostControl.root(host,module); }
    public float grip() { return GhostControl.input(host,module); }
    public boolean canSteer() { return grip() > 0; }
    public boolean beginFollowing() {
        if (!canSteer()) return false;
        if (mob != null) return true;
        if (body == null) { goals.breakOut(host,module); return false; }
        goals.follow(this);
        return true;
    }

    public void walkTo(double x, double y, double z, double speed) {
        if (!canSteer()) return;
        if (mob != null) mob.getNavigation().moveTo(x,y,z,speed);
        else if (body == null) goals.breakOut(host,module);
        else goals.walk(this, new Vec3(x,y,z), speed);
    }
    public void walkTo(LivingEntity entity, double speed) {
        if (!canSteer()) return;
        if (mob != null) mob.getNavigation().moveTo(entity,speed);
        else GhostActor.super.walkTo(entity,speed);
    }
    public boolean navigationDone() {
        return mob != null ? mob.getNavigation().isDone() : !goals.walking(this);
    }
    public void stopNavigation() {
        if (mob != null) mob.getNavigation().stop();
        else goals.stopWalking(this);
    }
    public void lookAt(double x, double y, double z, float yaw, float pitch) {
        if (!canSteer()) return;
        if (mob != null) mob.getLookControl().setLookAt(x,y,z,yaw,pitch);
        else if (body != null && canSteer()) goals.look(this,new Vec3(x,y,z));
    }
    public boolean hasLineOfSight(LivingEntity entity) {
        return mob != null ? mob.getSensing().hasLineOfSight(entity) : body != null && body.hasLineOfSight(entity);
    }
    public LivingEntity getTarget() { return mob != null ? mob.getTarget() : target; }
    public void setTarget(LivingEntity value) {
        if (mob != null) mob.setTarget(value);
        else target = value;
    }
    public AttributeInstance getAttribute(Holder<Attribute> attribute) { return body == null ? null : body.getAttribute(attribute); }
    public boolean isActive() {
        return (goals == null || !goals.releasing()) && !GhostAbilityActions.occupied(GhostAbilityHostAccess.owner(host))
                && host.carriesModule(module) && host.moduleEnvironment(module).exposed()
                && host.suppression(module).canAct() && GhostModuleCombatState.available(host.moduleEntry(module));
    }
    public boolean isOrigin(Entity entity) { return entity == body; }
    // 玩家不继承怪物的穿墙、无重力标志，避免中断、掉线时残留物理状态。
    public boolean isNoGravity() { return mob != null && mob.isNoGravity(); }
    public void setNoGravity(boolean value) { if (mob != null) mob.setNoGravity(value); }
    public boolean noPhysics() { return mob != null && mob.noPhysics; }
    public void setNoPhysics(boolean value) { if (mob != null) mob.noPhysics = value; }
    public void setDeltaMovement(Vec3 movement) {
        if (!canSteer() && movement.lengthSqr() != 0) return;
        if (mob != null) mob.setDeltaMovement(movement);
        else if (movement.lengthSqr() == 0) goals.endFollowing(this);
        else if (body == null) goals.breakOut(host,module);
        else walkTo(getX()+movement.x,getY()+movement.y,getZ()+movement.z,movement.length());
    }
    public void teleportTo(double x, double y, double z) {
        if (!canSteer()) return;
        if (body == null) goals.breakOut(host,module);
        else body.teleportTo(x,y,z);
    }
    public boolean canDetectPlayer(Player player) { return player != body && (!(body instanceof ModularGhostEntity ghost) || ghost.canDetectPlayer(player)); }
    public boolean canAttackPlayer(Player player) { return player != body && (!(body instanceof ModularGhostEntity ghost) || ghost.canAttackPlayer(player)); }
    public int getPlayerTargetPriority(Player player) { return body instanceof ModularGhostEntity ghost ? ghost.getPlayerTargetPriority(player) : 0; }
    public LivingEntity preferredTarget(double range,Predicate<LivingEntity> predicate) {
        return body == null ? null : GhostAvoidanceSystem.preferredTarget(body,range,predicate);
    }
    public boolean noCollision(AABB box) { return level().noCollision(body,box); }
    public Vec3 randomPosition(int horizontal,int vertical) {
        if (mob != null) return LandRandomPos.getPos(mob,horizontal,vertical);
        // 静态来源也能提出游荡意图，不要为每个方块构造寻路实体。
        var random = getRandom();
        for (int i=0; i<8; i++) {
            var pos = blockPosition().offset(random.nextIntBetweenInclusive(-horizontal,horizontal),0,
                    random.nextIntBetweenInclusive(-horizontal,horizontal));
            if (!level().hasChunkAt(pos)) continue;
            for (int dy=vertical; dy>=-vertical; dy--) {
                var feet = pos.above(dy);
                if (level().getBlockState(feet.below()).isSolidRender(level(),feet.below())
                        && level().isEmptyBlock(feet) && level().isEmptyBlock(feet.above()))
                    return Vec3.atBottomCenterOf(feet);
            }
        }
        return null;
    }
    public RandomSource getRandom() { return body == null ? level().getRandom() : body.getRandom(); }
    public int age() { return body == null ? (int)level().getGameTime() : body.tickCount; }
    public double intensity() { return new GhostModuleContext(host,module).intensity(); }

    /** 模块只能读写自己声明范围内的数据，不能从行动端口探查其他模块。 */
    public CompoundTag getModuleCustomData(ResourceLocation id){return module.equals(id)&&host instanceof GhostModuleCustomDataModifier m?m.getModuleCustomData(id):new CompoundTag();}
    /** 写回绑定模块的数据，不能探查其他模块。 */
    public void setModuleCustomData(ResourceLocation id,CompoundTag data){if(module.equals(id)&&host instanceof GhostModuleCustomDataModifier m)m.setModuleCustomData(id,data);}
    /** 检查绑定实例是否仍存在。 */
    public boolean hasGhostModule(ResourceLocation id){return module.equals(id)&&host.hasModule(id);}
    /** 修改绑定模块的强度。 */
    public void setIntensity(ResourceLocation id,double value){if(module.equals(id)&&host instanceof GhostModuleDataModifier m)m.setIntensity(id,value);}
    /** 行动请求仍经过统一执行器，不能直接越过压制、媒介或死机状态。 */
    public void execute(ResourceLocation ability,GhostAbilityParameters parameters){GhostAbilityExecutor.tryExecuteWithResult(new GhostAbilityContext(host,module,ability,GhostAbilityContext.Source.BEHAVIOR,null,()->{},parameters));}
    /** 将附近目标转换成已经发生的空间事实。 */
    public void nearby(LivingEntity target){GhostModuleRuntime.dispatch(host,new EntityNearbyEvent(target));}
}
