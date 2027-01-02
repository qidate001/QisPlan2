package com.qidate.qisplan2.block;

import com.qidate.qisplan2.ghost.module.host.attachment.GhostAttachments;

import com.mojang.serialization.MapCodec;
import com.qidate.qisplan2.block.entity.ModularGhostBlockEntity;
import com.qidate.qisplan2.core.ModBlocks;
import com.qidate.qisplan2.ghost.module.host.GhostFormInteractions;
import com.qidate.qisplan2.ghost.module.host.block.GhostBlockDataLocator;
import com.qidate.qisplan2.item.GhostPreset;
import net.minecraft.core.*;
import net.minecraft.server.level.*;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.*;
import java.util.List;

/** 单一动态方块。状态只描述可见外壳及空间结构，模块列表保存在主格。 */
public final class ModularGhostBlock extends BaseEntityBlock implements GhostBlockDataLocator {
    public static final MapCodec<ModularGhostBlock> CODEC = simpleCodec(ModularGhostBlock::new);
    public static final Property<GhostPreset> SHELL = new GhostShellProperty();
    public static final DirectionProperty FACING = DoorBlock.FACING;
    public static final EnumProperty<DoubleBlockHalf> HALF = DoorBlock.HALF;
    public static final BooleanProperty OPEN = DoorBlock.OPEN, POWERED = DoorBlock.POWERED;
    public static final EnumProperty<DoorHingeSide> HINGE = DoorBlock.HINGE;

    public ModularGhostBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(SHELL, GhostPreset.EMPTY_BLOCK).setValue(FACING, Direction.NORTH)
                .setValue(HALF, DoubleBlockHalf.LOWER).setValue(HINGE, DoorHingeSide.LEFT)
                .setValue(OPEN, false).setValue(POWERED, false));
    }
    @Override protected MapCodec<ModularGhostBlock> codec() { return CODEC; }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(SHELL, FACING, HALF, OPEN, POWERED, HINGE);
    }
    @Override protected RenderShape getRenderShape(BlockState state) {
        return state.getValue(SHELL).block().renderShape();
    }
    public static boolean ghostDoor(BlockState state) {
        return state.getBlock() instanceof ModularGhostBlock && state.getValue(SHELL).block().hinged();
    }
    public static boolean door(BlockState state) { return state.getBlock() instanceof DoorBlock || ghostDoor(state); }

    /** 外壳提供延伸方向，主副格共用 HALF，保证每个结构只驱动一次规则。 */
    public static boolean primary(BlockState state) {
        return !state.getValue(SHELL).paired() || state.getValue(HALF) == DoubleBlockHalf.LOWER;
    }
    private static Direction second(BlockState state) {
        return state.getValue(SHELL).block().extension(state.getValue(FACING));
    }
    private static BlockPos partner(BlockPos pos, BlockState state) {
        return pos.relative(primary(state) ? second(state) : second(state).getOpposite());
    }
    private boolean matches(BlockState state, BlockState other) {
        return other.is(this) && other.getValue(SHELL) == state.getValue(SHELL)
                && other.getValue(FACING) == state.getValue(FACING) && primary(state) != primary(other);
    }
    @Override public BlockPos ghostDataPosition(BlockGetter level, BlockPos pos, BlockState state) {
        if (primary(state)) return pos;
        var main = partner(pos, state);
        return matches(state, level.getBlockState(main)) ? main : null;
    }
    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return primary(state) ? new ModularGhostBlockEntity(pos, state) : null;
    }
    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        if (!(level instanceof ServerLevel server) || !primary(state)) return null;
        return createTickerHelper(type, ModBlocks.MODULAR_GHOST_BLOCK_ENTITY.get(),
                (world, pos, current, entity)->entity.tickModules(server));
    }
    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        var shell = GhostPreset.of(context.getItemInHand());
        if (!shell.placeable()) return null;
        var pos = context.getClickedPos();
        var level = context.getLevel();
        var facing = shell.block().facing(context.getHorizontalDirection());
        var state = defaultBlockState().setValue(SHELL, shell).setValue(FACING, facing);
        if (shell.paired()) {
            var other = partner(pos, state);
            if (level.isOutsideBuildHeight(other) || !level.getWorldBorder().isWithinBounds(other)
                    || !level.getBlockState(other).canBeReplaced(context)) return null;
        }
        state = shell.block().prepare(state, context);
        return state != null && state.canSurvive(level, pos) ? state : null;
    }
    @Override protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        if (!primary(state)) return ghostDataPosition(level, pos, state) != null;
        return state.getValue(SHELL).block().supported(level, pos, state.getValue(FACING));
    }
    @Override public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (!primary(state)) return;
        if (state.getValue(SHELL).paired())
            level.setBlock(partner(pos, state), state.setValue(HALF, DoubleBlockHalf.UPPER), UPDATE_ALL);
        if (!(level instanceof ServerLevel) || !(level.getBlockEntity(pos) instanceof ModularGhostBlockEntity host)) return;
        host.installBody(stack,true);
    }
    @Override protected BlockState updateShape(BlockState state, Direction side, BlockState neighbor, LevelAccessor level,
                                               BlockPos pos, BlockPos neighborPos) {
        if (!primary(state) && !state.canSurvive(level, pos)) return Blocks.AIR.defaultBlockState();
        return super.updateShape(state, side, neighbor, level, pos, neighborPos);
    }
    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return state.getValue(SHELL).block().shape(state, level, pos, context);
    }
    @Override protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return state.getValue(SHELL).block().collides() ? getShape(state, level, pos, ctx) : Shapes.empty();
    }
    @Override public boolean canEntityDestroy(BlockState state, BlockGetter level, BlockPos pos,
                                              net.minecraft.world.entity.Entity entity) { return false; }
    @Override public void onBlockExploded(BlockState state, Level level, BlockPos pos, Explosion explosion) {}
    @Override public float getExplosionResistance(BlockState state, BlockGetter level, BlockPos pos, Explosion explosion) {
        return 3600000;
    }
    @Override protected float getDestroyProgress(BlockState state, Player player, BlockGetter level, BlockPos pos) {
        if (!player.isCreative()) return 0;
        return super.getDestroyProgress(state, player, level, pos);
    }
    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        var main = ghostDataPosition(level, pos, state);
        if (main == null) return InteractionResult.PASS;
        var shell = state.getValue(SHELL).block();
        if (!shell.accepts(state, pos, player)) return InteractionResult.PASS;
        if (!(player instanceof ServerPlayer user)) return InteractionResult.SUCCESS;
        if (!(level.getBlockEntity(main) instanceof ModularGhostBlockEntity host)) return InteractionResult.PASS;
        if (!GhostFormInteractions.interact(user,net.minecraft.world.InteractionHand.MAIN_HAND,null,pos))
            return InteractionResult.PASS;
        return InteractionResult.CONSUME;
    }
    @Override protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block block, BlockPos from, boolean moving) {
        if (!(level instanceof ServerLevel server)) return;
        var main = ghostDataPosition(level, pos, state);
        if (main != null) state.getValue(SHELL).block().neighborChanged(server, main, state);
    }

    /** 拆除副格时由主格提供掉落，创造模式预先无掉落移除主格。 */
    @Override public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        if (!level.isClientSide && !primary(state) && player.isCreative()) {
            var main = ghostDataPosition(level, pos, state);
            if (main != null) level.destroyBlock(main, false);
        }
        return super.playerWillDestroy(level, pos, state, player);
    }
    @Override protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState replacement, boolean moving) {
        if (level instanceof ServerLevel server && (!replacement.is(this) || replacement.getValue(SHELL) != state.getValue(SHELL))) {
            var shell = state.getValue(SHELL);
            if (primary(state)) {
                GhostAttachments.recoverBlock(server,pos,null);
                shell.block().removed(server, pos);
            }
            // 替换为同注册名的另一种外壳时，原版不会自动丢弃旧方块实体。
            if (replacement.is(this)) level.removeBlockEntity(pos);
            if (shell.paired()) {
                var other = partner(pos, state);
                if (matches(state, level.getBlockState(other))) level.destroyBlock(other, !primary(state));
            }
        }
        super.onRemove(state, level, pos, replacement, moving);
    }
    @Override protected List<ItemStack> getDrops(BlockState state, LootParams.Builder params) {
        if (!primary(state)) return List.of();
        var shell = state.getValue(SHELL);
        return List.of(params.getOptionalParameter(LootContextParams.BLOCK_ENTITY) instanceof ModularGhostBlockEntity host
                ? host.toItem() : shell.stack(List.of()));
    }
    @Override public ItemStack getCloneItemStack(BlockState state, net.minecraft.world.phys.HitResult hit,
            LevelReader world, BlockPos pos, Player player) {
        var main = ghostDataPosition(world, pos, state);
        var shell = state.getValue(SHELL);
        return main != null && world.getBlockEntity(main) instanceof ModularGhostBlockEntity host
                ? host.toItem() : shell.stack(List.of());
    }
}
