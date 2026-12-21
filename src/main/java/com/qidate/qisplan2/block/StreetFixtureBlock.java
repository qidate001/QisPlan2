package com.qidate.qisplan2.block;

import com.qidate.qisplan2.block.entity.StreetFixtureBlockEntity;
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
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.phys.shapes.*;

import java.util.ArrayList;
import java.util.List;

/** 一个设施仅在柱脚保存方块实体。其他占位按朝向反查柱脚，不需要额外的实体或 tick。 */
public final class StreetFixtureBlock extends Block implements EntityBlock {
    private static final DirectionProperty FACING=BlockStateProperties.HORIZONTAL_FACING;
    public final StreetFixture kind;

    public StreetFixtureBlock(Properties properties,StreetFixture kind){
        super(properties);
        this.kind=kind;
        registerDefaultState(defaultBlockState().setValue(FACING,Direction.NORTH));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> builder){builder.add(FACING);}
    @Override public BlockEntity newBlockEntity(BlockPos pos,BlockState state){return new StreetFixtureBlockEntity(pos,state);}
    @Override protected RenderShape getRenderShape(BlockState state){return RenderShape.ENTITYBLOCK_ANIMATED;}
    @Override protected VoxelShape getShape(BlockState state,BlockGetter level,BlockPos pos,CollisionContext context){
        return kind.shapes.get(BlockPos.ZERO);
    }

    @Override protected boolean canSurvive(BlockState state,LevelReader level,BlockPos pos){
        return level.getBlockState(pos.below()).isFaceSturdy(level,pos.below(),Direction.UP);
    }

    @Override protected BlockState updateShape(BlockState state,Direction side,BlockState neighbor,LevelAccessor level,BlockPos pos,BlockPos other){
        return side==Direction.DOWN && !state.canSurvive(level,pos)?Blocks.AIR.defaultBlockState():state;
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext context){
        var level=context.getLevel();
        var origin=context.getClickedPos();
        var facing=context.getHorizontalDirection().getOpposite();
        var state=defaultBlockState().setValue(FACING,facing);
        if(!state.canSurvive(level,origin))return null;
        for(var part:Section.parts(kind)){
            var pos=origin.offset(part.offset(facing));
            if(level.isOutsideBuildHeight(pos) || !level.getWorldBorder().isWithinBounds(pos)
                    || !level.hasChunkAt(pos) || !level.getBlockState(pos).canBeReplaced(context)
                    || !level.getFluidState(pos).isEmpty() || !level.isUnobstructed(part.state(facing),pos,CollisionContext.empty()))return null;
        }
        return state;
    }

    @Override public void setPlacedBy(Level level,BlockPos pos,BlockState state,LivingEntity placer,ItemStack stack){
        var facing=state.getValue(FACING);
        for(var part:Section.parts(kind)){
            if(!level.setBlock(pos.offset(part.offset(facing)),part.state(facing),UPDATE_ALL)){
                level.removeBlock(pos,false);
                break;
            }
        }
    }

    @Override protected void onRemove(BlockState state,Level level,BlockPos pos,BlockState replacement,boolean moving){
        if(!replacement.is(this) && !level.isClientSide){
            var facing=state.getValue(FACING);
            for(var part:Section.parts(kind)){
                var at=pos.offset(part.offset(facing));
                if(level.getBlockState(at)==part.state(facing))level.removeBlock(at,false);
            }
        }
        super.onRemove(state,level,pos,replacement,moving);
    }

    private record Part(int id,StreetFixture kind,BlockPos local){
        BlockPos offset(Direction facing){return StreetFixture.rotate(local,facing);}
        BlockState state(Direction facing){
            return ModBlocks.STREET_FIXTURE_SECTION.get().defaultBlockState().setValue(Section.INDEX,id).setValue(FACING,facing);
        }
    }

    public static final class Section extends Block {
        private static final List<Part> PARTS=allParts();
        private static final IntegerProperty INDEX=IntegerProperty.create("segment",0,PARTS.size()-1);
        private static final java.util.Map<StreetFixture,List<Part>> BY_KIND=PARTS.stream()
                .collect(java.util.stream.Collectors.groupingBy(Part::kind));

        private static List<Part> allParts(){
            List<Part> result=new ArrayList<>();
            for(var kind:StreetFixture.values())for(var local:kind.sections)result.add(new Part(result.size(),kind,local));
            return List.copyOf(result);
        }
        private static List<Part> parts(StreetFixture kind){return BY_KIND.get(kind);}
        private static Part part(BlockState state){return PARTS.get(state.getValue(INDEX));}
        public static int light(BlockState state){
            var part=part(state);
            return part.kind()==StreetFixture.SINGLE_ARM_STREETLIGHT && part.local().getZ()<=-2?15:0;
        }

        public Section(Properties properties){super(properties);}
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> builder){builder.add(FACING,INDEX);}
        @Override protected RenderShape getRenderShape(BlockState state){return RenderShape.INVISIBLE;}
        @Override protected VoxelShape getShape(BlockState state,BlockGetter level,BlockPos pos,CollisionContext context){
            var part=part(state);
            return part.kind().shape(part.local(),state.getValue(FACING));
        }
        @Override public ItemStack getCloneItemStack(LevelReader level,BlockPos pos,BlockState state){
            return new ItemStack(ModBlocks.STREET_FIXTURES.get(part(state).kind()).get());
        }

        private void removeBase(Level level,BlockPos pos,BlockState state,boolean drop){
            var part=part(state);
            var facing=state.getValue(FACING);
            var base=pos.subtract(part.offset(facing));
            var block=level.getBlockState(base);
            if(block.is(ModBlocks.STREET_FIXTURES.get(part.kind()).get()) && block.getValue(FACING)==facing)
                level.destroyBlock(base,drop);
        }

        @Override public BlockState playerWillDestroy(Level level,BlockPos pos,BlockState state,Player player){
            if(!level.isClientSide && player.isCreative())removeBase(level,pos,state,false);
            return super.playerWillDestroy(level,pos,state,player);
        }

        @Override protected void onRemove(BlockState state,Level level,BlockPos pos,BlockState replacement,boolean moving){
            if(!replacement.is(this) && !level.isClientSide)removeBase(level,pos,state,true);
            super.onRemove(state,level,pos,replacement,moving);
        }
    }
}
