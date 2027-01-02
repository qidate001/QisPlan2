package com.qidate.qisplan2.block.shell;

import com.qidate.qisplan2.block.entity.ModularGhostBlockEntity;
import com.qidate.qisplan2.ghost.module.form.GhostTextSurface.Layout;
import net.minecraft.core.*;
import net.minecraft.server.level.*;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.*;
import java.util.function.Consumer;

/** 无状态的空间与交互策略。每个主格单独创建运行回调，不能把某个坐标的状态存进共享预设。 */
public interface BlockShell {
    /** 只声明固定门路由所需的物理信息，允许不同外壳提供同一能力。 */
    interface DoorLink extends BlockShell {
        int routeNumber(ModularGhostBlockEntity host);
        BlockPos destinationDoor(ModularGhostBlockEntity host);
    }

    BlockShell CUBE = new BlockShell() {};

    default boolean paired() { return false; }
    default Direction extension(Direction facing) { return Direction.UP; }
    default Direction facing(Direction placement) { return placement; }
    default BlockState prepare(BlockState state, net.minecraft.world.item.context.BlockPlaceContext context) { return state; }
    default boolean accepts(BlockState state, BlockPos pos, net.minecraft.world.entity.player.Player player) { return true; }
    default void neighborChanged(ServerLevel level, BlockPos main, BlockState state) {}
    default boolean hinged() { return false; }
    default boolean collides() { return true; }
    default RenderShape renderShape() { return RenderShape.MODEL; }
    default boolean supported(LevelReader level, BlockPos pos, Direction facing) { return true; }
    default VoxelShape shape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return Shapes.block();
    }
    default void placed(ModularGhostBlockEntity host, ServerLevel level) {}
    default void removed(ServerLevel level, BlockPos pos) {}
    default Consumer<ServerLevel> bind(ModularGhostBlockEntity host) { return level -> {}; }
    default boolean canInteract(ModularGhostBlockEntity host, ServerPlayer player) { return true; }
    default InteractionResult interact(ModularGhostBlockEntity host, ServerPlayer player) { return InteractionResult.PASS; }

    default boolean canInscribe(ModularGhostBlockEntity host) { return false; }
    default boolean requestInscription(ModularGhostBlockEntity host, ServerPlayer player) { return false; }
    default String text(ModularGhostBlockEntity host) { return ""; }
    default void text(ModularGhostBlockEntity host, String value) {}
    default Layout layout(float yaw) { return new Layout(0, 0, 0, yaw, 0, false); }
}
