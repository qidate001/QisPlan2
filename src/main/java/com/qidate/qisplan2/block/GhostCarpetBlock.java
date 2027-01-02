package com.qidate.qisplan2.block;

import com.qidate.qisplan2.ghost.module.host.attachment.GhostAttachments;

import net.minecraft.core.BlockPos;
import java.util.List;
import com.qidate.qisplan2.ghost.module.GhostModuleHost;
import com.qidate.qisplan2.ghost.module.host.painting.PaintingCapture;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import com.qidate.qisplan2.ghost.module.data.GhostModuleData;
import com.qidate.qisplan2.ghost.module.implementation.GhostCarpetModule;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SimpleWaterloggedBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

public class GhostCarpetBlock extends Block
        implements SimpleWaterloggedBlock, GhostModuleHost {

    /** 静态定义只声明模块；不在全局 Block 对象中保存任何目标进度。 */
    private static final List<GhostModuleData.Entry> MODULES =
            List.of(new GhostModuleData.Entry(GhostCarpetModule.ID, new GhostCarpetModule().getInitialData().intensity()));

    /** 返回静态模块配置；不需要新增 BlockEntity。 */
    @Override public List<GhostModuleData.Entry> getModules() { return MODULES; }

    /** 静态定义不承接复苏刺激；目标接触进度由关系状态适配器保存。 */
    @Override public boolean allowsAbilityRevivalStimulation() { return false; }

    /**
     * 水logged状态
     */
    public static final BooleanProperty WATERLOGGED =
            BlockStateProperties.WATERLOGGED;

    /**
     * 鬼地毯形状
     *
     * 高度只有 1/16 方块。
     */
    private static final VoxelShape SHAPE =
            Block.box(
                    0,
                    0,
                    0,
                    16,
                    1,
                    16
            );

    /** 创建静态模块地毯并初始化含水状态；接触规则由模块运行时处理。 */
    public GhostCarpetBlock(
            BlockBehaviour.Properties properties
    ) {
        super(properties);

        /*
         * 默认状态：
         * 不含水。
         */
        registerDefaultState(
                stateDefinition
                        .any()
                        .setValue(
                                WATERLOGGED,
                                false
                        )
        );
    }

    /**
     * 注册 BlockState 属性。
     */
    @Override
    protected void createBlockStateDefinition(
            StateDefinition.Builder<Block, BlockState> builder
    ) {
        builder.add(WATERLOGGED);
    }

    /**
     * 鬼地毯的形状。
     */
    @Override
    protected VoxelShape getShape(
            BlockState state,
            BlockGetter level,
            BlockPos pos,
            CollisionContext context
    ) {
        return SHAPE;
    }

    /**
     * 放置时检查当前位置是否有水。
     *
     * 如果有水：
     * ghost_carpet[waterlogged=true]
     *
     * 而不是被水直接替换。
     */
    @Override
    public BlockState getStateForPlacement(
            BlockPlaceContext context
    ) {
        FluidState fluidState =
                context.getLevel().getFluidState(
                        context.getClickedPos()
                );

        return defaultBlockState()
                .setValue(
                        WATERLOGGED,
                        fluidState.getType() == Fluids.WATER
                );
    }

    /**
     * 返回鬼地毯当前位置的流体状态。
     *
     * waterlogged 时，这个位置同时存在水。
     */
    @Override
    protected FluidState getFluidState(
            BlockState state
    ) {
        if (state.getValue(WATERLOGGED)) {
            return Fluids.WATER.getSource(false);
        }

        return super.getFluidState(state);
    }

    /**
     * 邻居方块变化时保持水logged状态。
     */
    @Override
    protected BlockState updateShape(
            BlockState state,
            Direction direction,
            BlockState neighborState,
            LevelAccessor level,
            BlockPos pos,
            BlockPos neighborPos
    ) {
        if (state.getValue(WATERLOGGED)) {
            level.scheduleTick(
                    pos,
                    Fluids.WATER,
                    Fluids.WATER.getTickDelay(level)
            );
        }

        return super.updateShape(
                state,
                direction,
                neighborState,
                level,
                pos,
                neighborPos
        );
    }

    /**
     * 方块被放置时检查是否需要下落。
     */
    @Override
    protected void onPlace(
            BlockState state,
            Level level,
            BlockPos pos,
            BlockState oldState,
            boolean movedByPiston
    ) {
        super.onPlace(
                state,
                level,
                pos,
                oldState,
                movedByPiston
        );

        checkFall(level, pos, state);
    }

    /**
     * 邻居方块发生变化时检查是否需要下落。
     */
    @Override
    protected void neighborChanged(
            BlockState state,
            Level level,
            BlockPos pos,
            Block block,
            BlockPos neighborPos,
            boolean movedByPiston
    ) {
        super.neighborChanged(
                state,
                level,
                pos,
                block,
                neighborPos,
                movedByPiston
        );

        checkFall(level, pos, state);
    }

    /**
     * 检查鬼地毯下方是否有支撑。
     */
    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        checkFall(level, pos, state);
    }

    private void checkFall(
            Level level,
            BlockPos pos,
            BlockState state
    ) {
        if (level.isClientSide()) {
            return;
        }

        BlockPos below = pos.below();

        if (canFallThrough(level, below)) {
            // 入画自上而下搬运，地板可能要等若干 tick 才能到位。
            if (level instanceof ServerLevel server && PaintingCapture.awaitingSupport(server, pos)) {
                level.scheduleTick(pos, this, 2);
                return;
            }

            FallingBlockEntity.fall(
                    level,
                    pos,
                    state
            );
        }
    }

    /**
     * 判断下面的方块是否允许鬼地毯掉落。
     */
    private static boolean canFallThrough(
            Level level,
            BlockPos pos
    ) {
        BlockState state = level.getBlockState(pos);

        return state.isAir() || !state.getFluidState().isEmpty();
    }

    /**
     * 鬼地毯不能被流体替换。
     */
    @Override
    protected boolean canBeReplaced(
            BlockState state,
            Fluid fluid
    ) {
        return false;
    }

    /**
     * 鬼地毯无法被正常挖掘。
     */
    @Override
    public float getDestroyProgress(
            BlockState state,
            Player player,
            BlockGetter level,
            BlockPos pos
    ) {
        return 0.0F;
    }

    /** 静态宿主消失时返还独立附着物，避免同坐标的新方块继承旧关系。 */
    @Override protected void onRemove(net.minecraft.world.level.block.state.BlockState state,
            net.minecraft.world.level.Level level, net.minecraft.core.BlockPos pos,
            net.minecraft.world.level.block.state.BlockState next, boolean moving) {
        if (!next.is(this) && level instanceof net.minecraft.server.level.ServerLevel server)
            GhostAttachments.recoverBlock(server,pos,null);
        super.onRemove(state,level,pos,next,moving);
    }
}
