package com.qidate.qisplan2.ghost.module.host.painting;

import com.qidate.qisplan2.ghost.module.host.GhostTransformations;

import com.qidate.qisplan2.QisPlan2;
import com.qidate.qisplan2.ghost.domain.GhostDomainBoundary;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.entity.PartEntity;

import java.util.*;

/** 每层只查询脚下地形已就位的实体。骑乘链由根车辆负责，绝不隐式带走域外乘客。 */
final class PaintingPassengers {
    private PaintingPassengers(){}

    /** 空气段也可能有飞行生物和掉落物，按实际跨度一次查询，区块边缘以脚坐标去重。 */
    static List<Entity> query(PaintingCapture job,ServerLevel level,ChunkPos chunk,int min,int max){
        if(max<=min)return List.of();
        var box=new AABB(chunk.getMinBlockX(),min,chunk.getMinBlockZ(),chunk.getMinBlockX()+16,max,chunk.getMinBlockZ()+16);
        return level.getEntities((Entity)null,box,e->e.isAlive() && !e.isPassenger() && !(e instanceof PartEntity<?>)
                && !e.getUUID().equals(job.entrance) && !job.rejected.contains(e.getUUID())
                && box.contains(e.position()) && job.area.owns(e.position()));
    }

    static boolean move(PaintingCapture job,ServerLevel level,ServerLevel target,List<Entity> entities,long deadline){
        int processed=0;
        for(var root:entities){
            if(processed>0 && (processed>=16 || System.nanoTime()>=deadline))return false;
            if(!root.isAlive() || root.level()!=level || root.isPassenger())continue;
            if(root.isVehicle())moveGroup(job,level,target,root);
            else if(GhostTransformations.allowsMovement(job.area.main().strength(),job.movementOwner,root))moveOne(job,level,target,root);
            else leaveBehind(job,root);
            processed++;
        }
        return true;
    }

    private static void moveGroup(PaintingCapture job,ServerLevel level,ServerLevel target,Entity root){
        var group=root.getSelfAndPassengers().toList();
        for(var member:group){
            // 在解除骑乘前检查整条链，避免强宿主被载具间接带走。
            if(!GhostTransformations.allowsMovement(job.area.main().strength(),job.movementOwner,member)){
                leaveBehind(job,root);
                return;
            }
            if(!job.area.owns(member.position()) || job.rejected.contains(member.getUUID())){
                reject(job,root,"riders across boundary");
                return;
            }
        }
        var riders=new LinkedHashMap<UUID,UUID>();
        var current=new HashMap<UUID,Entity>();
        for(var member:group){
            current.put(member.getUUID(),member);
            if(member.getVehicle()!=null)riders.put(member.getUUID(),member.getVehicle().getUUID());
        }
        try{
            for(var member:group)member.stopRiding();
            for(var member:group){
                var moved=moveOne(job,level,target,member);
                if(moved!=null)current.put(member.getUUID(),moved);
            }
        }finally{
            riders.forEach((id,vehicle)->{
                var rider=current.get(id);
                var mount=current.get(vehicle);
                if(rider.isAlive() && mount.isAlive() && rider.level()==mount.level())rider.startRiding(mount,true);
            });
        }
    }

    private static Entity moveOne(PaintingCapture job,ServerLevel level,ServerLevel target,Entity entity){
        var point=entity.position().add(Vec3.atLowerCornerOf(job.offset));
        var moved=GhostDomainBoundary.transfer(job.area.main().id(),entity,target,point,
                ()->PaintingService.move(entity,target,point,entity.getYRot()));
        if(moved==null || moved.level()!=target || (level==target && moved.position().distanceToSqr(point)>1.0E-6)){
            reject(job,entity,"transfer refused");
            return null;
        }
        PaintingService.rememberCapture(moved,job.world.key(),level,job.area.center().above(),job.entrance);
        return moved;
    }

    /** 尊重其他域或模组的拒绝。原实体留在现实，避免整幅画倒退或反复尝试同一 UUID。 */
    private static void reject(PaintingCapture job,Entity entity,String reason){
        if(job.rejected.contains(entity.getUUID()))return;
        leaveBehind(job,entity);
        if(job.rejected.size()<=8)QisPlan2.LOGGER.warn("Painting {} skipped {} {} at {} ({})",
                job.world.key(),BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()),entity.getUUID(),entity.position(),reason);
    }

    /** 强度抵抗是正常结果，不计作传送错误。记录 UUID，防止分批处理时重复尝试。 */
    private static void leaveBehind(PaintingCapture job,Entity entity){
        job.rejected.add(entity.getUUID());
        if((entity instanceof LivingEntity || entity.isVehicle()) && entity.isAlive() && entity.level() instanceof ServerLevel level){
            var floor=entity.blockPosition().below();
            if(level.isEmptyBlock(floor))level.setBlock(floor,Blocks.SMOOTH_STONE.defaultBlockState(),2);
        }
    }
}
