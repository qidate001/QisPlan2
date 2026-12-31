package com.qidate.qisplan2.block.shell;

import com.qidate.qisplan2.block.entity.ModularGhostBlockEntity;
import com.qidate.qisplan2.event.DoorGhostTriggerHandler;
import com.qidate.qisplan2.ghost.module.GhostModuleRuntime;
import com.qidate.qisplan2.ghost.module.event.DoorChangedEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import java.util.List;

import static com.qidate.qisplan2.block.ModularGhostBlock.*;

/** 双格门的铰链、开合与红石联动。打开空门也会产生相同的环境事件。 */
public final class HingedShell implements BlockShell {
    @Override public boolean paired() { return true; }
    @Override public boolean hinged() { return true; }
    @Override public boolean protectedShell() { return true; }
    @Override public boolean supported(LevelReader level, BlockPos pos, Direction facing) {
        return level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP);
    }
    @Override public BlockState prepare(BlockState state, BlockPlaceContext context) {
        var door = Blocks.OAK_DOOR.getStateForPlacement(context);
        if (door == null) return null;
        return state.setValue(HINGE, door.getValue(HINGE)).setValue(OPEN, door.getValue(OPEN))
                .setValue(POWERED, door.getValue(POWERED));
    }
    @Override public VoxelShape shape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return Blocks.OAK_DOOR.defaultBlockState().setValue(FACING, state.getValue(FACING))
                .setValue(OPEN, state.getValue(OPEN)).setValue(HINGE, state.getValue(HINGE)).getShape(level, pos, context);
    }
    @Override public boolean accepts(BlockState state, BlockPos pos, Player player) {
        var facing = state.getValue(FACING);
        return (player.getX() - pos.getX() - .5) * facing.getStepX()
                + (player.getZ() - pos.getZ() - .5) * facing.getStepZ() < 0;
    }
    @Override public InteractionResult interact(ModularGhostBlockEntity host, ServerPlayer player) {
        var level = player.serverLevel();
        var pos = host.getBlockPos();
        var state = host.getBlockState();
        boolean opening = !state.getValue(OPEN);
        DoorGhostTriggerHandler.onDoorChanged(level, pos, state, player, opening);
        setOpen(level, pos, opening, state.getValue(POWERED));
        GhostModuleRuntime.dispatch(host, new DoorChangedEvent(player, pos, level.getBlockState(pos), opening));
        return InteractionResult.CONSUME;
    }
    @Override public void neighborChanged(ServerLevel level, BlockPos main, BlockState state) {
        boolean signal = level.hasNeighborSignal(main) || level.hasNeighborSignal(main.above());
        if (signal != state.getValue(POWERED)) setOpen(level, main, signal, signal);
    }
    public static void setOpen(Level level, BlockPos main, boolean open, boolean powered) {
        var lower = level.getBlockState(main);
        if (!ghostDoor(lower) || !primary(lower)) return;
        for (var pos : List.of(main, main.above())) {
            var state = level.getBlockState(pos);
            if (ghostDoor(state) && state.getValue(SHELL) == lower.getValue(SHELL) && primary(state) == pos.equals(main))
                level.setBlock(pos, state.setValue(OPEN, open).setValue(POWERED, powered), Block.UPDATE_CLIENTS);
        }
        if (lower.getValue(OPEN) != open) {
            level.playSound(null, main, open ? SoundEvents.WOODEN_DOOR_OPEN : SoundEvents.WOODEN_DOOR_CLOSE, SoundSource.BLOCKS, 1, 1);
            level.gameEvent(null, open ? GameEvent.BLOCK_OPEN : GameEvent.BLOCK_CLOSE, main);
        }
    }
}
