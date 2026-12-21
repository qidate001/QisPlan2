package com.qidate.qisplan2.block;

import com.qidate.qisplan2.block.entity.MonitoringPoleBlockEntity;
import com.qidate.qisplan2.core.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** 整杆只有底座持有方块实体和掉落表，杆身只提供物理占位。 */
public final class MonitoringPoleBlock extends Block implements EntityBlock {
    public static final int HEIGHT=7;
    public static final DirectionProperty FACING=BlockStateProperties.HORIZONTAL_FACING;
    private static final VoxelShape SHAFT=box(6,0,6,10,16,10);
    private static final VoxelShape FOOT=net.minecraft.world.phys.shapes.Shapes.or(box(3,0,3,13,1,13),SHAFT);


    public MonitoringPoleBlock(Properties properties){
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING,Direction.NORTH));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> builder){
        builder.add(FACING);
    }

    @Override public BlockEntity newBlockEntity(BlockPos pos,BlockState state){
        return new MonitoringPoleBlockEntity(pos,state);
    }

    @Override protected RenderShape getRenderShape(BlockState state){return RenderShape.ENTITYBLOCK_ANIMATED;}
    @Override protected VoxelShape getShape(BlockState state,BlockGetter level,BlockPos pos,CollisionContext context){return FOOT;}

    @Override protected boolean canSurvive(BlockState state,LevelReader level,BlockPos pos){
        return level.getBlockState(pos.below()).isFaceSturdy(level,pos.below(),Direction.UP);
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext context){
        var level=context.getLevel();
        var base=context.getClickedPos();
        var state=defaultBlockState().setValue(FACING,context.getHorizontalDirection().getOpposite());
        if(base.getY()+HEIGHT>level.getMaxBuildHeight() || !state.canSurvive(level,base))return null;
        for(int i=1;i<HEIGHT;i++){
            var pos=base.above(i);
            var old=level.getBlockState(pos);
            if(!old.canBeReplaced(context) || !old.getFluidState().isEmpty()
                    || !level.isUnobstructed(section(state,i),pos,CollisionContext.empty()))return null;
        }
        return state;
    }

    private static BlockState section(BlockState base,int index){
        return ModBlocks.MONITORING_POLE_SECTION.get().defaultBlockState()
                .setValue(Section.INDEX,index).setValue(FACING,base.getValue(FACING));
    }

    @Override public void setPlacedBy(Level level,BlockPos pos,BlockState state,LivingEntity placer,ItemStack stack){
        for(int i=1;i<HEIGHT;i++)level.setBlock(pos.above(i),section(state,i),UPDATE_ALL);
    }

    @Override protected BlockState updateShape(BlockState state,Direction side,BlockState neighbor,LevelAccessor level,BlockPos pos,BlockPos other){
        if(side==Direction.DOWN && !state.canSurvive(level,pos) || side==Direction.UP && neighbor!=section(state,1))
            return Blocks.AIR.defaultBlockState();
        return state;
    }

    public static final class Section extends Block {
        static final IntegerProperty INDEX=IntegerProperty.create("segment",1,HEIGHT-1);

        public Section(Properties properties){super(properties);}
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> builder){
            builder.add(INDEX,FACING);
        }

        @Override protected RenderShape getRenderShape(BlockState state){return RenderShape.INVISIBLE;}
        @Override protected VoxelShape getShape(BlockState state,BlockGetter level,BlockPos pos,CollisionContext context){
            int index=state.getValue(INDEX);
            if(index==1)return attachment(state,9,16,4,7);
            if(index==2)return attachment(state,0,9,4,7);
            if(index<HEIGHT-1)return SHAFT;
            return attachment(state,3,15,3,13);
        }

        private static VoxelShape attachment(BlockState state,int bottom,int top,int halfWidth,int reach){
            int low=8-halfWidth,high=8+halfWidth;
            var part=switch(state.getValue(FACING)){
                case NORTH -> box(low,bottom,8-reach,high,top,11);
                case SOUTH -> box(low,bottom,5,high,top,8+reach);
                case EAST -> box(5,bottom,low,8+reach,top,high);
                default -> box(8-reach,bottom,low,11,top,high);
            };
            var stem=state.getValue(INDEX)==HEIGHT-1?box(6,0,6,10,5,10):SHAFT;
            return net.minecraft.world.phys.shapes.Shapes.or(part,stem);
        }

        private static BlockState base(BlockState state){
            return ModBlocks.MONITORING_POLE.get().defaultBlockState().setValue(FACING,state.getValue(FACING));
        }

        @Override protected BlockState updateShape(BlockState state,Direction side,BlockState neighbor,LevelAccessor level,BlockPos pos,BlockPos other){
            int index=state.getValue(INDEX);
            if(side==Direction.DOWN && neighbor!=(index==1?base(state):section(state,index-1))
                    || side==Direction.UP && index<HEIGHT-1 && neighbor!=section(state,index+1))
                return Blocks.AIR.defaultBlockState();
            return state;
        }

        @Override public BlockState playerWillDestroy(Level level,BlockPos pos,BlockState state,Player player){
            if(!level.isClientSide && player.isCreative()){
                var foot=pos.below(state.getValue(INDEX));
                if(level.getBlockState(foot)==base(state))level.removeBlock(foot,false);
            }
            return super.playerWillDestroy(level,pos,state,player);
        }

        @Override public ItemStack getCloneItemStack(LevelReader level,BlockPos pos,BlockState state){
            return new ItemStack(ModBlocks.MONITORING_POLE_ITEM.get());
        }
    }
}
