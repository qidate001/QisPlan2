package com.qidate.qisplan2.ghost.module.host.painting;
import com.qidate.qisplan2.ghost.module.environment.PaintingAccess.Capture;

import com.qidate.qisplan2.QisPlan2;
import com.qidate.qisplan2.core.ModDimensions;
import com.qidate.qisplan2.ghost.domain.GhostDomain;
import com.qidate.qisplan2.ghost.domain.GhostDomainManager;
import com.qidate.qisplan2.ghost.domain.shape.CylinderDomainShape;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import java.util.*;

/** 仅主动发动时搬运，平时不扫描地形。两端先校验再提交，绝不靠掉落物搬运容器。 */
final class PaintingCapture {
    private static final int FLAGS=Block.UPDATE_CLIENTS|Block.UPDATE_KNOWN_SHAPE|Block.UPDATE_SUPPRESS_DROPS|Block.UPDATE_MOVE_BY_PISTON;
    private record Cell(BlockPos pos,BlockState state,CompoundTag data){}
    private record Trip(Entity entity,Vec3 oldPos,CompoundTag data){}
    private PaintingCapture(){}

    /** 先重建方块，再恢复带组件的完整 NBT，保证相邻多方块在读档时已经就位。 */
    private static void place(ServerLevel level,List<Cell> cells,BlockPos offset){
        for(var cell:cells){
            var pos=cell.pos.offset(offset);
            level.setBlock(pos,cell.state,FLAGS);
            if(level.getBlockState(pos)!=cell.state)throw new IllegalStateException("Cannot restore "+pos);
        }
        for(var cell:cells)if(cell.data!=null){
            var pos=cell.pos.offset(offset);
            var be=Objects.requireNonNull(level.getBlockEntity(pos));
            var tag=cell.data.copy();
            tag.putInt("x",pos.getX());tag.putInt("y",pos.getY());tag.putInt("z",pos.getZ());
            be.loadWithComponents(tag,level.registryAccess());
            be.setChanged();
            level.sendBlockUpdated(pos,cell.state,cell.state,Block.UPDATE_CLIENTS);
        }
    }
    private static void erase(ServerLevel level,List<Cell> cells,BlockPos offset){
        for(var cell:cells){
            var pos=cell.pos.offset(offset);
            if(cell.data!=null)level.removeBlockEntity(pos);
            level.setBlock(pos,Blocks.AIR.defaultBlockState(),FLAGS);
            if(!level.isEmptyBlock(pos))throw new IllegalStateException("Cannot clear "+pos);
        }
    }
    /** 有效领地由对抗系统判定，排除隔绝、嵌套扣除及被压制区域。 */
    static Capture run(ServerLevel level,GhostDomain domain,String name){
        if(domain==null || !level.dimension().equals(domain.getDimension()))return Capture.CLOSED;
        if(!name.isBlank() && !PaintingWorlds.validName(name))return Capture.NAME;
        // 半径、方块归属和实体归属共用同一次对抗结算，避免展开当帧读取尚未更新的半径。
        var conflict=GhostDomainManager.get(level).conflict();
        var domainId=domain.getId();
        double radius=conflict.radius(domainId);
        if(!(radius>0))return Capture.CLOSED;
        if(radius>128)return Capture.LIMIT;
        var server=level.getServer();
        var target=server.getLevel(ModDimensions.PARTITION_DIMENSION);
        if(target==null)return Capture.PARTITION;
        var center=BlockPos.containing(domain.getX(),domain.getY(),domain.getZ());
        var bounds=new AABB(domain.getX()-radius,domain.getY()-radius,domain.getZ()-radius,
                domain.getX()+radius,domain.getY()+radius,domain.getZ()+radius);
        boolean cylinder=domain.getShape() instanceof CylinderDomainShape;
        int low=cylinder?level.getMinBuildHeight():Math.max(level.getMinBuildHeight(),(int)Math.floor(bounds.minY));
        int high=cylinder?level.getMaxBuildHeight()-1:Math.min(level.getMaxBuildHeight()-1,(int)Math.floor(bounds.maxY));
        var min=BlockPos.containing(bounds.minX,low,bounds.minZ);
        var max=BlockPos.containing(bounds.maxX,high,bounds.maxZ);
        // 避免融合后的超大领地在一个 tick 内分配数百万份方块快照。
        long volume=(1L+max.getX()-min.getX())*(1L+max.getZ()-min.getZ())*(1L+high-low);
        if(volume>524288)return Capture.LIMIT;
        if(!level.hasChunksAt(min,max))return Capture.UNLOADED;
        if(low<target.getMinBuildHeight() || high>=target.getMaxBuildHeight())return Capture.HEIGHT;
        var cells=new ArrayList<Cell>();
        for(var cursor:BlockPos.betweenClosed(min,max)){
            var state=level.getBlockState(cursor);
            if(state.isAir() || !conflict.owns(domainId,Vec3.atCenterOf(cursor)))continue;
            var be=level.getBlockEntity(cursor);
            if(state.hasBlockEntity() && be==null)return Capture.INCOMPLETE;
            cells.add(new Cell(cursor.immutable(),state,be==null?null:be.saveWithFullMetadata(level.registryAccess())));
        }
        var area=new AABB(Vec3.atLowerCornerOf(min),Vec3.atLowerCornerOf(max.offset(1,1,1)));
        var entities=new ArrayList<>(level.getEntities((Entity)null,area,e->e.isAlive() && conflict.weight(domainId,e.position())>0));
        // 骑乘链跨越边界会导致原版跨维度逻辑隐式带走域外乘客，此时整次拒绝。
        var included=new HashSet<>(entities);
        for(var entity:entities){
            if(entity.isPassenger() && !included.contains(entity.getVehicle()))return Capture.RIDERS;
            if(!included.containsAll(entity.getPassengers()))return Capture.RIDERS;
        }
        // 先在原地找一处能看见内画的空位，避免画面埋在墙里。
        BlockPos exitPos=null;
        for(var test:BlockPos.withinManhattan(center.offset(0,1,-3),5,4,5)){
            if(test.getY()<=low || test.getY()>=high || !level.isEmptyBlock(test))continue;
            var front=test.south(2);
            if(level.isEmptyBlock(test.south()) && level.isEmptyBlock(front) && level.isEmptyBlock(front.below())){
                exitPos=test.immutable();break;
            }
        }
        if(exitPos==null)return Capture.EXIT;
        var book=PaintingWorlds.get(server);
        var reserved=book.reserve(server,name);
        var offset=reserved.spawn().atY(center.getY()).subtract(center);
        var world=new PaintingWorlds.World(reserved.key(),reserved.name(),reserved.region(),center.offset(offset));
        if(!target.getWorldBorder().isWithinBounds(max.offset(offset)) || !target.getWorldBorder().isWithinBounds(min.offset(offset)))return Capture.PARTITION;
        for(var cell:cells)if(!target.isEmptyBlock(cell.pos.offset(offset)))return Capture.OCCUPIED;
        var shift=Vec3.atLowerCornerOf(offset);
        var entrance=PaintingService.frame(level,center.above(),Direction.SOUTH,world.key(),false);
        var exit=PaintingService.frame(target,exitPos.offset(offset),Direction.SOUTH,world.key(),true);
        var moved=new ArrayList<Trip>();
        var riders=new LinkedHashMap<UUID,UUID>();
        var byId=new HashMap<UUID,Entity>();
        for(var entity:entities){
            byId.put(entity.getUUID(),entity);
            if(entity.getVehicle()!=null)riders.put(entity.getUUID(),entity.getVehicle().getUUID());
        }
        boolean clearing=false;
        try{
            place(target,cells,offset);
            if(!target.addFreshEntity(exit) || !level.addFreshEntity(entrance))throw new IllegalStateException("Portal unavailable");
            for(var entity:entities)entity.stopRiding();
            // 先搬普通实体，再搬可能持有鬼域的玩家，防止跨维度清理提前改变归属。
            entities.sort(Comparator.comparing(e->e.getUUID().equals(domain.getSourceUUID())));
            for(var entity:entities){
                var old=entity.position();
                var routes=entity.getPersistentData().getCompound("QisPaintingRoutes").copy();
                var result=PaintingService.move(entity,target,old.add(shift),entity.getYRot());
                if(result==null)throw new IllegalStateException("Transfer rejected: "+entity.getUUID());
                moved.add(new Trip(result,old,routes));
                byId.put(result.getUUID(),result);
                PaintingService.rememberCapture(result,world.key(),level,entrance);
            }
            clearing=true;
            erase(level,cells,BlockPos.ZERO);
            book.publish(world);
            book.mark(world.key(),new PaintingWorlds.Exit(exit.getUUID(),exit.blockPosition(),exit.getFacing()));
            return Capture.SUCCESS;
        }catch(RuntimeException failure){
            QisPlan2.LOGGER.error("Painting transfer failed, restoring {}",world.key(),failure);
            entrance.discard();exit.discard();
            if(clearing)place(level,cells,BlockPos.ZERO);
            for(var trip:moved){
                var restored=PaintingService.move(trip.entity,level,trip.oldPos,trip.entity.getYRot());
                if(restored==null){
                    QisPlan2.LOGGER.error("Could not return {} from partition {}",trip.entity.getUUID(),world.region());
                }else{
                    restored.getPersistentData().put("QisPaintingRoutes",trip.data);
                    byId.put(restored.getUUID(),restored);
                }
            }
            erase(target,cells,offset);
            return Capture.FAILED;
        }finally{
            riders.forEach((id,vehicle)->{
                if(byId.containsKey(vehicle))byId.get(id).startRiding(byId.get(vehicle),true);
            });
        }
    }
}
