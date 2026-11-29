package com.qidate.qisplan2.block;

import com.mojang.serialization.MapCodec;
import com.qidate.qisplan2.block.entity.GhostPorcelainBlockEntity;
import com.qidate.qisplan2.core.ModDataComponents;
import com.qidate.qisplan2.ghost.module.GhostModuleRuntime;
import com.qidate.qisplan2.ghost.module.event.GhostUseEvent;
import com.qidate.qisplan2.ghost.module.event.ModuleTickEvent;
import com.qidate.qisplan2.ghost.module.host.item.GhostItemData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.BlockHitResult;
import java.util.*;

/** 瓷像物理载体：朝向、交互、模块持久化和掉落，绝不实现保护算法。 */
public final class GhostPorcelainBlock extends BaseEntityBlock {
    public static final DirectionProperty FACING=BlockStateProperties.HORIZONTAL_FACING;
    public static final MapCodec<GhostPorcelainBlock> CODEC=simpleCodec(GhostPorcelainBlock::new);
    public GhostPorcelainBlock(Properties properties){super(properties);registerDefaultState(stateDefinition.any().setValue(FACING,Direction.NORTH));}
    @Override protected MapCodec<? extends BaseEntityBlock> codec(){return CODEC;}
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> builder){builder.add(FACING);}
    @Override public BlockState getStateForPlacement(BlockPlaceContext context){return defaultBlockState().setValue(FACING,context.getHorizontalDirection().getOpposite());}
    @Override protected RenderShape getRenderShape(BlockState state){return RenderShape.MODEL;}
    @Override public BlockEntity newBlockEntity(BlockPos pos,BlockState state){return new GhostPorcelainBlockEntity(pos,state);}
    /** 只在服务端推进模块，不建立客户端保护状态。 */
    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level,BlockState state,BlockEntityType<T> type){
        return level.isClientSide?null:(world,pos,block,entity)->{
            if(entity instanceof GhostPorcelainBlockEntity host)GhostModuleRuntime.dispatch(host,new ModuleTickEvent());
        };
    }
    /** 空手使用只提供语义事实，认证对象由模块能力决定。 */
    @Override protected InteractionResult useWithoutItem(BlockState state,Level level,BlockPos pos,Player player,BlockHitResult hit){
        if(!level.isClientSide && level.getBlockEntity(pos) instanceof GhostPorcelainBlockEntity host)
            GhostModuleRuntime.dispatch(host,new GhostUseEvent(player));
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
    @Override public void setPlacedBy(Level level,BlockPos pos,BlockState state,LivingEntity placer,ItemStack stack){
        super.setPlacedBy(level,pos,state,placer,stack);
        if(level.getBlockEntity(pos) instanceof GhostPorcelainBlockEntity host)host.restoreItem(GhostItemData.getModules(stack));
    }
    /** 拆下再放置不刷新有限力量，也不丢失被认证者或铭文。 */
    @Override protected List<ItemStack> getDrops(BlockState state,LootParams.Builder params){
        ItemStack stack=new ItemStack(this);
        if(params.getOptionalParameter(LootContextParams.BLOCK_ENTITY) instanceof GhostPorcelainBlockEntity host)
            stack.set(ModDataComponents.GHOST_MODULES.get(),host.getModules());
        return List.of(stack);
    }
}
