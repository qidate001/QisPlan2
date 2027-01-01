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

import com.qidate.qisplan2.ghost.curse.CurseManager;
import com.qidate.qisplan2.ghost.isolation.GhostIsolationSystem;
import com.qidate.qisplan2.ghost.module.implementation.GhostPianoModule;
import com.qidate.qisplan2.ghost.module.implementation.tombstone.GhostTombstoneModuleCurse.Source;
import com.qidate.qisplan2.network.ghosttombstone.GhostTombstoneNetwork;
import net.minecraft.core.particles.ParticleTypes;

import static com.qidate.qisplan2.block.ModularGhostBlock.*;
import static net.minecraft.world.level.block.Block.box;

/** 装配端的外壳定义。形状、碰撞和交互按物理结构复用，与规则订阅相互独立。 */
public final class BlockShells {
    private BlockShells() {}
    public static final BlockShell PLATE = new PlateShell();

    private static class Tall implements BlockShell {
        @Override public boolean paired() { return true; }
        @Override public boolean supported(LevelReader level, BlockPos pos, Direction facing) {
            return level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP);
        }
    }

    public static final BlockShell DOOR = new HingedShell();

    public static final BlockShell PORCELAIN = new Tall() {
        @Override public Direction facing(Direction placement) { return placement.getOpposite(); }
        @Override public RenderShape renderShape() { return RenderShape.ENTITYBLOCK_ANIMATED; }
        @Override public VoxelShape shape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
            return state.getValue(FACING).getAxis() == Direction.Axis.Z ? box(1,0,2,15,16,14) : box(2,0,1,14,16,15);
        }
        @Override public Layout layout(float yaw) { return new Layout(1.08, -.30, .012F, yaw, 0xFFFF7777, true); }
        @Override public String text(ModularGhostBlockEntity host) {
            return host.getModules().stream().map(e -> e.customString("inscription")).filter(t -> !t.isEmpty()).findFirst().orElse("");
        }
        @Override public void text(ModularGhostBlockEntity host, String value) {
            for (var entry : host.getModules()) {
                var data = entry.customData();
                data.putString("inscription", value);
                host.setModuleCustomData(entry.id(), data);
            }
        }
    };

    public static final BlockShell TOMBSTONE = new BlockShell() {
        @Override public boolean paired() { return true; }
        @Override public VoxelShape shape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
            int h = primary(state) ? 16 : 13;
            return switch (state.getValue(FACING)) {
                case NORTH -> box(2,0,2,14,h,4);
                case SOUTH -> box(2,0,12,14,h,14);
                case WEST -> box(2,0,2,4,h,14);
                default -> box(12,0,2,14,h,14);
            };
        }
        @Override public boolean canInscribe(ModularGhostBlockEntity host) { return host.hasModule(host.shell().id()); }
        @Override public boolean requestInscription(ModularGhostBlockEntity host, ServerPlayer player) {
            if (!canInscribe(host)) return false;
            GhostTombstoneNetwork.sendOpenScreen(player, host.getBlockPos());
            return true;
        }
        @Override public Layout layout(float yaw) { return new Layout(1.30, -.226, .035F, yaw, 0xFF1E1E1E, true); }
        @Override public String text(ModularGhostBlockEntity host) {
            return host.getModuleCustomData(host.shell().id()).getString("Inscription");
        }
        @Override public void text(ModularGhostBlockEntity host, String value) {
            if (!canInscribe(host)) return;
            var data = host.getModuleCustomData(host.shell().id());
            data.putString("Inscription", value);
            host.setModuleCustomData(host.shell().id(), data);
        }
        @Override public void removed(ServerLevel level, BlockPos pos) {
            CurseManager.removeBySource(level.getServer(), c -> c.getSource() instanceof Source source
                    && source.dimension().equals(level.dimension()) && source.pos().equals(pos));
        }
    };

    public static final BlockShell PIANO = new BlockShell() {
        @Override public RenderShape renderShape() { return RenderShape.ENTITYBLOCK_ANIMATED; }
        @Override public boolean paired() { return true; }
        @Override public boolean protectedShell() { return true; }
        @Override public Direction extension(Direction facing) { return facing.getClockWise(); }
        @Override public VoxelShape shape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
            // 琴身靠背接近两格高，键盘向演奏者伸出。两半沿用相同的局部截面。
            return switch (state.getValue(FACING)) {
                case NORTH -> Shapes.or(box(0,0,0,16,31.3,7.5), box(0,0,7.5,16,16.5,13));
                case SOUTH -> Shapes.or(box(0,0,8.5,16,31.3,16), box(0,0,3,16,16.5,8.5));
                case EAST -> Shapes.or(box(8.5,0,0,16,31.3,16), box(3,0,0,8.5,16.5,16));
                default -> Shapes.or(box(0,0,0,7.5,31.3,16), box(7.5,0,0,13,16.5,16));
            };
        }
        @Override public void placed(ModularGhostBlockEntity host, ServerLevel level) {
            if (!host.hasModule(GhostPianoModule.ID)) return;
            var data = host.getModuleCustomData(GhostPianoModule.ID);
            if (data.getBoolean(GhostPianoModule.DATA_ISOLATION_CHECKED)) return;
            var pos = host.getBlockPos();
            var region = GhostIsolationSystem.getRegionId(level, pos);
            data.putBoolean(GhostPianoModule.DATA_ISOLATION_CHECKED, true);
            data.putBoolean(GhostPianoModule.DATA_WAS_ISOLATED, GhostIsolationSystem.isIsolated(level, pos));
            data.putString(GhostPianoModule.DATA_INITIAL_REGION_ID, region == null ? "" : region.toString());
            host.setModuleCustomData(GhostPianoModule.ID, data);
        }
        @Override public Consumer<ServerLevel> bind(ModularGhostBlockEntity host) {
            return level -> {
                if (!host.hasModule(GhostPianoModule.ID) || level.random.nextInt(5) != 0) return;
                var pos = host.getBlockPos();
                // 音符沿双格键盘升起，避免被高琴背遮住。
                var facing = host.getBlockState().getValue(FACING);
                var right = extension(facing);
                double u = level.random.nextDouble() * 1.72 - .36;
                level.sendParticles(ParticleTypes.NOTE, pos.getX() + .5 + u * right.getStepX() - .24 * facing.getStepX(),
                        pos.getY() + 1.12 + level.random.nextDouble() * .6,
                        pos.getZ() + .5 + u * right.getStepZ() - .24 * facing.getStepZ(), 1, 0, .15, 0, 0);
            };
        }
    };
}
