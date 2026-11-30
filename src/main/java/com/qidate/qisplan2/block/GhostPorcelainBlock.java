package com.qidate.qisplan2.block;

import com.mojang.serialization.MapCodec;
import com.qidate.qisplan2.block.entity.GhostPorcelainBlockEntity;
import com.qidate.qisplan2.core.ModDataComponents;
import com.qidate.qisplan2.ghost.module.GhostModuleRuntime;
import com.qidate.qisplan2.ghost.module.event.GhostUseEvent;
import com.qidate.qisplan2.ghost.module.event.ModuleTickEvent;
import com.qidate.qisplan2.ghost.module.host.item.GhostItemData;
import com.qidate.qisplan2.ghost.module.host.block.GhostBlockDataLocator;
import com.qidate.qisplan2.ghost.module.host.block.GhostBlockHosts;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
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

/** 两格高瓷像载体：下半部唯一存储、运行和渲染，上半部只提供物理占位。 */
public final class GhostPorcelainBlock extends BaseEntityBlock implements GhostBlockDataLocator {
    public static final DirectionProperty FACING=BlockStateProperties.HORIZONTAL_FACING;
    public static final EnumProperty<DoubleBlockHalf> HALF=BlockStateProperties.DOUBLE_BLOCK_HALF;
    public static final MapCodec<GhostPorcelainBlock> CODEC=simpleCodec(GhostPorcelainBlock::new);
    /** 默认下半部；两部分保持同一朝向。 */
    public GhostPorcelainBlock(Properties properties){
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING,Direction.NORTH).setValue(HALF,DoubleBlockHalf.LOWER));
    }
    /** 提供原版方块序列化入口。 */
    @Override protected MapCodec<? extends BaseEntityBlock> codec(){return CODEC;}
    /** 注册共享朝向及上下半部状态。 */
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> builder){builder.add(FACING,HALF);}
    /** 必须同时容纳两格，防止覆盖上方方块或越过世界高度。 */
    @Override public BlockState getStateForPlacement(BlockPlaceContext context){
        var pos=context.getClickedPos();var level=context.getLevel();
        if(pos.getY()>=level.getMaxBuildHeight()-1||!level.getBlockState(pos.above()).canBeReplaced(context))return null;
        var state=defaultBlockState().setValue(FACING,context.getHorizontalDirection().getOpposite());
        return state.canSurvive(level,pos)?state:null;
    }
    /** Geo 渲染器绘制整个模型，原版不绘制第二份方块模型。 */
    @Override protected RenderShape getRenderShape(BlockState state){return RenderShape.ENTITYBLOCK_ANIMATED;}
    /** 上半部不创建方块实体，避免双份模块、重复 tick 与重复认证。 */
    @Override public BlockEntity newBlockEntity(BlockPos pos,BlockState state){
        return state.getValue(HALF)==DoubleBlockHalf.LOWER?new GhostPorcelainBlockEntity(pos,state):null;
    }
    /** 数据查找由物理结构声明；上半部只能指向匹配的下半部。 */
    @Override public BlockPos ghostDataPosition(BlockGetter level,BlockPos pos,BlockState state){
        if(state.getValue(HALF)==DoubleBlockHalf.LOWER)return pos;
        var below=level.getBlockState(pos.below());
        return below.is(this)&&below.getValue(HALF)==DoubleBlockHalf.LOWER&&below.getValue(FACING)==state.getValue(FACING)?pos.below():null;
    }
    /** 模型宽度约十三像素，上下两格分别提供选中与碰撞体。 */
    @Override protected VoxelShape getShape(BlockState state,BlockGetter level,BlockPos pos,CollisionContext context){
        return state.getValue(FACING).getAxis()==Direction.Axis.Z?Block.box(1,0,2,15,16,14):Block.box(2,0,1,14,16,15);
    }
    /** 上半部依附下半部，下半部要求实体支撑面。 */
    @Override protected boolean canSurvive(BlockState state,LevelReader level,BlockPos pos){
        if(state.getValue(HALF)==DoubleBlockHalf.UPPER)return ghostDataPosition(level,pos,state)!=null;
        return level.getBlockState(pos.below()).isFaceSturdy(level,pos.below(),Direction.UP);
    }
    /** 相邻部分被破坏时移除残片，两个部分不能独立悬空存在。 */
    @Override protected BlockState updateShape(BlockState state,Direction direction,BlockState neighbor,LevelAccessor level,BlockPos pos,BlockPos neighborPos){
        boolean lower=state.getValue(HALF)==DoubleBlockHalf.LOWER;
        if(direction==(lower?Direction.UP:Direction.DOWN)){
            if(!neighbor.is(this)||neighbor.getValue(HALF)==state.getValue(HALF)||neighbor.getValue(FACING)!=state.getValue(FACING))return Blocks.AIR.defaultBlockState();
        }
        if(lower&&direction==Direction.DOWN&&!state.canSurvive(level,pos))return Blocks.AIR.defaultBlockState();
        return super.updateShape(state,direction,neighbor,level,pos,neighborPos);
    }
    /** 服务端仅推进下半部唯一实例。 */
    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level,BlockState state,BlockEntityType<T> type){
        return level.isClientSide||state.getValue(HALF)!=DoubleBlockHalf.LOWER?null:(world,pos,block,entity)->{
            if(entity instanceof GhostPorcelainBlockEntity host)GhostModuleRuntime.dispatch(host,new ModuleTickEvent());
        };
    }
    /** 点击任何部分都经统一入口定位同一数据宿主。 */
    @Override protected InteractionResult useWithoutItem(BlockState state,Level level,BlockPos pos,Player player,BlockHitResult hit){
        var host=GhostBlockHosts.find(level,pos);
        if(host==null)return InteractionResult.PASS;
        if(!level.isClientSide)GhostModuleRuntime.dispatch(host,new GhostUseEvent(player));
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
    /** 先恢复完整快照，再放置上半部；不会重新初始化认证或力量。 */
    @Override public void setPlacedBy(Level level,BlockPos pos,BlockState state,LivingEntity placer,ItemStack stack){
        super.setPlacedBy(level,pos,state,placer,stack);
        if(level.isClientSide)return;
        if(GhostBlockHosts.blockEntity(level,pos) instanceof GhostPorcelainBlockEntity host)host.restoreItem(GhostItemData.getModules(stack));
        level.setBlock(pos.above(),state.setValue(HALF,DoubleBlockHalf.UPPER),Block.UPDATE_ALL);
    }
    /** 创造模式拆除上半部时先无掉落移除数据部分。 */
    @Override public BlockState playerWillDestroy(Level level,BlockPos pos,BlockState state,Player player){
        if(!level.isClientSide&&player.isCreative()&&state.getValue(HALF)==DoubleBlockHalf.UPPER){
            var data=ghostDataPosition(level,pos,state);
            if(data!=null)level.setBlock(data,Blocks.AIR.defaultBlockState(),Block.UPDATE_ALL);
        }
        return super.playerWillDestroy(level,pos,state,player);
    }
    /** 上半部被拆除时从下半部掉落快照；拆下半部时其正常掉落负责唯一物品。 */
    @Override protected void onRemove(BlockState state,Level level,BlockPos pos,BlockState replacement,boolean moving){
        if(!state.is(replacement.getBlock())&&!level.isClientSide){
            boolean upper=state.getValue(HALF)==DoubleBlockHalf.UPPER;
            var otherPos=upper?pos.below():pos.above();var other=level.getBlockState(otherPos);
            if(other.is(this)&&other.getValue(HALF)!=state.getValue(HALF)&&other.getValue(FACING)==state.getValue(FACING)){
                if(upper)Block.dropResources(other,level,otherPos,level.getBlockEntity(otherPos));
                level.setBlock(otherPos,Blocks.AIR.defaultBlockState(),Block.UPDATE_ALL);
            }
        }
        super.onRemove(state,level,pos,replacement,moving);
    }
    /** 只有数据部分产生掉落，上半部由移除回调请求数据部分掉落。 */
    @Override protected List<ItemStack> getDrops(BlockState state,LootParams.Builder params){
        if(state.getValue(HALF)==DoubleBlockHalf.UPPER)return List.of();
        ItemStack stack=new ItemStack(this);
        if(params.getOptionalParameter(LootContextParams.BLOCK_ENTITY) instanceof GhostPorcelainBlockEntity host)
            stack.set(ModDataComponents.GHOST_MODULES.get(),host.getModules());
        return List.of(stack);
    }
}
