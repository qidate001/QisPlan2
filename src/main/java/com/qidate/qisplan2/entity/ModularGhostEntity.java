package com.qidate.qisplan2.entity;

import com.qidate.qisplan2.ghost.module.event.GhostUseEvent;
import com.qidate.qisplan2.ghost.module.host.GhostBodyStack;
import com.qidate.qisplan2.ghost.module.host.item.GhostItemData;
import com.qidate.qisplan2.ghost.module.host.LegacyGhostHosts;
import com.qidate.qisplan2.item.GhostPreset;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import com.qidate.qisplan2.ghost.module.GhostControl;
import static com.qidate.qisplan2.QisPlan2.MODID;
import com.qidate.qisplan2.ghost.module.form.GhostShapePlan;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.*;
import software.bernie.geckolib.util.GeckoLibUtil;
import com.qidate.qisplan2.ghost.module.host.GhostContactEvents;
import com.qidate.qisplan2.ghost.module.GhostModuleCombatState;
import com.qidate.qisplan2.ghost.module.host.GhostSoundSuppression;
import com.qidate.qisplan2.ghost.module.host.GhostPersistentSuppression;
import com.qidate.qisplan2.ghost.module.host.attachment.GhostAttachments;
import com.qidate.qisplan2.ghost.module.suppression.GhostSuppressionState;
import com.qidate.qisplan2.ghost.bearing.HostComposition;
import com.qidate.qisplan2.ghost.module.host.entity.GhostModuleGoals;
import com.qidate.qisplan2.death.SupernaturalCombatHandler;
import com.qidate.qisplan2.death.SupernaturalEntity;
import com.qidate.qisplan2.entity.ai.ModuleScheduledGoal;
import com.qidate.qisplan2.ghost.GhostAvoidanceSystem;
import com.qidate.qisplan2.ghost.module.*;
import com.qidate.qisplan2.ghost.module.data.GhostModuleContainer;
import com.qidate.qisplan2.ghost.module.data.GhostModuleData;
import com.qidate.qisplan2.ghost.module.event.ModuleTickEvent;
import com.qidate.qisplan2.ghost.module.sound.GhostModuleSoundManager;
import com.qidate.qisplan2.ghost.possession.GhostPossessionInteractionSystem;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;

import java.util.*;

/**
 * 通用模块化厉鬼实体。
 *
 * 实体的具体身份和灵异规则由后续安装的实体模块决定。
 */
public final class ModularGhostEntity extends PathfinderMob
        implements GhostModuleDataModifier, GhostModuleCustomDataModifier, SupernaturalEntity, GeoEntity {

    @Override public GhostControl.Kind hostKind() { return GhostControl.Kind.BODY; }

    private static final EntityDataAccessor<CompoundTag> SHAPE = SynchedEntityData.defineId(
            ModularGhostEntity.class, EntityDataSerializers.COMPOUND_TAG);
    private static final EntityDataAccessor<CompoundTag> WALL = SynchedEntityData.defineId(
            ModularGhostEntity.class, EntityDataSerializers.COMPOUND_TAG);
    private final GhostBodyStack bodyItem = new GhostBodyStack();
    private GhostWallMount.Layout wall;
    private GhostWallMount installation;
    private List<GhostModuleData.Entry> visualSource;
    private List<GhostShapePlan.State> visualStates = List.of();
    private GhostShapePlan shape = GhostShapePlan.EMPTY;
    private AnimatableInstanceCache animationCache;

    @Override protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(WALL,new CompoundTag());
        builder.define(SHAPE,new CompoundTag());
    }

    /** 实体跟踪自动下发当前快照。换域、复苏只在可见状态变化时产生增量。 */
    private void syncShape() {
        if (level().isClientSide) return;
        var entries = getModules();
        if (entries == visualSource) return;
        visualSource = entries;
        var next = GhostShapePlan.snapshot(entries);
        if (next.equals(visualStates)) return;
        visualStates = next;
        entityData.set(SHAPE,GhostShapePlan.encode(next));
    }

    @Override public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (key.equals(WALL)) {
            wall = GhostWallMount.Layout.read(entityData.get(WALL));
            setBoundingBox(makeBoundingBox());
            blocksBuilding = wall == null;
        }
        if (key.equals(SHAPE) || key.equals(WALL)) {
            var next = GhostShapePlan.decode(entityData.get(SHAPE),fixedShape());
            // 只在更换骨架时重建控制器，睁眼等局部变化不能打断动作。
            if (!next.body().equals(shape.body())) animationCache = null;
            shape = next;
        }
    }

    /** 默认由声明竞争主体，只有固定安装的外壳需要锁定基准。 */
    private ResourceLocation fixedShape() { return wall == null ? null : wall.shape(); }
    public GhostWallMount.Layout wall() { return wall; }

    public void restoreBody(ItemStack stack) {
        bodyItem.remember(stack);
        restoreModuleSnapshot(GhostItemData.getModules(stack));
    }

    public ItemStack toItem() {
        var stack = bodyItem.export(this,GhostPreset.forBody(control().module()));
        if (installation != null && wall != null) installation.writeVariant(stack,wall);
        return stack;
    }

    public void installWall(ItemStack stack, Direction facing) {
        installation = Objects.requireNonNull(GhostWallMount.of(stack));
        entityData.set(WALL,installation.layout(stack,facing).save());
        setNoGravity(true);
        setNoAi(true);
        setYRot(facing.toYRot());
        yRotO = getYRot();
        restoreBody(stack);
    }

    @Override public Direction getDirection() { return wall == null ? super.getDirection() : wall.facing(); }
    @Override protected AABB makeBoundingBox() { return wall == null ? super.makeBoundingBox() : wall.bounds(position()); }
    @Override public boolean isPushable() { return wall == null && super.isPushable(); }
    @Override public boolean isPushedByFluid() { return wall == null && super.isPushedByFluid(); }
    @Override public boolean canBeLeashed() { return wall == null && super.canBeLeashed(); }
    @Override protected boolean canRide(Entity other) { return wall == null && super.canRide(other); }
    @Override protected void pushEntities() { if (wall == null) super.pushEntities(); }
    @Override protected void checkInsideBlocks() { if (wall == null) super.checkInsideBlocks(); }
    @Override public void move(MoverType type, Vec3 movement) { if (wall == null) super.move(type,movement); }
    @Override public void travel(Vec3 movement) {
        if (wall == null) super.travel(movement);
        else setDeltaMovement(Vec3.ZERO);
    }

    @Override public boolean skipAttackInteraction(Entity attacker) {
        if (wall == null || !(attacker instanceof Player player) || !player.isCreative())
            return super.skipAttackInteraction(attacker);
        if (!level().isClientSide()) {
            GhostAttachments.recover(this,player);
            discard();
        }
        return true;
    }

    public GhostShapePlan shapePlan() { return shape; }

    @Override public AnimatableInstanceCache getAnimatableInstanceCache() {
        if (animationCache == null) animationCache = GeckoLibUtil.createInstanceCache(this);
        return animationCache;
    }

    /** 动作表由当前模型提供。缺少表现不影响实际能力执行。 */
    public void playVisualAction(String action) {
        syncShape();
        if (!level().isClientSide && shape.body().actions().containsKey(action)) triggerAnim("action",action);
    }

    @Override public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        var motions = shape.body().actions();
        var idle = RawAnimation.begin().thenLoop("animation.ghost.idle");
        var move = RawAnimation.begin().thenLoop("animation.ghost.move");
        var hurt = RawAnimation.begin().thenPlay("animation.ghost.hurt");
        var attack = RawAnimation.begin().thenPlay("animation.ghost.attack");
        var actions = new AnimationController<ModularGhostEntity>(this,"action",2,state -> {
            if (hurtTime>0 && motions.containsKey("hurt")) return state.setAndContinue(hurt);
            if (swinging && motions.containsKey("attack")) return state.setAndContinue(attack);
            return PlayState.STOP;
        });
        motions.forEach((key,mode) -> {
            String name = "animation.ghost."+key;
            actions.triggerableAnim(key,switch (mode) {
                case ONCE -> RawAnimation.begin().thenPlay(name);
                case HOLD -> RawAnimation.begin().thenPlayAndHold(name);
                case LOOP -> RawAnimation.begin().thenLoop(name);
            });
        });
        controllers.add(new AnimationController<>(this,"movement",4,
                state -> state.setAndContinue(state.isMoving() && motions.containsKey("move") ? move : idle)),actions);
    }


    protected static final String NBT_GHOST_MODULES = "QisPlan2GhostModules";
    private static final String NBT_MODULE_REVIVAL = "revival";

    private static final String NBT_MODULE_ID = "id";
    private static final String NBT_MODULE_INTENSITY = "intensity";
    private static final String NBT_MODULE_SLEEPING = "manualSleeping";
    private static final String NBT_MODULE_CUSTOM_DATA = "customData";
    private static final String NBT_MODULE_DEADLOCKED = "deadlocked";

    /**
     * 为模块化厉鬼刷怪蛋创建实体数据。
     *
     * 刷怪蛋会通过 ENTITY_DATA 将此数据交给新实体；
     * 字段格式与实体存档一致，因此新宿主读取数据时
     * 可以直接还原完整的模块实例状态。
     */
    public static CompoundTag createSpawnData(List<GhostModuleData.Entry> modules) {
        ListTag modulesTag = new ListTag();

        for (GhostModuleData.Entry entry : modules) {
            CompoundTag moduleTag = new CompoundTag();
            moduleTag.putString(NBT_MODULE_ID, entry.id().toString());
            moduleTag.putDouble(NBT_MODULE_INTENSITY, entry.intensity());
            moduleTag.putDouble(NBT_MODULE_REVIVAL, entry.revival());
            moduleTag.putBoolean(NBT_MODULE_SLEEPING, entry.manualSleeping());
            moduleTag.putBoolean(NBT_MODULE_DEADLOCKED, entry.deadlocked());
            moduleTag.put(NBT_MODULE_CUSTOM_DATA, entry.customData().copy());
            modulesTag.add(moduleTag);
        }

        CompoundTag entityData = new CompoundTag();

        // ENTITY_DATA 在刷怪蛋上采用完整实体存档格式，必须包含宿主实体类型 ID；
        // 缺少该字段时，客户端读取刷怪蛋组件会因无法确定实体类型而崩溃。
        entityData.putString("id", MODID + ":modular_ghost");
        entityData.put(NBT_GHOST_MODULES, modulesTag);
        return entityData;
    }

    private final HostComposition composition;
    private final GhostModuleContainer ghostModules;

    private final Set<UUID> touchingEntities = new HashSet<>();

    /**
     * 创建通用厉鬼实体，并交给原版实体构造流程初始化。
     * 具体厉鬼身份、持久状态与行为由后续安装的模块提供。
     */
    public ModularGhostEntity(EntityType<? extends ModularGhostEntity> entityType, Level level) {
        super(entityType, level);
        this.composition = HostComposition.GHOST_BODY;
        this.ghostModules = new GhostModuleContainer(this::composition);
    }

    @Override public HostComposition composition() { return composition; }

    /**
     * 获取实体当前安装的模块。
     */
    @Override
    public List<GhostModuleData.Entry> getModules() {
        return ghostModules.getModules();
    }

    /**
     * 判断实体是否安装指定模块。
     */
    public boolean hasGhostModule(ResourceLocation moduleId) {
        Objects.requireNonNull(moduleId, "moduleId");
        return ghostModules.hasModule(moduleId);
    }

    /**
     * 安装模块。
     *
     * 已存在相同 ID 的模块时，更新强度并保留其他属性。
     */
    public void addGhostModule(ResourceLocation moduleId, double intensity) {
        ghostModules.addModule(moduleId, intensity);
        refreshModuleBindings();
        syncModuleSounds();
    }

    /**
     * 跨宿主迁移时安装完整实例。
     * 先恢复全部专属数据，再创建行为，避免行为初始化读取到默认数据。
     * 同一宿主不允许覆盖已有的同名模块。
     */
    public boolean importGhostModule(GhostModuleData.Entry entry) {
        if (hasGhostModule(entry.id()) || !canInstallModule(entry.id())) return false;
        List<GhostModuleData.Entry> entries = new ArrayList<>(getModules());
        entries.add(entry);
        if (!ghostModules.replaceEntries(entries)) return false;
        refreshModuleBindings();
        syncModuleSounds();
        return true;
    }

    /**
     * 移除模块。
     */
    public void removeGhostModule(ResourceLocation moduleId) {
        ghostModules.removeModule(moduleId);
        refreshModuleBindings();
        syncModuleSounds();
    }

    /**
     * 当前宿主已挂载的模块行为实例。
     * 按模块 ID 管理运行时资源；模块移除时停止行为并释放对应外部资源。
     */
    private final Map<ResourceLocation, List<Goal>> moduleGoals = new HashMap<>();
    private final Map<ResourceLocation, List<String>> moduleGoalStructure=new HashMap<>();

    /** 同步模块提供的行为；重新读取存档和重复安装不会重复挂载同一组行为。 */
    private void refreshModuleGoals() {
        var iterator = moduleGoals.entrySet().iterator();
        while (iterator.hasNext()) {
            var entry = iterator.next();
            if (!carriesModule(entry.getKey())) {
                GhostModule removedModule = GhostModuleRegistry.get(entry.getKey());
                if (removedModule != null) GhostModuleGoals.detach(removedModule, this);
                entry.getValue().forEach(goalSelector::removeGoal);
                moduleGoalStructure.remove(entry.getKey());
                iterator.remove();
            }
        }
        for (var entry : getModules()) {
            if (!carriesModule(entry.id())) continue;
            GhostModule module = GhostModuleRegistry.get(entry.id());
            if (module == null) continue;
            var structure=GhostModuleGoals.structure(module,this);
            if(moduleGoals.containsKey(entry.id())&&structure.equals(moduleGoalStructure.get(entry.id())))continue;
            var previous=moduleGoals.remove(entry.id());
            if(previous!=null)previous.forEach(goalSelector::removeGoal);
            moduleGoalStructure.put(entry.id(),structure);
            var definitions = GhostModuleGoals.bindings(module, this);
            List<Goal> goals = new ArrayList<>();
            for (int i = 0; i < definitions.size(); i++) {
                var scheduled = new ModuleScheduledGoal(
                        this, definitions.get(i).host(), definitions.get(i).module(), definitions.get(i).order(), definitions.get(i).task(),
                        () -> moduleGoals.values().stream().flatMap(List::stream)
                                .map(goal -> (ModuleScheduledGoal)goal).toList());
                goals.add(scheduled);
                // 跨模块优先级交给包装器按实时强度判断，避免原版固定数字优先级阻止强者抢占。
                goalSelector.addGoal(1, scheduled);
            }
            moduleGoals.put(entry.id(), goals);
        }
    }

    /** 仅用于载体形态转换和旧存档恢复，保留完整实例，包括已经清空的列表。 */
    private void restoreModuleSnapshot(List<GhostModuleData.Entry> entries) {
        ghostModules.loadEntries(entries);
        refreshModuleBindings();
    }

    /**
     * 刷新当前模块对应的实体行为绑定，保持安装列表与运行时行为一致。
     */
    private void refreshModuleBindings() {
        syncShape();
        refreshModuleGoals();
        onModuleBindingsChanged();
    }

    /** 模块增删后，实体外观可按当前实例更新。 */
    private void onModuleBindingsChanged() {
        if (wall == null || installation == null || !(level() instanceof ServerLevel server)) return;
        var next = installation.layout(toItem(),wall.facing());
        if (!next.equals(wall)) entityData.set(WALL,next.save());
        if (isAddedToLevel()) installation.changed(server,this);
    }

    /**
     * 获取指定模块的完整实例数据。
     *
     * 不存在时返回 null。
     */
    private GhostModuleData.Entry getModuleEntry(ResourceLocation moduleId) {
        return ghostModules.getModule(moduleId);
    }

    /**
     * 同步实体模块声明的声音。
     */
    private void syncModuleSounds() {
        if (!level().isClientSide) {
            GhostModuleSoundManager.syncEntityHost(this);
        }
    }

    /**
     * 获取指定模块实例的专属数据副本。
     */
    @Override
    public CompoundTag getModuleCustomData(ResourceLocation moduleId) {
        return ghostModules.getCustomData(moduleId);
    }

    /**
     * 替换指定模块实例的专属数据。
     *
     * 保留该模块的全部通用属性。
     */
    @Override
    public boolean setModuleCustomData(ResourceLocation moduleId, CompoundTag customData) {
        if (!ghostModules.setCustomData(moduleId, customData)) return false;
        if (wall != null && moduleId.equals(wall.shape()) && installation != null
                && !installation.layout(toItem(),wall.facing()).equals(wall)) onModuleBindingsChanged();
        return true;
    }

    /**
     * 修改模块复苏值，保留其他属性。
     */
    @Override
    public boolean setRevival(ResourceLocation moduleId, double revival) {
        return ghostModules.setRevival(moduleId, revival);
    }

    /**
     * 修改模块沉睡状态，保留其他属性。
     */
    @Override
    public boolean setSleeping(ResourceLocation moduleId, boolean sleeping) {
        return ghostModules.setSleeping(moduleId, sleeping);
    }

    /**
     * 修改模块死机状态，保留其他属性。
     */
    @Override
    public boolean setDeadlocked(ResourceLocation moduleId, boolean deadlocked) {
        return ghostModules.setDeadlocked(moduleId, deadlocked);
    }

    /**
     * 校验灵异属性数值。
     *
     * 当前阶段统一要求数值有限且非负。
     */
    private static boolean isValidValue(double value) {
        return Double.isFinite(value) && value >= 0.0D;
    }

    /**
     * 安装模块或更新强度。
     */
    @Override
    public boolean addModule(ResourceLocation moduleId, double intensity) {
        boolean changed = ghostModules.addModule(moduleId, intensity);

        if (changed) {
            refreshModuleBindings();
            syncModuleSounds();
        }

        return changed;
    }

    /**
     * 移除指定模块。
     */
    @Override
    public boolean removeModule(ResourceLocation moduleId) {
        boolean changed = ghostModules.removeModule(moduleId);

        if (changed) {
            refreshModuleBindings();
            syncModuleSounds();
        }

        return changed;
    }

    /**
     * 实体移除前注销声音并释放各模块的运行时资源，随后交给原版移除流程。
     */
    @Override
    public void remove(RemovalReason reason) {
        if (!level().isClientSide) {
            // 主动停止任务后再释放模块资源，不能把 stop 留给已卸载实体的下一次 AI tick。
            moduleGoals.values().forEach(goals -> goals.forEach(goalSelector::removeGoal));
            moduleGoals.clear();
            GhostModuleSoundManager.unregisterEntityHost(this);
            for (var entry : List.copyOf(getModules())) {
                GhostModule module = GhostModuleRegistry.get(entry.id());
                if (module != null) GhostModuleGoals.detach(module, this);
            }
        }

        if (reason.shouldDestroy() && installation != null && level() instanceof ServerLevel server)
            installation.removed(server,this);
        super.remove(reason);
    }

    /**
     * 修改模块强度。
     */
    @Override
    public boolean setIntensity(ResourceLocation moduleId, double intensity) {
        return ghostModules.setIntensity(moduleId, intensity);
    }

    /**
     * 检查强度是否为有限的非负数，拒绝 NaN、无穷大和负值。
     */
    private static boolean isValidIntensity(double intensity) {
        return Double.isFinite(intensity) && intensity >= 0.0D;
    }

    /** 身体身份随实际主导者变化，空壳保留通用身份。 */
    public ResourceLocation getGhostId() {
        var leader = control().module();
        return leader != null ? leader : ResourceLocation.fromNamespaceAndPath(MODID,"modular_ghost");
    }

    /** 宿主不补移动目标。游荡和追逐诱饵由模块规则显式申请，统一经过睡眠和身体控制裁决。 */
    @Override protected void registerGoals() {}

    /**
     * 取当前全部模块本质强度的最大值作为实体的对外灵异强度。
     * 空模块列表返回零，不按安装顺序选择某个模块。
     */
    @Override public double getSupernaturalStrength() {
        return getModules().stream().mapToDouble(GhostModuleData.Entry::essence).max().orElse(0);
    }

    /** 返回本模块受到的外来关系，不在实体内维护钉住布尔量。 */
    @Override public GhostSuppressionState suppression(ResourceLocation module) {
        return GhostPersistentSuppression.protect(this, GhostAttachments.suppression(this, module).merge(
                GhostSoundSuppression.state(this, module)).merge(GhostModuleCombatState.attackSuppression(this, module))
                .merge(GhostPersistentSuppression.state(this, module, moduleEssence(module))));
    }

    /**
     * 判断实体是否应整体停止自主行为。
     * 每个模块独立查询持续压制；没有任何模块允许自主行动时整体停止。
     */
    @Override public boolean isSupernaturallyStunned() {
        return !getModules().isEmpty() && getModules().stream().noneMatch(
                e -> GhostModuleCombatState.available(e) && suppression(e.id()).canAct());
    }

    /**
     * 停止当前导航，清除攻击目标和攻击姿态。
     * 用于受限或死机后的行动收尾，不直接改写实体速度。
     */
    private void stopGhostMovement() {
        getNavigation().stop();
        setTarget(null);
        setAggressive(false);
    }

    /**
     * 推进实体 AI 生命周期，并在受限状态下维护行动停止与相关状态。
     */
    @Override public void aiStep() {
        super.aiStep();
        if (!level().isClientSide) {
            // 压制只停止行动，不能停止状态推进和环境事实观察。
            tickGhostAI();
            syncShape();
            if (isSupernaturallyStunned()) stopGhostMovement();
        }
    }

    /**
     * 查询统一目标策略，判断当前厉鬼能否探测指定玩家。
     */
    public boolean canDetectPlayer(Player player) {
        return GhostAvoidanceSystem.canDetect(this, player);
    }

    /**
     * 查询统一目标策略，判断当前厉鬼是否允许袭击指定玩家。
     */
    public boolean canAttackPlayer(Player player) {
        return GhostAvoidanceSystem.canAttack(this, player);
    }

    /**
     * 读取玩家在统一目标策略中的优先级，供目标选择比较。
     */
    public int getPlayerTargetPriority(Player player) {
        return GhostAvoidanceSystem.getTargetPriority(this, player);
    }

    /**
     * 声明实体的远距离自动清除策略。
     */
    @Override public boolean removeWhenFarAway(double distance) { return false; }

    /**
     * 声明实体是否需要自定义持久保留，供原版清除逻辑使用。
     */
    @Override public boolean requiresCustomPersistence() { return true; }

    /**
     * 声明和平难度下的自动消失策略。
     */
    @Override protected boolean shouldDespawnInPeaceful() { return false; }

    /**
     * 检查当前伤害来源是否应被实体免疫策略拦截。
     */
    @Override public boolean isInvulnerableTo(DamageSource source) {
        return SupernaturalCombatHandler.isInvulnerableTo(this, source);
    }

    /**
     * 处理玩家与模块化实体的交互，将符合条件的交互接入驾驭流程。
     */
    @Override public InteractionResult mobInteract(
            Player player, InteractionHand hand) {
        var result = GhostPossessionInteractionSystem.handle(this,player,hand);
        if (wall == null || result.consumesAction()) return result;
        if (player instanceof ServerPlayer user)
            GhostModuleRuntime.dispatch(this,new GhostUseEvent(user));
        return InteractionResult.sidedSuccess(level().isClientSide());
    }

    /**
     * 创建通用模块化实体的基础属性表，供实体类型注册使用。
     */
    public static AttributeSupplier.Builder createAttributes() {
        return Mob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, 20.0D)
                .add(Attributes.MOVEMENT_SPEED, 0.25D)
                .add(Attributes.FOLLOW_RANGE, 32.0D);
    }

    /**
     * 保存实体附加状态和模块数据，保证模块专属状态随存档持久化。
     */
    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        bodyItem.save(tag,registryAccess());
        if (wall != null) tag.put("WallMount",wall.save());

        ListTag modulesTag = new ListTag();

        for (GhostModuleData.Entry entry : ghostModules.getModules()) {
            CompoundTag moduleTag = new CompoundTag();

            moduleTag.putString(
                    NBT_MODULE_ID,
                    entry.id().toString()
            );

            moduleTag.putDouble(
                    NBT_MODULE_INTENSITY,
                    entry.intensity()
            );

            moduleTag.putDouble(
                    NBT_MODULE_REVIVAL,
                    entry.revival()
            );

            moduleTag.putBoolean(
                    NBT_MODULE_SLEEPING,
                    entry.manualSleeping()
            );

            moduleTag.putBoolean(
                    NBT_MODULE_DEADLOCKED,
                    entry.deadlocked()
            );

            moduleTag.put(
                    NBT_MODULE_CUSTOM_DATA,
                    entry.customData()
            );

            modulesTag.add(moduleTag);
        }

        tag.put(NBT_GHOST_MODULES, modulesTag);
    }

    /**
     * 读取实体附加状态与模块数据，并恢复所需的运行时绑定。
     */
    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        bodyItem.load(tag,registryAccess());
        readModules(tag);
        var mount = GhostWallMount.Layout.read(tag.getCompound("WallMount"));
        if (mount != null && GhostWallMount.of(toItem()) != null) installWall(toItem(),mount.facing());
        else LegacyGhostHosts.readMount(this,tag);
    }

    private void readModules(CompoundTag tag) {

        if (!tag.contains(NBT_GHOST_MODULES, Tag.TAG_LIST)) {
            refreshModuleBindings();
            return;
        }
        ghostModules.clear();

        ListTag modulesTag = tag.getList(
                NBT_GHOST_MODULES,
                Tag.TAG_COMPOUND
        );

        List<GhostModuleData.Entry> loadedModules = new ArrayList<>();

        for (int i = 0; i < modulesTag.size(); i++) {
            CompoundTag moduleTag = modulesTag.getCompound(i);

            ResourceLocation moduleId = ResourceLocation.tryParse(
                    moduleTag.getString(NBT_MODULE_ID)
            );

            if (moduleId == null) {
                continue;
            }

            double intensity = moduleTag.contains(
                    NBT_MODULE_INTENSITY,
                    Tag.TAG_DOUBLE
            )
                    ? moduleTag.getDouble(NBT_MODULE_INTENSITY)
                    : 1.0D;

            double revival = moduleTag.contains(
                    NBT_MODULE_REVIVAL,
                    Tag.TAG_DOUBLE
            )
                    ? moduleTag.getDouble(NBT_MODULE_REVIVAL)
                    : 0.0D;

            boolean sleeping = moduleTag.getBoolean(
                    NBT_MODULE_SLEEPING
            );

            boolean deadlocked = moduleTag.getBoolean(
                    NBT_MODULE_DEADLOCKED
            );

            CompoundTag customData = moduleTag.contains(
                    NBT_MODULE_CUSTOM_DATA,
                    Tag.TAG_COMPOUND
            )
                    ? moduleTag.getCompound(NBT_MODULE_CUSTOM_DATA)
                    : new CompoundTag();

            if (!Double.isFinite(intensity) || intensity < 0.0D
                    || !Double.isFinite(revival)) {
                continue;
            }

            loadedModules.add(
                    new GhostModuleData.Entry(
                            moduleId,
                            intensity,
                            revival,
                            sleeping || GhostModuleData.Entry.legacyManualSleep(moduleTag.getBoolean("sleeping"), revival, customData),
                            deadlocked,
                            customData
                    )
            );
        }

        ghostModules.loadEntries(loadedModules);
        // 兼容旧统一宿主存档：只迁移遗留死机字段，不覆盖模块现有强度、复苏和专属数据。
        if (tag.contains("QisPlan2SupernaturalStunTicks") || tag.contains("QisPlan2PermanentSupernaturalStun")) {
            int legacyTicks = Math.max(0, tag.getInt("QisPlan2SupernaturalStunTicks"));
            boolean legacyPermanent = tag.getBoolean("QisPlan2PermanentSupernaturalStun");
            for (var entry : List.copyOf(getModules())) {
                if (legacyTicks > 0) setRevival(entry.id(), com.qidate.qisplan2.ghost.module.GhostRevival.fromLegacySleep(entry.id(), entry.revival(), legacyTicks));
                if (legacyPermanent) setDeadlocked(entry.id(), true);
            }
        }
        refreshModuleBindings();

    }

    /** 装配完成后再绑定行为和声音，挂墙姿态也沿用这一流程。 */
    @Override public void onAddedToLevel() {
        super.onAddedToLevel();
        if (!level().isClientSide) {
            refreshModuleBindings();
            syncModuleSounds();
        }
    }

    /**
     * 推进模块化实体的灵异 AI，具体行为由已安装模块的适配器提供。
     */
    private void tickGhostAI() {
        refreshModuleGoals();
        // 保留现有的统一模块 Tick 事件
        GhostModuleRuntime.dispatch(this, new ModuleTickEvent());

        // 实体触碰检测只在服务端执行
        if (level().isClientSide) {
            return;
        }

        // 更新实体声音源的位置。
        syncModuleSounds();

        Set<UUID> currentTouchingEntities = new HashSet<>();

        for (LivingEntity target : level().getEntitiesOfClass(
                LivingEntity.class,
                getBoundingBox(),
                entity -> entity != this
                        && entity.isAlive()
                        && !entity.isSpectator()
        )) {
            UUID targetId = target.getUUID();
            currentTouchingEntities.add(targetId);

            // 每 tick 报告真实接触时长；事件阶段保留进入语义，避免不可触规则重复袭击。
            boolean beginning = touchingEntities.add(targetId);
            GhostContactEvents.sample(this, target);
        }

        // 目标离开碰撞范围后，允许下一次接触重新触发
        touchingEntities.retainAll(currentTouchingEntities);
    }
}
