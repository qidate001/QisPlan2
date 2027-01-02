package com.qidate.qisplan2.ghost.module.host.painting;
import com.qidate.qisplan2.entity.ModularGhostEntity;
import com.qidate.qisplan2.entity.painting.GhostPaintingVariants;
import net.minecraft.world.entity.item.ItemEntity;
import com.qidate.qisplan2.ghost.module.host.attachment.GhostAttachments;

import com.qidate.qisplan2.core.*;
import com.qidate.qisplan2.ghost.domain.GhostDomain;
import com.qidate.qisplan2.ghost.module.data.GhostModuleData;
import com.qidate.qisplan2.ghost.module.domain.GhostDirectory;
import com.qidate.qisplan2.ghost.module.environment.PaintingAccess;
import com.qidate.qisplan2.ghost.module.host.GhostTransformations;
import com.qidate.qisplan2.ghost.module.implementation.painting.GhostPaintingModule;
import com.qidate.qisplan2.ghost.module.host.painting.PaintingWorlds.World;
import net.minecraft.core.*;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.*;
import net.minecraft.resources.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import com.qidate.qisplan2.network.payload.PaintingTravelPayload;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.phys.*;
import java.util.*;
import java.util.function.Supplier;

/** 环境端口的物理实现。只有这一层解析锚点、画框朝向、背包与维度。 */
public final class PaintingService implements PaintingAccess {
    private final ServerLevel level;
    private final Entity anchor;
    private final Vec3 origin;
    private final Supplier<GhostDomain> domain;
    private final UUID movementOwner;

    public PaintingService(ServerLevel level,Entity anchor,Vec3 origin,Supplier<GhostDomain> domain, UUID movementOwner) {
        this.movementOwner=movementOwner;
        this.level=level;
        this.anchor=anchor;
        this.origin=origin;
        this.domain=domain;
    }

    private static final String ROUTES="QisPaintingRoutes";
    private PaintingWorlds catalog(){return PaintingWorlds.get(level.getServer());}
    @Override public List<GhostDirectory.Row> worlds(){return catalog().rows();}
    @Override public boolean rename(String key,String name){
        if(!catalog().rename(key,name))return false;
        PaintingGallery.refresh(level.getServer());
        return true;
    }

    /** 生成的门户是衍生载体。核心门票也不会复制出一个可驾驭的源头。 */
    public static ItemStack item(String key,double revival){
        return item(key,revival,true,false);
    }

    public static ItemStack item(String key,double revival,boolean vertical,boolean source){
        if(source && !"core".equals(key))throw new IllegalArgumentException("Only the original leads to the core");

        var stack=com.qidate.qisplan2.item.GhostPreset.require(GhostPaintingModule.ID).stack();
        var entry=source?new GhostModuleData.Entry(GhostPaintingModule.ID,GhostPaintingModule.INITIAL_INTENSITY):GhostPaintingModule.ticket(key,revival);
        stack.set(ModDataComponents.GHOST_MODULES.get(),List.of(entry));
        CustomData.update(DataComponents.CUSTOM_DATA,stack,tag->{
            tag.putString(GhostPaintingVariants.TAG,GhostPaintingVariants.id(key,vertical).toString());
        });
        return stack;
    }

    public static ModularGhostEntity frame(ServerLevel level,BlockPos pos,Direction facing,String key,double revival){
        return frame(level,pos,facing,item(key,revival));
    }
    public static boolean isFrame(ModularGhostEntity entity) {
        return entity.wall()!=null && entity.wall().shape().equals(GhostPaintingModule.ID);
    }
    public static ModularGhostEntity frame(net.minecraft.world.level.Level level,BlockPos pos,Direction facing,ItemStack stack){
        var frame=new ModularGhostEntity(ModEntities.MODULAR_GHOST.get(),level);
        frame.installWall(stack,facing);
        frame.setPos(frame.wall().center(pos));
        return frame;
    }
    /** 手动放置与自动生成走同一登记路径，只接受真正位于目标世界内的出口。 */
    public static void registerExit(ServerLevel level,ModularGhostEntity frame){
        var book=PaintingWorlds.get(level.getServer());
        for(var entry:frame.getModules()){
            if(!entry.id().equals(GhostPaintingModule.ID))continue;
            String key=GhostPaintingModule.boundWorld(entry);
            var world=book.find(key);
            if(world!=null && world.contains(level,frame.blockPosition()))
                book.mark(key,new PaintingWorlds.Exit(frame.getUUID(),frame.blockPosition(),frame.getDirection()));
        }
    }

    private boolean give(ItemStack stack){
        if(anchor instanceof Player player)return player.getInventory().add(stack);
        return level.addFreshEntity(new ItemEntity(level,origin.x,origin.y,origin.z,stack));
    }
    @Override public boolean produce(String key,double revival){
        return catalog().find(key)!=null && give(item(key,revival));
    }
    /** 仅命中准星方向最近的可见画框。背包满时保留实体，绝不丢弃其模块数据。 */
    @Override public boolean collect(double intensity){
        if(anchor==null)return false;
        Vec3 start=anchor.getEyePosition(),end=anchor.pick(8,1,false).getLocation();
        ModularGhostEntity best=null;
        double distance=Double.MAX_VALUE;
        for(var frame:level.getEntitiesOfClass(ModularGhostEntity.class,new AABB(start,end).inflate(.25),PaintingService::isFrame)){
            var hit=frame.getBoundingBox().inflate(.12).clip(start,end);
            if(hit.isPresent() && hit.get().distanceToSqr(start)<distance){
                best=frame;distance=hit.get().distanceToSqr(start);
            }
        }
        if(best==null || !GhostTransformations.allows(intensity,best) || !give(best.toItem()))return false;
        // 外来附着物不属于画本身，收画时单独返还。
        if(anchor instanceof Player player)GhostAttachments.recover(best,player);
        else for(var stack:GhostAttachments.detachAll(best))best.spawnAtLocation(stack);
        best.discard();return true;
    }
    @Override public boolean useFrame(LivingEntity visitor,String key,double revival){
        if(!(anchor instanceof ModularGhostEntity frame) || !isFrame(frame) || visitor.level()!=level || visitor.distanceToSqr(frame)>100)return false;
        return cross(visitor,key,revival,frame);
    }
    @Override public boolean travel(String key,double revival){
        return anchor instanceof LivingEntity visitor && cross(visitor,key,revival,null);
    }
    /** 每个实体按目标世界保存入口快照。回程优先定位原画框，画框被收走时使用原坐标。 */
    private boolean cross(LivingEntity visitor,String key,double revival,ModularGhostEntity frame){
        var book=catalog();
        var world=book.find(key);
        if(world==null || !visitor.isAlive() || visitor.isPassenger() || visitor.isVehicle())return false;
        // 画框以自身所在分区判定方向，主动穿行以使用者所在分区判定。
        boolean leave=world.contains(level,frame==null?visitor.blockPosition():frame.blockPosition());
        return transition(visitor,()->crossWorld(visitor,key,leave,frame,book,world,revival))!=null;
    }

    /** 在查询落脚点之前开始转场，覆盖目标区块生成时间。 */
    private Entity crossWorld(LivingEntity visitor,String key,boolean leave,ModularGhostEntity frame,PaintingWorlds book,World world,double revival){
        var routes=visitor.getPersistentData().getCompound(ROUTES).copy();
        ServerLevel destination;
        BlockPos arrival;
        Direction outward=null;
        float yaw=visitor.getYRot();
        if(leave){
            var point=routes.getCompound(key);
            // 旧人间都市存档没有来路，提供主世界出生点作为返回位置。
            if(!point.contains("level")){
                var home=level.getServer().overworld();
                point.putString("level",home.dimension().location().toString());
                point.putLong("pos",home.getSharedSpawnPos().asLong());
            }
            destination=level.getServer().getLevel(ResourceKey.create(Registries.DIMENSION,ResourceLocation.parse(point.getString("level"))));
            if(destination==null)return null;
            arrival=BlockPos.of(point.getLong("pos"));yaw=point.getFloat("yaw");
            destination.getChunkAt(arrival);
            if(point.hasUUID("frame") && destination.getEntity(point.getUUID("frame")) instanceof ModularGhostEntity original && isFrame(original)){
                arrival=original.blockPosition();
                outward=original.getDirection();
            }else if(point.contains("facing")){
                // 区块刚加载时画框实体可能还没有加入世界。
                outward=Direction.from2DDataValue(point.getInt("facing"));
            }
            routes.remove(key);
        }else{
            destination=world.level(level.getServer());
            if(destination==null || !ensureExit(book,world,destination,revival))return null;
            var exit=book.exit(key);
            arrival=exit.pos();
            outward=exit.facing();
            remember(routes,key,level,visitor,frame);
        }
        BlockPos safe=safeArrival(destination,arrival,outward);
        if(safe==null)return null;
        if(outward!=null){
            // 画前有障碍时，按实际落点朝外，避免侧移后仍然面向画框。
            int dx=safe.getX()-arrival.getX(),dz=safe.getZ()-arrival.getZ();
            yaw=dx==0 && dz==0?outward.toYRot():(float)Math.toDegrees(Math.atan2(-dx,dz));
        }
        var moved=moveNow(visitor,destination,Vec3.atBottomCenterOf(safe),yaw);
        if(moved==null)return null;
        moved.getPersistentData().put(ROUTES,routes);return moved;
    }
    static void remember(CompoundTag routes,String key,ServerLevel origin,Entity visitor,ModularGhostEntity frame){
        remember(routes,key,origin,visitor,frame==null?visitor.blockPosition():frame.blockPosition(),frame==null?null:frame.getUUID());
        if(frame!=null)routes.getCompound(key).putInt("facing",frame.getDirection().get2DDataValue());
    }

    private static void remember(CompoundTag routes,String key,ServerLevel origin,Entity visitor,BlockPos pos,UUID frame){
        var point=new CompoundTag();
        point.putString("level",origin.dimension().location().toString());
        point.putLong("pos",pos.asLong());
        point.putFloat("yaw",visitor.getYRot());
        if(frame!=null)point.putUUID("frame",frame);
        routes.put(key,point);
    }

    /** 入画可能持续到入口区块卸载之后，只保存来路坐标和画框编号。 */
    static void rememberCapture(Entity visitor,String key,ServerLevel origin,BlockPos pos,UUID frame){
        var routes=visitor.getPersistentData().getCompound(ROUTES);
        remember(routes,key,origin,visitor,pos,frame);
        visitor.getPersistentData().put(ROUTES,routes);
    }
    /** 现实入画搬运玩家也走相同协议，怪物、物品和旁观者不会收到转场包。 */
    static Entity move(Entity entity,ServerLevel destination,Vec3 point,float yaw){
        if(!(entity instanceof ServerPlayer))return moveNow(entity,destination,point,yaw);
        return transition(entity,()->moveNow(entity,destination,point,yaw));
    }

    private static Entity transition(Entity entity,Supplier<Entity> travel){
        if(!(entity instanceof ServerPlayer player))return travel.get();
        PacketDistributor.sendToPlayer(player,PaintingTravelPayload.START);
        Entity moved=null;
        try{
            moved=travel.get();
            return moved;
        }finally{
            if(moved==null)PacketDistributor.sendToPlayer(player,PaintingTravelPayload.CANCEL);
            else{
                var level=player.serverLevel();
                String name=PaintingWorlds.get(level.getServer()).nameAt(level,player.blockPosition());
                PacketDistributor.sendToPlayer(player,new PaintingTravelPayload(PaintingTravelPayload.Stage.ARRIVED,name));
            }
        }
    }

    private static Entity moveNow(Entity entity,ServerLevel destination,Vec3 point,float yaw){
        destination.getChunkAt(BlockPos.containing(point));
        if(entity.level()==destination){
            if(entity instanceof ServerPlayer player){
                // 仅用三坐标重载会在传送包中保留客户端旧视角。
                player.teleportTo(destination,point.x,point.y,point.z,yaw,player.getXRot());
                if(player.position().distanceToSqr(point)>1.0E-6)return null;
            }else{
                entity.teleportTo(point.x,point.y,point.z);
                entity.setYRot(yaw);
            }
            entity.setYHeadRot(yaw);
            return entity;
        }
        return entity.changeDimension(new DimensionTransition(destination,point,Vec3.ZERO,yaw,entity.getXRot(),DimensionTransition.DO_NOTHING));
    }

    /** 优先选择有落脚点的位置。原区域被搬走时在入口下方补一个支撑方块。 */
    private static BlockPos safeArrival(ServerLevel level,BlockPos anchor,Direction outward){
        BlockPos pos=outward==null?anchor:anchor.relative(outward,2).below();
        BlockPos fallback=null;
        for(var test:BlockPos.withinManhattan(pos,4,5,4)){
            if(level.isOutsideBuildHeight(test) || !level.getWorldBorder().isWithinBounds(test))continue;
            if(!level.isEmptyBlock(test) || !level.isEmptyBlock(test.above())
                    || !level.getBlockState(test.below()).isFaceSturdy(level,test.below(),Direction.UP))continue;
            // 期望点在画前两格。优先在画的正面落脚，整面被堵时仍保留安全退路。
            if(outward==null || (test.getX()-anchor.getX())*outward.getStepX()
                    +(test.getZ()-anchor.getZ())*outward.getStepZ()>0)return test.immutable();
            if(fallback==null)fallback=test.immutable();
        }
        if(fallback!=null)return fallback;
        if(level.getWorldBorder().isWithinBounds(pos) && level.isEmptyBlock(pos) && level.isEmptyBlock(pos.above()) && level.isEmptyBlock(pos.below())
                && level.setBlockAndUpdate(pos.below(),Blocks.SMOOTH_STONE.defaultBlockState()))return pos;
        return null;
    }
    static boolean ensureExit(PaintingWorlds book,World world,ServerLevel destination,double revival){
        if(book.exit(world.key())!=null)return true;
        BlockPos center=world.spawn();
        if(world.key().equals("core")){
            for(var pos:BlockPos.betweenClosed(center.offset(-6,-1,-6),center.offset(6,-1,6)))
                if(destination.isEmptyBlock(pos))destination.setBlock(pos,Blocks.DEEPSLATE_TILES.defaultBlockState(),2);
        }
        var exit=frame(destination,center.offset(0,1,-3),Direction.SOUTH,world.key(),revival);
        if(!destination.addFreshEntity(exit))return false;
        return book.exit(world.key())!=null;
    }
    @Override public Capture capture(String name,double revival,double intensity){
        return PaintingCapture.run(level,domain.get(),name,revival,intensity,movementOwner);
    }
}
