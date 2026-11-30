package com.qidate.qisplan2.block;

import com.qidate.qisplan2.ghost.module.host.block.GhostBlockDataLocator;
import com.qidate.qisplan2.ghost.module.host.block.GhostBlockHosts;
import com.mojang.serialization.MapCodec;
import com.qidate.qisplan2.block.entity.GhostTombstoneBlockEntity;
import com.qidate.qisplan2.ghost.curse.CurseManager;
import com.qidate.qisplan2.ghost.module.implementation.tombstone.GhostTombstoneModuleCurse.Source;
import com.qidate.qisplan2.ghost.module.GhostModuleRuntime;
import com.qidate.qisplan2.ghost.module.event.GhostUseEvent;
import com.qidate.qisplan2.ghost.module.event.ModuleTickEvent;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

public class GhostTombstoneBlock
        extends HorizontalDirectionalBlock
        implements GhostBlockDataLocator, EntityBlock {

    /** 墓碑原本没有周期行为；下半部接入通用模块生命周期，以便沉睡能够自然恢复。 */
    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(
            Level level, BlockState state, BlockEntityType<T> type) {
        if (level.isClientSide() || state.getValue(PART) != Part.LOWER) return null;
        return (world, pos, current, block) -> {
            if (block instanceof GhostTombstoneBlockEntity tombstone)
                GhostModuleRuntime.dispatch(tombstone, new ModuleTickEvent());
        };
    }

    public static final MapCodec<GhostTombstoneBlock> CODEC =
            simpleCodec(GhostTombstoneBlock::new);

    public static final DirectionProperty FACING =
            BlockStateProperties.HORIZONTAL_FACING;

    public enum Part implements StringRepresentable {

        LOWER("lower"),
        UPPER("upper");

        private final String name;

        Part(String name) {
            this.name = name;
        }

        @Override
        public String getSerializedName() {
            return name;
        }
    }

    @Override
    public BlockEntity newBlockEntity(
            BlockPos pos,
            BlockState state
    ) {
        return new GhostTombstoneBlockEntity(
                pos,
                state
        );
    }

    public static final EnumProperty<Part> PART =
            EnumProperty.create(
                    "part",
                    Part.class
            );

    /*
     * 下半部分碰撞箱。
     *
     * 模型厚度：
     * Z = 2 ~ 4
     */
    private static final VoxelShape LOWER_NORTH_SHAPE =
            Shapes.box(
                    2.0 / 16.0,
                    0.0,
                    2.0 / 16.0,
                    14.0 / 16.0,
                    1.0,
                    4.0 / 16.0
            );

    private static final VoxelShape LOWER_SOUTH_SHAPE =
            Shapes.box(
                    2.0 / 16.0,
                    0.0,
                    12.0 / 16.0,
                    14.0 / 16.0,
                    1.0,
                    14.0 / 16.0
            );

    private static final VoxelShape LOWER_WEST_SHAPE =
            Shapes.box(
                    2.0 / 16.0,
                    0.0,
                    2.0 / 16.0,
                    4.0 / 16.0,
                    1.0,
                    14.0 / 16.0
            );

    private static final VoxelShape LOWER_EAST_SHAPE =
            Shapes.box(
                    12.0 / 16.0,
                    0.0,
                    2.0 / 16.0,
                    14.0 / 16.0,
                    1.0,
                    14.0 / 16.0
            );

    /*
     * 上半部分碰撞箱。
     *
     * 模型主体：
     * X = 2 ~ 14
     * Y = 0 ~ 13
     * Z = 2 ~ 4
     */
    private static final VoxelShape UPPER_NORTH_SHAPE =
            Shapes.box(
                    2.0 / 16.0,
                    0.0,
                    2.0 / 16.0,
                    14.0 / 16.0,
                    13.0 / 16.0,
                    4.0 / 16.0
            );

    private static final VoxelShape UPPER_SOUTH_SHAPE =
            Shapes.box(
                    2.0 / 16.0,
                    0.0,
                    12.0 / 16.0,
                    14.0 / 16.0,
                    13.0 / 16.0,
                    14.0 / 16.0
            );

    private static final VoxelShape UPPER_WEST_SHAPE =
            Shapes.box(
                    2.0 / 16.0,
                    0.0,
                    2.0 / 16.0,
                    4.0 / 16.0,
                    13.0 / 16.0,
                    14.0 / 16.0
            );

    private static final VoxelShape UPPER_EAST_SHAPE =
            Shapes.box(
                    12.0 / 16.0,
                    0.0,
                    2.0 / 16.0,
                    14.0 / 16.0,
                    13.0 / 16.0,
                    14.0 / 16.0
            );

    public GhostTombstoneBlock(
            BlockBehaviour.Properties properties
    ) {
        super(properties);

        registerDefaultState(
                stateDefinition.any()
                        .setValue(
                                FACING,
                                Direction.NORTH
                        )
                        .setValue(
                                PART,
                                Part.LOWER
                        )
        );
    }

    /**
     * 获取鬼墓碑数据实际存储的位置。
     *
     * 上半部分的 BlockEntity 不单独存数据，
     * 所有刻字统一存放在下半部分。
     */
    @Override public BlockPos ghostDataPosition(BlockGetter level,BlockPos pos,BlockState state){
        if(state.getValue(PART)==Part.LOWER)return pos;
        var lower=level.getBlockState(pos.below());
        return lower.is(this)&&lower.getValue(PART)==Part.LOWER&&lower.getValue(FACING)==state.getValue(FACING)?pos.below():null;
    }


    /**
     * 右键鬼墓碑。
     */
    @Override
    protected InteractionResult useWithoutItem(
            BlockState state,
            Level level,
            BlockPos pos,
            Player player,
            BlockHitResult hit
    ) {
        // 客户端只确认交互，不执行模块逻辑。
        if (level.isClientSide()) {
            return InteractionResult.SUCCESS;
        }

        if (!(player instanceof ServerPlayer)) {
            return InteractionResult.PASS;
        }

        // 上下两部分统一使用下半部分作为模块宿主。
        BlockPos dataPos = GhostBlockHosts.dataPosition(level,pos);
        if(dataPos==null)return InteractionResult.PASS;

        if (!(level.getBlockEntity(dataPos)
                instanceof GhostTombstoneBlockEntity blockEntity)) {
            return InteractionResult.PASS;
        }

        // 刻字规则完全交给宿主携带的模块。
        GhostModuleRuntime.dispatch(
                blockEntity,
                new GhostUseEvent(player)
        );

        return InteractionResult.SUCCESS;
    }

    @Override
    protected MapCodec<? extends HorizontalDirectionalBlock> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(
            StateDefinition.Builder<Block, BlockState> builder
    ) {
        builder.add(
                FACING,
                PART
        );
    }

    @Override
    public BlockState getStateForPlacement(
            BlockPlaceContext context
    ) {

        BlockPos pos =
                context.getClickedPos();

        BlockPos upperPos =
                pos.above();

        /*
         * 第二个方块放不下，
         * 整个墓碑就不允许放置。
         */
        if (!context.getLevel()
                .getBlockState(upperPos)
                .canBeReplaced(context)) {

            return null;
        }

        return defaultBlockState()
                .setValue(
                        FACING,
                        context.getHorizontalDirection()
                )
                .setValue(
                        PART,
                        Part.LOWER
                );
    }

    @Override
    public void setPlacedBy(
            Level level,
            BlockPos pos,
            BlockState state,
            LivingEntity placer,
            ItemStack stack
    ) {

        super.setPlacedBy(
                level,
                pos,
                state,
                placer,
                stack
        );

        if (level.isClientSide()) {
            return;
        }

        /*
         * 放置上半部分。
         */
        level.setBlock(
                pos.above(),
                state.setValue(
                        PART,
                        Part.UPPER
                ),
                3
        );

        if (level.getBlockEntity(pos)
                instanceof GhostTombstoneBlockEntity blockEntity) {

            blockEntity.ensureDefaultModule();
        }
    }

    private void destroyOtherHalf(
            Level level,
            BlockPos pos,
            BlockState state,
            boolean lower
    ) {

        BlockPos otherPos;

        if (lower) {
            otherPos = pos.above();
        } else {
            otherPos = pos.below();
        }

        BlockState otherState =
                level.getBlockState(
                        otherPos
                );

        if (otherState.is(this)) {

            level.destroyBlock(
                    otherPos,
                    false
            );
        }
    }

    @Override
    public VoxelShape getShape(
            BlockState state,
            BlockGetter level,
            BlockPos pos,
            CollisionContext context
    ) {

        boolean upper =
                state.getValue(PART)
                        == Part.UPPER;

        return switch (state.getValue(FACING)) {

            case SOUTH ->
                    upper
                            ? UPPER_SOUTH_SHAPE
                            : LOWER_SOUTH_SHAPE;

            case WEST ->
                    upper
                            ? UPPER_WEST_SHAPE
                            : LOWER_WEST_SHAPE;

            case EAST ->
                    upper
                            ? UPPER_EAST_SHAPE
                            : LOWER_EAST_SHAPE;

            default ->
                    upper
                            ? UPPER_NORTH_SHAPE
                            : LOWER_NORTH_SHAPE;
        };
    }

    @Override
    public BlockState playerWillDestroy(
            Level level,
            BlockPos pos,
            BlockState state,
            Player player
    ) {

        if (!level.isClientSide()) {

            /*
             * ========================================================
             * 清除对应的墓碑诅咒
             * ========================================================
             *
             * 无论破坏的是上半部分还是下半部分，
             * 都要找到真正保存墓碑数据的下半部分。
             */
            BlockPos dataPos =
                    GhostBlockHosts.dataPosition(level, pos);

            CurseManager.removeBySource(
                    level.getServer(),
                    curse -> {

                        if (!(curse.getSource()
                                instanceof Source source)) {
                            return false;
                        }

                        return source.dimension()
                                .equals(level.dimension())
                                && source.pos()
                                .equals(dataPos);
                    }
            );

            /*
             * ========================================================
             * 删除墓碑另一半
             * ========================================================
             */

            if (state.getValue(PART)
                    == Part.LOWER) {

                destroyOtherHalf(
                        level,
                        pos,
                        state,
                        true
                );

            } else {

                destroyOtherHalf(
                        level,
                        pos,
                        state,
                        false
                );
            }
        }

        return super.playerWillDestroy(
                level,
                pos,
                state,
                player
        );
    }
}