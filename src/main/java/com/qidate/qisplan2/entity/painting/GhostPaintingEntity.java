package com.qidate.qisplan2.entity.painting;

import com.qidate.qisplan2.core.ModDataComponents;
import com.qidate.qisplan2.core.ModItems;
import com.qidate.qisplan2.entity.ModularGhostEntity;
import com.qidate.qisplan2.ghost.bearing.HostComposition;
import com.qidate.qisplan2.ghost.module.GhostModuleRuntime;
import com.qidate.qisplan2.ghost.module.event.GhostUseEvent;
import com.qidate.qisplan2.ghost.module.host.attachment.GhostAttachedItemSnapshot;
import com.qidate.qisplan2.ghost.module.host.attachment.GhostAttachments;
import com.qidate.qisplan2.ghost.module.host.item.GhostItemData;
import com.qidate.qisplan2.ghost.module.host.painting.PaintingService;
import com.qidate.qisplan2.ghost.module.host.painting.PaintingWorlds;
import com.qidate.qisplan2.ghost.module.implementation.painting.GhostPaintingModule;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/** 固定在墙上的厉鬼。实体继承统一的模块、压制、驾驭和存档生命周期。 */
public final class GhostPaintingEntity extends ModularGhostEntity {
    private static final EntityDataAccessor<String> PAINTING =
            SynchedEntityData.defineId(GhostPaintingEntity.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<Direction> FACING =
            SynchedEntityData.defineId(GhostPaintingEntity.class, EntityDataSerializers.DIRECTION);
    private static final String STACK = "PaintingStack";
    private ResourceLocation cachedId;
    private GhostPaintingVariant cachedVariant;
    // 只保留名称、进出口标志等物品组件。活跃模块只存在于父类容器中。
    private ItemStack shell = ItemStack.EMPTY;

    public GhostPaintingEntity(EntityType<? extends GhostPaintingEntity> type, Level level) {
        super(type, level, HostComposition.UNIVERSAL, List.of(GhostPaintingModule.ticket("city")));
        blocksBuilding = false;
        setNoGravity(true);
        setNoAi(true);
    }

    /** 手动挂画和能力生成共用同一入口。先确定画幅，再把墙面锚点换算成实体中心。 */
    public void place(BlockPos anchor, Direction facing, ItemStack stack) {
        if (stack.isEmpty() || !facing.getAxis().isHorizontal()) throw new IllegalArgumentException("Invalid painting");
        shell = withoutModules(stack);
        setPaintingId(GhostPaintingVariants.of(stack));
        restoreModuleSnapshot(GhostItemData.getModules(stack));
        setFacing(facing);
        setPos(center(anchor, facing, getVariant()));
    }

    private static ItemStack withoutModules(ItemStack stack) {
        var copy = stack.copyWithCount(1);
        copy.remove(ModDataComponents.GHOST_MODULES.get());
        return copy;
    }

    /** 收画时从实体导出最新状态。显式空列表也要写出，避免默认物品补回已移除的模块。 */
    public ItemStack toItem() {
        var stack = shell.isEmpty() ? new ItemStack(ModItems.GHOST_PAINTING.get()) : shell.copy();
        stack.set(ModDataComponents.GHOST_MODULES.get(), getModules());
        CustomData.update(DataComponents.CUSTOM_DATA, stack,
                tag -> tag.putString(GhostPaintingVariants.TAG, getPaintingId().toString()));
        return stack;
    }

    public boolean isExit() {
        return !shell.isEmpty() && shell.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY)
                .copyTag().getBoolean(PaintingService.EXIT);
    }

    @Override protected void onModuleBindingsChanged() {
        if (level().isClientSide()) return;
        setPaintingId(GhostPaintingVariants.of(getModules(), getPaintingId()));
        if (isAddedToLevel() && isExit() && level() instanceof ServerLevel server) {
            PaintingWorlds.get(server.getServer()).forget(getUUID());
            PaintingService.registerExit(server, this);
        }
    }

    @Override public boolean setModuleCustomData(ResourceLocation id, CompoundTag data) {
        if (!super.setModuleCustomData(id, data)) return false;
        if (id.equals(GhostPaintingModule.ID) && !GhostPaintingVariants.of(getModules(), getPaintingId()).equals(getPaintingId()))
            onModuleBindingsChanged();
        return true;
    }

    @Override public InteractionResult mobInteract(Player player, InteractionHand hand) {
        var possession = super.mobInteract(player, hand);
        if (possession.consumesAction()) return possession;
        if (player instanceof ServerPlayer user) GhostModuleRuntime.dispatch(this, new GhostUseEvent(user));
        return InteractionResult.sidedSuccess(level().isClientSide());
    }

    @Override public void remove(RemovalReason reason) {
        if (reason.shouldDestroy() && level() instanceof ServerLevel server && isExit())
            PaintingWorlds.get(server.getServer()).forget(getUUID());
        super.remove(reason);
    }

    @Override public boolean skipAttackInteraction(Entity attacker) {
        if (!(attacker instanceof Player player) || !player.isCreative()) return false;
        if (!level().isClientSide()) {
            GhostAttachments.recover(this, player);
            discard();
        }
        return true;
    }

    // 只冻结物理移动，父类 aiStep 继续推进规则、压制与沉睡。
    @Override protected void registerGoals() {}
    @Override public boolean isPushable() { return false; }
    @Override public boolean isPushedByFluid() { return false; }
    @Override public boolean canBeLeashed() { return false; }
    @Override protected boolean canRide(Entity vehicle) { return false; }
    @Override protected void pushEntities() {}
    @Override public void move(MoverType type, Vec3 movement) {}
    @Override public void travel(Vec3 movement) { setDeltaMovement(Vec3.ZERO); }
    @Override protected void checkInsideBlocks() {}

    public ResourceLocation getPaintingId() {
        if (cachedId == null) cachedId = ResourceLocation.parse(entityData.get(PAINTING));
        return cachedId;
    }

    public GhostPaintingVariant getVariant() {
        if (cachedVariant == null) cachedVariant = GhostPaintingVariants.get(getPaintingId());
        return cachedVariant;
    }

    private void setPaintingId(ResourceLocation id) {
        entityData.set(PAINTING, id.toString());
    }

    public Direction getFacing() { return entityData.get(FACING); }
    @Override public Direction getDirection() { return getFacing(); }

    private void setFacing(Direction facing) {
        if (facing == null || !facing.getAxis().isHorizontal()) facing = Direction.NORTH;
        entityData.set(FACING, facing);
        setYRot(facing.toYRot());
        yRotO = getYRot();
    }

    private static Vec3 center(BlockPos pos, Direction facing, GhostPaintingVariant variant) {
        return Vec3.atCenterOf(pos).relative(facing, -.46875)
                .relative(facing.getCounterClockWise(), variant.width() % 2 == 0 ? .5 : 0)
                .relative(Direction.UP, variant.height() % 2 == 0 ? .5 : 0);
    }

    @Override protected AABB makeBoundingBox() {
        var variant = getVariant();
        boolean alongX = getFacing().getAxis() == Direction.Axis.X;
        return AABB.ofSize(position(), alongX ? .0625 : variant.width(), variant.height(),
                alongX ? variant.width() : .0625);
    }

    @Override protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(PAINTING, GhostPaintingVariants.LANDSCAPE.toString());
        builder.define(FACING, Direction.SOUTH);
    }

    @Override public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (key.equals(PAINTING) || key.equals(FACING)) {
            cachedId = null;
            cachedVariant = null;
            setBoundingBox(makeBoundingBox());
        }
    }

    @Override public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        if (!shell.isEmpty()) tag.put(STACK, GhostAttachedItemSnapshot.save(shell, registryAccess()));
        tag.putString("Facing", getFacing().getName());
        tag.putString("Painting", getPaintingId().toString());
    }

    @Override public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        setNoGravity(true);
        setNoAi(true);
        setFacing(Direction.byName(tag.getString("Facing")));
        var previous = ResourceLocation.tryParse(tag.getString("Painting"));
        if (previous == null) previous = GhostPaintingVariants.LANDSCAPE;
        var stack = tag.contains(STACK) ? GhostAttachedItemSnapshot.restore(tag.getCompound(STACK), registryAccess()) : ItemStack.EMPTY;
        shell = stack.isEmpty() ? ItemStack.EMPTY : withoutModules(stack);
        if (!tag.contains(NBT_GHOST_MODULES, Tag.TAG_LIST)) {
            // 旧 HangingEntity 的模块随物品快照保存。更早的无快照画框按原画面恢复为衍生入口。
            if (!stack.isEmpty()) restoreModuleSnapshot(GhostItemData.getModules(stack));
            else {
                String key = previous.getPath().matches("(core|city|w_[0-9]+)_(horizontal|vertical)")
                        ? GhostPaintingVariants.world(previous) : "city";
                restoreModuleSnapshot(List.of(GhostPaintingModule.ticket(key)));
            }
        }
        setPaintingId(GhostPaintingVariants.of(getModules(), previous));
        if (tag.contains("TileX") && tag.contains("TileY") && tag.contains("TileZ")) {
            var anchor = new BlockPos(tag.getInt("TileX"), tag.getInt("TileY"), tag.getInt("TileZ"));
            if (anchor.closerThan(blockPosition(), 16)) setPos(center(anchor, getFacing(), getVariant()));
        }
    }
}
