package com.qidate.qisplan2.block.shell;

import com.qidate.qisplan2.block.entity.ModularGhostBlockEntity;
import net.minecraft.core.*;
import net.minecraft.server.level.*;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.*;
import java.util.function.Consumer;

import com.qidate.qisplan2.ghost.doorplate.GhostDoorPlateRegistry;
import com.qidate.qisplan2.ghost.module.implementation.door.GhostDoorPlateModule;
import com.qidate.qisplan2.network.ghostdoor.GhostDoorPlateNetwork;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;

import static com.qidate.qisplan2.block.ModularGhostBlock.*;
import static net.minecraft.world.level.block.Block.box;

/** 门牌的绑定和持久索引由物理端点管理，通用方块不解析号码。 */
public final class PlateShell implements BlockShell.DoorLink {
    @Override public int routeNumber(ModularGhostBlockEntity host) { return number(host); }
    @Override public BlockPos destinationDoor(ModularGhostBlockEntity host) { return linkedDoor(host); }
    @Override public Direction facing(Direction placement) { return placement.getOpposite(); }
    @Override public boolean collides() { return false; }
    @Override public boolean supported(LevelReader level, BlockPos pos, Direction facing) {
        return !level.getBlockState(pos.relative(facing.getOpposite())).isAir();
    }
    @Override public VoxelShape shape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return switch (state.getValue(FACING)) {
            case NORTH -> box(2,7,15,14,14,16);
            case SOUTH -> box(2,7,0,14,14,1);
            case WEST -> box(15,7,2,16,14,14);
            default -> box(0,7,2,1,14,14);
        };
    }
    public static int number(ModularGhostBlockEntity host) {
        var data = host.getModuleCustomData(GhostDoorPlateModule.ID);
        return data.contains("number") ? data.getInt("number") : GhostDoorPlateModule.DEFAULT_NUMBER;
    }
    public static BlockPos linkedDoor(ModularGhostBlockEntity host) {
        var data = host.getModuleCustomData(GhostDoorPlateModule.ID);
        return data.contains("linkedDoor") ? BlockPos.of(data.getLong("linkedDoor")) : null;
    }
    @Override public void placed(ModularGhostBlockEntity host, ServerLevel level) {
        if (!host.hasModule(GhostDoorPlateModule.ID)) return;
        var pos = host.getBlockPos();
        var data = host.getModuleCustomData(GhostDoorPlateModule.ID);
        data.remove("linkedDoor");
        for (var p : BlockPos.betweenClosed(pos.offset(-2,-2,-2), pos.offset(2,1,2))) {
            var candidate = level.getBlockState(p);
            if (door(candidate) && candidate.getValue(HALF) == DoubleBlockHalf.LOWER) {
                data.putLong("linkedDoor", p.asLong());
                break;
            }
        }
        host.setModuleCustomData(GhostDoorPlateModule.ID, data);
    }
    @Override public boolean canInteract(ModularGhostBlockEntity host, ServerPlayer player) {
        return host.hasModule(host.shell().id()) && host.suppression(host.shell().id()).canUseAbility(false);
    }
    @Override public InteractionResult interact(ModularGhostBlockEntity host, ServerPlayer player) {
        if (!host.hasModule(GhostDoorPlateModule.ID)) return InteractionResult.PASS;
        GhostDoorPlateNetwork.sendOpenScreen(player, host.getBlockPos());
        return InteractionResult.CONSUME;
    }
    @Override public void removed(ServerLevel level, BlockPos pos) {
        GhostDoorPlateRegistry.unregisterPosition(level, pos);
    }
    @Override public Consumer<ServerLevel> bind(ModularGhostBlockEntity host) {
        return new Consumer<>() {
            private Integer registered;
            @Override public void accept(ServerLevel level) {
                if (!host.hasModule(GhostDoorPlateModule.ID)) {
                    if (registered != null) removed(level, host.getBlockPos());
                    registered = null;
                    return;
                }
                int current = number(host);
                if (registered == null || registered != current) {
                    GhostDoorPlateRegistry.register(current, level, host.getBlockPos());
                    registered = current;
                }
            }
        };
    }
}
