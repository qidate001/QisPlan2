package com.qidate.qisplan2.ghost.module.host;

import com.qidate.qisplan2.block.ModularGhostBlock;
import com.qidate.qisplan2.block.entity.ModularGhostBlockEntity;
import com.qidate.qisplan2.core.ModBlocks;
import com.qidate.qisplan2.core.ModEntities;
import com.qidate.qisplan2.entity.ModularGhostEntity;
import com.qidate.qisplan2.ghost.module.GhostControl;
import com.qidate.qisplan2.ghost.module.GhostModuleHost;
import com.qidate.qisplan2.ghost.module.host.attachment.GhostAttachments;
import com.qidate.qisplan2.ghost.module.host.item.GhostItemModuleHost;
import com.qidate.qisplan2.item.GhostPreset;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.Vec3;

/** 更换整具身体的物理媒介。只接受世界中的真实来源，不接受玩家本身、快照或附着视图。 */
public final class GhostBodies {
    private GhostBodies() {}
    public enum Medium { ITEM, BLOCK, ENTITY }

    public static Medium medium(GhostModuleHost host) {
        if (host == null || host.hostKind()!=GhostControl.Kind.BODY) return null;
        if (host instanceof ModularGhostBlockEntity) return Medium.BLOCK;
        if (host instanceof ModularGhostEntity) return Medium.ENTITY;
        return host instanceof GhostItemModuleHost ? Medium.ITEM : null;
    }

    private static boolean valid(GhostModuleHost host, ServerLevel level) {
        if (host instanceof ModularGhostBlockEntity block)
            return !block.isRemoved() && level.hasChunkAt(block.getBlockPos())
                    && level.getBlockEntity(block.getBlockPos())==block;
        if (host instanceof ModularGhostEntity ghost)
            return ghost.isAlive() && ghost.isAddedToLevel() && !ghost.isPassenger() && !ghost.isVehicle();
        if (!(host instanceof GhostItemModuleHost item) || item.stack().getCount()!=1) return false;
        var anchor = item.anchor();
        if (anchor==null || !anchor.isAlive() || !anchor.isAddedToLevel()) return false;
        return anchor instanceof ItemEntity drop && drop.getItem()==item.stack()
                || anchor instanceof LivingEntity holder && (holder.getMainHandItem()==item.stack()
                || holder.getOffhandItem()==item.stack());
    }

    private static ItemStack snapshot(GhostModuleHost host) {
        if (host instanceof ModularGhostBlockEntity block) return block.toItem();
        if (host instanceof ModularGhostEntity ghost) return ghost.toItem();
        return ((GhostItemModuleHost)host).stack().copy();
    }

    private static boolean inside(ServerLevel level, BlockPos pos) {
        return !level.isOutsideBuildHeight(pos) && level.getWorldBorder().isWithinBounds(pos) && level.hasChunkAt(pos);
    }

    /** 未指定实体落点时只在来源附近寻找安全空位。明确指定的坐标不暗中偏移。 */
    public static boolean convert(GhostModuleHost source, Medium target, BlockPos destination, Direction facing) {
        var from = medium(source);
        if (from==null || from==target || target==null || facing==null || !facing.getAxis().isHorizontal()) return false;
        var level = ModuleGhostDomains.level(source);
        if (level==null || !level.getServer().isSameThread() || !valid(source,level)) return false;
        Vec3 origin = switch (from) {
            case ITEM -> ((GhostItemModuleHost)source).anchor().position();
            case ENTITY -> ((ModularGhostEntity)source).position();
            case BLOCK -> Vec3.atBottomCenterOf(((ModularGhostBlockEntity)source).getBlockPos());
        };
        var stack = snapshot(source);
        var pos = destination==null ? BlockPos.containing(origin) : destination;
        if (!inside(level,pos)) return false;
        if (target==Medium.BLOCK) return place(source,level,stack,pos,facing);
        Entity next;
        if (target==Medium.ENTITY) {
            var ghost = ModEntities.MODULAR_GHOST.get().create(level);
            if (ghost==null) return false;
            boolean found = false;
            search: for (var spot : BlockPos.spiralAround(pos,destination==null?2:0,Direction.EAST,Direction.SOUTH)) {
                for (int dy=0;dy<=(destination==null?1:0);dy++) {
                    var feet = spot.above(dy);
                    if (!inside(level,feet) || !inside(level,feet.above())) continue;
                    ghost.moveTo(feet.getX()+.5,feet.getY(),feet.getZ()+.5,facing.toYRot(),0);
                    if (level.noCollision(ghost,ghost.getBoundingBox())) {
                        found = true;
                        break search;
                    }
                }
            }
            if (!found) return false;
            ghost.restoreBody(stack);
            next = ghost;
        } else {
            var point = destination==null ? origin : Vec3.atCenterOf(pos);
            next = new ItemEntity(level,point.x,point.y,point.z,stack);
        }
        if (!level.addFreshEntity(next) || next.isRemoved() || !consume(source,level,stack)) {
            next.discard();
            return false;
        }
        return true;
    }

    /** 预检所有格，只在空气中落地。主副格都就绪后再提交来源，失败时撤回本次写入。 */
    private static boolean place(GhostModuleHost source, ServerLevel level, ItemStack stack, BlockPos pos, Direction facing) {
        var preset = GhostPreset.of(stack);
        if (!preset.placeable()) preset = GhostPreset.EMPTY_BLOCK;
        var block = ModBlocks.MODULAR_GHOST_BLOCK.get();
        var state = block.defaultBlockState().setValue(ModularGhostBlock.SHELL,preset)
                .setValue(ModularGhostBlock.FACING,facing);
        var other = preset.paired() ? pos.relative(preset.block().extension(facing)) : null;
        var secondary = state.setValue(ModularGhostBlock.HALF,DoubleBlockHalf.UPPER);
        var except = source instanceof ModularGhostEntity ghost ? ghost : null;
        if (!level.isEmptyBlock(pos) || !state.canSurvive(level,pos) || !level.isUnobstructed(except,
                state.getCollisionShape(level,pos).move(pos.getX(),pos.getY(),pos.getZ()))) return false;
        if (other!=null && (!inside(level,other) || !level.isEmptyBlock(other)
                || !level.isUnobstructed(except,secondary.getCollisionShape(level,other).move(other.getX(),other.getY(),other.getZ())))) return false;
        if (!level.setBlock(pos,state,Block.UPDATE_CLIENTS)) return false;
        boolean committed = false;
        try {
            if (!(level.getBlockEntity(pos) instanceof ModularGhostBlockEntity body)) return false;
            if (other!=null && (!level.isEmptyBlock(other) || !level.setBlock(other,secondary,Block.UPDATE_CLIENTS))) return false;
            body.installBody(stack,false);
            if (body.isRemoved() || other!=null && !level.getBlockState(other).is(block)) return false;
            committed = consume(source,level,stack);
            if (committed) {
                level.updateNeighborsAt(pos,block);
                if (other!=null) level.updateNeighborsAt(other,block);
            }
            return committed;
        } finally {
            if (!committed && level.getBlockState(pos).is(block)) level.removeBlock(pos,false);
        }
    }

    /** 生成事件可能取消、移走、改写来源。再次核对完整快照，防止复制或吞掉中途变化。 */
    private static boolean consume(GhostModuleHost host, ServerLevel level, ItemStack stack) {
        if (!valid(host,level) || !ItemStack.matches(stack,snapshot(host))) return false;
        var modules = host.getModules();
        if (host instanceof ModularGhostBlockEntity block) {
            if (!level.removeBlock(block.getBlockPos(),false)) return false;
        } else if (host instanceof ModularGhostEntity ghost) {
            // 插在体外的物品独立返还，不把它们合并到身体的模块列表。
            for (var item : GhostAttachments.detachAll(ghost)) ghost.spawnAtLocation(item);
            ghost.discard();
        } else if (host instanceof GhostItemModuleHost item) {
            if (item.anchor() instanceof ItemEntity dropped) dropped.discard();
            else item.stack().shrink(1);
        }
        for (var entry : modules) ModuleGhostDomains.closeRuntime(host,entry.id());
        return true;
    }
}
