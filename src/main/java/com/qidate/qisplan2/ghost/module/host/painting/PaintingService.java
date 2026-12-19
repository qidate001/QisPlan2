package com.qidate.qisplan2.ghost.module.host.painting;
import com.qidate.qisplan2.entity.painting.GhostPaintingVariants;
import net.minecraft.world.entity.item.ItemEntity;
import com.qidate.qisplan2.ghost.module.host.item.GhostItemData;

import com.qidate.qisplan2.core.*;
import com.qidate.qisplan2.entity.painting.GhostPaintingEntity;
import com.qidate.qisplan2.ghost.domain.GhostDomain;
import com.qidate.qisplan2.ghost.module.domain.GhostDirectory;
import com.qidate.qisplan2.ghost.module.environment.PaintingAccess;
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
public record PaintingService(ServerLevel level,Entity anchor,Vec3 origin,Supplier<GhostDomain> domain) implements PaintingAccess {
    private static final String ROUTES="QisPaintingRoutes";
    public static final String EXIT="PaintingExit";
    private PaintingWorlds catalog(){return PaintingWorlds.get(level.getServer());}
    @Override public List<GhostDirectory.Row> worlds(){return catalog().rows();}
    @Override public boolean rename(String key,String name){return catalog().rename(key,name);}

    /** 生成的门户是衍生载体。核心门票也不会复制出一个可驾驭的源头。 */
    public static ItemStack item(String key,boolean exit){
        var stack=new ItemStack(ModItems.GHOST_PAINTING.get());
        var entry=GhostPaintingModule.ticket(key);
        stack.set(ModDataComponents.GHOST_MODULES.get(),List.of(entry));
        CustomData.update(DataComponents.CUSTOM_DATA,stack,tag->{
            tag.putBoolean(EXIT,exit);
            tag.putString("PaintingVariant",GhostPaintingVariants.OROKIN.toString());
        });
        return stack;
    }

    public static GhostPaintingEntity frame(ServerLevel level,BlockPos pos,Direction facing,String key,boolean exit){
        var frame=new GhostPaintingEntity(ModEntities.GHOST_PAINTING.get(),level,pos);
        frame.setPaintingId(GhostPaintingVariants.OROKIN);frame.setContents(item(key,exit));frame.setFacing(facing);
        return frame;
    }
    /** 手动放置与自动生成走同一登记路径，只接受真正位于目标世界内的出口。 */
    public static void registerExit(ServerLevel level,GhostPaintingEntity frame){
        if(!frame.isExit())return;
        var book=PaintingWorlds.get(level.getServer());
        for(var entry:GhostItemData.getModules(frame.contents())){
            if(!entry.id().equals(GhostPaintingModule.ID))continue;
            String key=entry.customData().getString(GhostPaintingModule.WORLD);
            var world=book.find(key);
            if(world!=null && world.contains(level,frame.blockPosition()))
                book.mark(key,new PaintingWorlds.Exit(frame.getUUID(),frame.blockPosition(),frame.getFacing()));
        }
    }

    private boolean give(ItemStack stack){
        if(anchor instanceof Player player)return player.getInventory().add(stack);
        return level.addFreshEntity(new ItemEntity(level,origin.x,origin.y,origin.z,stack));
    }
    @Override public boolean produce(String key,boolean exit){
        return catalog().find(key)!=null && give(item(key,exit));
    }
    /** 仅命中准星方向最近的可见画框。背包满时保留实体，绝不丢弃其模块数据。 */
    @Override public boolean collect(){
        if(anchor==null)return false;
        Vec3 start=anchor.getEyePosition(),end=anchor.pick(8,1,false).getLocation();
        GhostPaintingEntity best=null;
        double distance=Double.MAX_VALUE;
        for(var frame:level.getEntitiesOfClass(GhostPaintingEntity.class,new AABB(start,end).inflate(.25))){
            var hit=frame.getBoundingBox().inflate(.12).clip(start,end);
            if(hit.isPresent() && hit.get().distanceToSqr(start)<distance){
                best=frame;distance=hit.get().distanceToSqr(start);
            }
        }
        if(best==null || !give(best.contents().copy()))return false;
        best.discard();return true;
    }
    @Override public boolean useFrame(LivingEntity visitor,String key){
        if(!(anchor instanceof GhostPaintingEntity frame) || visitor.level()!=level || visitor.distanceToSqr(frame)>100)return false;
        return cross(visitor,key,frame.isExit(),frame);
    }
    @Override public boolean travel(String key,boolean leave){
        return anchor instanceof LivingEntity visitor && cross(visitor,key,leave,null);
    }
    /** 每个实体按目标世界保存入口快照。回程优先定位原画框，画框被收走时使用原坐标。 */
    private boolean cross(LivingEntity visitor,String key,boolean leave,GhostPaintingEntity frame){
        var book=catalog();
        var world=book.find(key);
        if(world==null || !visitor.isAlive() || visitor.isPassenger() || visitor.isVehicle())return false;
        boolean inside=world.contains(level,visitor.blockPosition());
        if(inside!=leave)return false;
        return transition(visitor,()->crossWorld(visitor,key,leave,frame,book,world))!=null;
    }

    /** 在查询落脚点之前开始转场，覆盖目标区块生成时间。 */
    private Entity crossWorld(LivingEntity visitor,String key,boolean leave,GhostPaintingEntity frame,PaintingWorlds book,World world){
        var routes=visitor.getPersistentData().getCompound(ROUTES).copy();
        ServerLevel destination;
        BlockPos arrival;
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
            if(point.hasUUID("frame") && destination.getEntity(point.getUUID("frame")) instanceof GhostPaintingEntity original){
                arrival=original.blockPosition().relative(original.getFacing(),2).below();
                yaw=original.getFacing().toYRot();
            }
            routes.remove(key);
        }else{
            destination=world.level(level.getServer());
            if(destination==null || !ensureExit(book,world,destination))return null;
            var exit=book.exit(key);
            arrival=exit.pos().relative(exit.facing(),2).below();
            yaw=exit.facing().getOpposite().toYRot();
            remember(routes,key,level,visitor,frame);

        }
        BlockPos safe=safeArrival(destination,arrival);
        if(safe==null)return null;
        var moved=moveNow(visitor,destination,Vec3.atBottomCenterOf(safe),yaw);
        if(moved==null)return null;
        moved.getPersistentData().put(ROUTES,routes);return moved;
    }
    static void remember(CompoundTag routes,String key,ServerLevel origin,Entity visitor,GhostPaintingEntity frame){
        remember(routes,key,origin,visitor,frame==null?visitor.blockPosition():frame.blockPosition(),frame==null?null:frame.getUUID());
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
            PacketDistributor.sendToPlayer(player,moved==null?PaintingTravelPayload.CANCEL:PaintingTravelPayload.ARRIVED);
        }
    }

    private static Entity moveNow(Entity entity,ServerLevel destination,Vec3 point,float yaw){
        destination.getChunkAt(BlockPos.containing(point));
        if(entity.level()==destination){
            entity.teleportTo(point.x,point.y,point.z);
            if(entity instanceof ServerPlayer && entity.position().distanceToSqr(point)>1.0E-6)return null;
            entity.setYRot(yaw);return entity;
        }
        return entity.changeDimension(new DimensionTransition(destination,point,Vec3.ZERO,yaw,entity.getXRot(),DimensionTransition.DO_NOTHING));
    }

    /** 优先选择有落脚点的位置。原区域被搬走时在入口下方补一个支撑方块。 */
    static BlockPos safeArrival(ServerLevel level,BlockPos pos){
        for(var test:BlockPos.withinManhattan(pos,4,5,4)){
            if(level.isOutsideBuildHeight(test) || !level.getWorldBorder().isWithinBounds(test))continue;
            if(level.isEmptyBlock(test) && level.isEmptyBlock(test.above()) && level.getBlockState(test.below()).isFaceSturdy(level,test.below(),Direction.UP))
                return test.immutable();
        }
        if(level.getWorldBorder().isWithinBounds(pos) && level.isEmptyBlock(pos) && level.isEmptyBlock(pos.above()) && level.isEmptyBlock(pos.below())
                && level.setBlockAndUpdate(pos.below(),Blocks.SMOOTH_STONE.defaultBlockState()))return pos;
        return null;
    }
    static boolean ensureExit(PaintingWorlds book,World world,ServerLevel destination){
        if(book.exit(world.key())!=null)return true;
        BlockPos center=world.spawn();
        if(world.key().equals("core")){
            for(var pos:BlockPos.betweenClosed(center.offset(-6,-1,-6),center.offset(6,-1,6)))
                if(destination.isEmptyBlock(pos))destination.setBlock(pos,Blocks.DEEPSLATE_TILES.defaultBlockState(),2);
        }
        var exit=frame(destination,center.offset(0,1,-3),Direction.SOUTH,world.key(),true);
        if(!destination.addFreshEntity(exit))return false;
        registerExit(destination,exit);return book.exit(world.key())!=null;
    }
    @Override public Capture capture(String name){
        return PaintingCapture.run(level,domain.get(),name);
    }
}
