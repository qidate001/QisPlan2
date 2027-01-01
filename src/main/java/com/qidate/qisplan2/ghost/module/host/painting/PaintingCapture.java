package com.qidate.qisplan2.ghost.module.host.painting;

import com.qidate.qisplan2.ghost.module.host.block.GhostBlockDataLocator;
import com.qidate.qisplan2.ghost.module.host.block.GhostBlockHosts;
import com.qidate.qisplan2.ghost.module.host.GhostTransformations;

import com.qidate.qisplan2.QisPlan2;
import com.qidate.qisplan2.core.ModDimensions;
import com.qidate.qisplan2.core.QisConfig;
import com.qidate.qisplan2.ghost.domain.GhostDomain;
import com.qidate.qisplan2.ghost.domain.GhostDomainManager;
import com.qidate.qisplan2.ghost.module.environment.PaintingAccess.Capture;
import com.qidate.qisplan2.ghost.module.host.painting.PaintingWorlds.World;
import com.qidate.qisplan2.ghost.partition.PartitionSpaceManager;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.border.WorldBorder;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.*;

/** 每服一份可续传的搬运任务。所有世界读写留在服务端主线程，区块由票据异步准备。 */
@EventBusSubscriber(modid=QisPlan2.MODID)
public final class PaintingCapture {
    private static final int FLAGS=Block.UPDATE_CLIENTS|Block.UPDATE_KNOWN_SHAPE|Block.UPDATE_SUPPRESS_DROPS|Block.UPDATE_MOVE_BY_PISTON;
    private static final TicketType<Long> TICKET=TicketType.create("qisplan2_painting",Long::compare);
    // 至多预取八个区块，限制空旷区域每 tick 新增的加载票数量。
    private static final int WINDOW=8;
    private record Cell(BlockPos pos,BlockState state,CompoundTag data){}

    private final ResourceKey<Level> dimension;
    final PaintingFootprint area;
    final World world;
    final BlockPos offset;
    private final BlockPos exitPos;
    private final int low,high;
    UUID entrance;
    UUID movementOwner;
    long index,blocks;
    int y,skippedBlocks;
    double revival;
    boolean layerPlaced;
    final Set<UUID> rejected=new HashSet<>();
    // 运行时票据不写存档，读档后按断点重新申请。
    private final Deque<Pending> pending=new ArrayDeque<>();
    private long nextIndex;

    private static final class Pending {
        final long index;
        final ChunkPos source,destination;
        final PaintingFootprint.Band band;
        boolean requested;
        long waitingSince;

        Pending(long index,ChunkPos source,ChunkPos destination,PaintingFootprint.Band band){
            this.index=index;
            this.source=source;
            this.destination=destination;
            this.band=band;
        }

        void requestTarget(ServerLevel target){
            if(!requested){
                target.getChunkSource().addRegionTicket(TICKET,destination,2,destination.toLong());
                requested=true;
            }
        }

        LevelChunk loadTarget(ServerLevel target){
            requestTarget(target);
            var chunk=loaded(target,destination);
            if(chunk==null)waitForLoad();
            return chunk;
        }

        void release(ServerLevel level,ServerLevel target){
            level.getChunkSource().removeRegionTicket(TICKET,source,2,source.toLong());
            if(requested)target.getChunkSource().removeRegionTicket(TICKET,destination,2,destination.toLong());
        }

        void waitForLoad(){
            if(waitingSince==0)waitingSince=System.nanoTime();
            else if(System.nanoTime()-waitingSince>120_000_000_000L)throw new IllegalStateException("Chunk load timeout");
        }
    }

    PaintingCapture(ResourceKey<Level> dimension,PaintingFootprint area,World world,BlockPos exitPos,int low,int high){
        this.dimension=dimension;
        this.area=area;
        this.world=world;
        this.offset=world.spawn().subtract(area.center());
        this.exitPos=exitPos;
        this.low=low;
        this.high=high;
        this.y=high;
    }

    /** 搬运期间，下落方块要等自身与支撑层都完成校验。 */
    public static boolean awaitingSupport(ServerLevel target,BlockPos pos){
        if(!target.dimension().equals(ModDimensions.PARTITION_DIMENSION))return false;
        var job=PaintingWorlds.get(target.getServer()).capture();
        return job!=null && job.awaitingSupport(pos);
    }

    boolean awaitingSupport(BlockPos pos){
        var sourcePos=pos.subtract(offset);
        // 最底层也要先完成当前层的写入，再允许无支撑的方块下落。
        return index<area.count() && sourcePos.getY()>=low && sourcePos.getY()<=high
                && sourcePos.getY()-1<=y && area.chunk(index).equals(new ChunkPos(sourcePos));
    }

    /** 确认时只冻结空间裁决和分区，不扫描远处地形。 */
    static Capture run(ServerLevel level,GhostDomain domain,String name,double revival,double intensity,UUID movementOwner){
        if(domain==null || !level.dimension().equals(domain.getDimension()))return Capture.CLOSED;
        if(!name.isBlank() && !PaintingWorlds.validName(name))return Capture.NAME;
        var server=level.getServer();
        var book=PaintingWorlds.get(server);
        if(book.capture()!=null)return Capture.BUSY;
        var target=server.getLevel(ModDimensions.PARTITION_DIMENSION);
        if(target==null)return Capture.PARTITION;
        var conflict=GhostDomainManager.get(level).conflict();
        double radius=conflict.radius(domain.getId());
        if(!(radius>0))return Capture.CLOSED;
        var area=PaintingFootprint.freeze(conflict,domain.getId(),intensity);
        // 仅受实际分区坐标和世界边界限制，区块数不决定能否发动。
        if(2L*area.rings()+1>(long)PartitionSpaceManager.REGIONS_PER_ROW*PartitionSpaceManager.REGION_CHUNKS)
            return Capture.PARTITION;
        var center=area.center();
        boolean cylinder=area.main().shape()==0;
        int low=cylinder?level.getMinBuildHeight():Math.max(level.getMinBuildHeight(),(int)Math.floor(domain.getY()-radius));
        int high=cylinder?level.getMaxBuildHeight()-1:Math.min(level.getMaxBuildHeight()-1,(int)Math.floor(domain.getY()+radius));
        if(low>high || low<target.getMinBuildHeight() || high>=target.getMaxBuildHeight())return Capture.HEIGHT;
        int r=(int)Math.ceil(radius);
        if(!fits(level.getWorldBorder(),center,r))return Capture.PARTITION;
        BlockPos exitPos=null;
        for(var test:BlockPos.withinManhattan(center.offset(0,1,-3),5,4,5)){
            if(test.getY()<=low || test.getY()>=high || !level.hasChunkAt(test) || !level.hasChunkAt(test.south(2)))continue;
            var front=test.south(2);
            if(level.isEmptyBlock(test) && level.isEmptyBlock(test.south()) && level.isEmptyBlock(front) && level.isEmptyBlock(front.below())){
                exitPos=test.immutable();break;
            }
        }
        if(exitPos==null)return Capture.EXIT;
        var world=book.reserve(server,name,area.span(),center);
        if(!fits(target.getWorldBorder(),world.spawn(),r))return Capture.PARTITION;
        if(level==target && Math.abs(world.spawn().getX()-center.getX())<=2*r
                && Math.abs(world.spawn().getZ()-center.getZ())<=2*r)return Capture.PARTITION;
        var job=new PaintingCapture(level.dimension(),area,world,exitPos,low,high);
        job.movementOwner=movementOwner;
        job.revival=revival;
        book.capture(job);
        job.notify(server,false,"start",world.name(),r);
        return Capture.SUCCESS;
    }

    private static boolean fits(WorldBorder border,BlockPos center,int radius){
        return border.isWithinBounds(center.offset(-radius,0,-radius)) && border.isWithinBounds(center.offset(radius,0,radius));
    }

    private void notify(MinecraftServer server,boolean overlay,String key,Object... args){
        var owner=server.getPlayerList().getPlayer(area.main().source());
        if(owner!=null)owner.displayClientMessage(Component.translatable("screen.qisplan2.domain.capture."+key,args),overlay);
    }

    /** 断点与画册一起保存。真正开始写地形前先公开两端，部分完成的画也有来路。 */
    private void open(ServerLevel level,ServerLevel target,PaintingWorlds book){
        var outer=PaintingService.frame(level,area.center().above(),Direction.SOUTH,world.key(),revival);
        var inner=PaintingService.frame(target,exitPos.offset(offset),Direction.SOUTH,world.key(),revival);
        try{
            if(!target.addFreshEntity(inner) || !level.addFreshEntity(outer))throw new IllegalStateException("Portal unavailable");
        }catch(RuntimeException ex){
            inner.discard();outer.discard();throw ex;
        }
        entrance=outer.getUUID();
        book.publish(world);
        PaintingGallery.refresh(level.getServer());
        book.mark(world.key(),new PaintingWorlds.Exit(inner.getUUID(),inner.blockPosition(),inner.getDirection()));
    }

    @SubscribeEvent
    public static void onTick(ServerTickEvent.Post event){
        var server=event.getServer();
        var book=PaintingWorlds.get(server);
        var job=book.capture();
        if(job==null)return;
        var level=server.getLevel(job.dimension);
        var target=server.getLevel(ModDimensions.PARTITION_DIMENSION);
        if(level==null || target==null)return;
        try{
            job.advance(level,target,book);
            if(job.index==job.area.count()){
                book.finish(job);
                job.notify(server,false,"done",job.world.name(),job.blocks,job.skippedBlocks,job.rejected.size());
            }else if(server.getTickCount()%100==0){
                job.notify(server,true,"progress",job.world.name(),job.index*100/job.area.count(),job.blocks);
            }
        }catch(RuntimeException failure){
            QisPlan2.LOGGER.error("Painting {} stopped at chunk {} y={}, {} blocks already transferred",
                    job.world.key(),job.area.chunk(job.index),job.y,job.blocks,failure);
            for(var part:job.pending)part.release(level,target);
            book.capture(null);
            job.notify(server,false,"failed",job.world.name(),job.blocks);
        }
    }

    private ChunkPos destination(ChunkPos chunk){
        return new ChunkPos(chunk.x+(offset.getX()>>4),chunk.z+(offset.getZ()>>4));
    }

    /** 预读只申请票据，不同步加载。纯空气区块等到找到实体时才需要画中的对应区块。 */
    private void prepare(ServerLevel level,ServerLevel target){
        nextIndex=Math.max(nextIndex,index);
        for(int n=0;n<64 && pending.size()<WINDOW && nextIndex<area.count();n++){
            long i=nextIndex++;
            var chunk=area.chunk(i);
            var band=area.band(chunk,low,high);
            if(band==null)continue;
            var part=new Pending(i,chunk,destination(chunk),band);
            level.getChunkSource().addRegionTicket(TICKET,chunk,2,chunk.toLong());
            pending.addLast(part);
        }
        for(var part:pending){
            if(part.requested)continue;
            var source=level.getChunkSource().getChunkNow(part.source.x,part.source.z);
            // isYSpaceEmpty 每次跨 16 格，起点要向下对齐，否则会漏掉末段。
            if(part.index==0 || (source!=null && !source.isYSpaceEmpty(part.band.bottom() & ~15,part.band.top())))
                part.requestTarget(target);
        }
    }

    private static LevelChunk loaded(ServerLevel level,ChunkPos chunk){
        if(!level.areEntitiesLoaded(chunk.toLong()))return null;
        return level.getChunkSource().getChunkNow(chunk.x,chunk.z);
    }

    /** 断点始终指向实际处理的位置，预取不推进存档。完成一个区块后可在预算内继续下一个。 */
    private void advance(ServerLevel level,ServerLevel target,PaintingWorlds book){
        long deadline=System.nanoTime()+QisConfig.PAINTING_CAPTURE_BUDGET_MS.get()*1_000_000L;
        prepare(level,target);
        while(!pending.isEmpty()){
            var part=pending.getFirst();
            var chunk=part.source;
            var source=loaded(level,chunk);
            if(source==null){
                part.waitForLoad();
                return;
            }
            // 兼容旧存档中按全域高度记录的游标。跳过无交集的区块时不能沿用上一块的层号。
            if(index!=part.index || y>part.band.top()){
                index=part.index;
                y=part.band.top();
                layerPlaced=false;
            }
            book.setDirty();
            if(entrance==null){
                if(loaded(target,part.destination)==null || !target.hasChunkAt(exitPos.offset(offset))){
                    part.waitForLoad();
                    return;
                }
                open(level,target,book);
            }
            int top=y;
            long before=blocks;
            try{
                if(!transferChunk(level,target,source,part,deadline))return;
            }finally{
                if(blocks!=before){
                    var changed=new AABB(chunk.getMinBlockX(),Math.max(y,part.band.bottom()),chunk.getMinBlockZ(),
                            chunk.getMinBlockX()+16,top+1,chunk.getMinBlockZ()+16);
                    refreshPaths(level,changed);
                    refreshPaths(target,changed.move(offset));
                }
            }
            part.release(level,target);
            pending.removeFirst();
            index++;
            y=high;
            if(System.nanoTime()>=deadline)return;
        }
        if(index!=nextIndex){
            index=nextIndex;
            y=high;
            layerPlaced=false;
            book.setDirty();
        }
    }

    /** 自上而下。连续空段合并为一次实体查询，有方块的层仍在落脚点就位后才搬上方实体。 */
    private boolean transferChunk(ServerLevel level,ServerLevel target,LevelChunk source,Pending part,long deadline){
        int bottom=part.band.bottom();
        LevelChunk dest=null;
        // 同一 tick 处理连续实心地层时，一次空查询可覆盖整个区段。跨 tick 后重新检查。
        int emptyDownTo=Integer.MAX_VALUE;
        while(y>=bottom){
            int from=y;
            if(!layerPlaced){
                while(from>=bottom && source.getSection(level.getSectionIndex(from)).hasOnlyAir())
                    from=(from & ~15)-1;
                if(from==y){
                    if(dest==null)dest=part.loadTarget(target);
                    if(dest==null)return false;
                    transferLayer(level,target,source,dest,part.source);
                    layerPlaced=true;
                }else{
                    from=Math.max(bottom,from+1);
                }
            }
            int min=from==bottom?from:from+1;
            int max=y==part.band.top()?y+1:y+2;
            if(min<emptyDownTo){
                int scanMin=from==y?Math.max(bottom,min & ~15):min;
                var entities=PaintingPassengers.query(this,level,part.source,scanMin,max);
                if(entities.isEmpty())emptyDownTo=scanMin;
                else {
                    // 未铺好脚下地形的实体留到对应层再处理。
                    if(scanMin<min)entities.removeIf(entity->entity.getY()<min);
                    if(!entities.isEmpty()){
                        if(dest==null)dest=part.loadTarget(target);
                        if(dest==null)return false;
                        if(!PaintingPassengers.move(this,level,target,entities,deadline))return false;
                    }
                }
            }
            part.waitingSince=0;
            layerPlaced=false;
            y=from-1;
            if(System.nanoTime()>=deadline)return y<bottom;
        }
        return true;
    }

    /** 目标冲突或缺失方块实体时保留源格。异常仅回退当前小批，已完成的区块保持可访问。 */
    private void transferLayer(ServerLevel level,ServerLevel target,LevelChunk source,LevelChunk dest,ChunkPos chunk){
        var section=source.getSection(level.getSectionIndex(y));
        var destination=dest.getSection(target.getSectionIndex(y));
        boolean whole=area.coversLayer(chunk,y);
        var cells=new ArrayList<Cell>(whole?256:32);
        var cursor=new BlockPos.MutableBlockPos();
        // 分区平移始终按整区块对齐，两端的段内坐标相同。
        for(int z=0;z<16;z++){
            for(int x=0;x<16;x++){
                var state=section.getBlockState(x,y & 15,z);
                if(state.isAir())continue;
                cursor.set(chunk.getMinBlockX()+x,y,chunk.getMinBlockZ()+z);
                if(!whole && !area.owns(Vec3.atCenterOf(cursor)))continue;
                if(!GhostTransformations.allows(area.main().strength(),level,cursor,state)){
                    skippedBlocks++;continue;
                }
                var be=state.hasBlockEntity()?level.getBlockEntity(cursor):null;
                // 多格宿主的从属格可能声明方块实体，但仅主格真正保存数据。
                boolean missing=state.hasBlockEntity() && be==null;
                if(missing && state.getBlock() instanceof GhostBlockDataLocator){
                    var data=GhostBlockHosts.dataPosition(level,cursor);
                    missing=data==null || data.equals(cursor) || level.getBlockEntity(data)==null;
                }
                if(missing || !destination.getBlockState(x,y & 15,z).isAir()){
                    skippedBlocks++;continue;
                }
                cells.add(new Cell(cursor.immutable(),state,be==null?null:be.saveWithFullMetadata(level.registryAccess())));
            }
        }
        if(cells.isEmpty())return;
        boolean clearing=false;
        try{
            place(target,dest,cells,offset);
            clearing=true;
            erase(level,source,cells,BlockPos.ZERO);
            blocks+=cells.size();
        }catch(RuntimeException ex){
            if(clearing)place(level,source,cells,BlockPos.ZERO);
            erase(target,dest,cells,offset);
            throw ex;
        }
    }
    /** 直接写已持票的区块，保留高度图、光照、POI、隔绝和区块增量同步。
     * 普通方块跳过 sendBlockUpdated 的逐格全维度寻路扫描，特殊方块仍由世界处理。 */
    private static void write(ServerLevel level,LevelChunk chunk,BlockPos pos,BlockState state,boolean special){
        if(special || level.captureBlockSnapshots || level.isDebug()){
            level.setBlock(pos,state,FLAGS);
            return;
        }
        var old=chunk.setBlockState(pos,state,true);
        if(old==null)return;
        level.markAndNotifyBlock(pos,chunk,old,state,FLAGS & ~Block.UPDATE_CLIENTS,0);
        level.getChunkSource().blockChanged(pos);
        level.getPathTypeCache().invalidate(pos);
    }

    /** 一批改动只检查附近正在移动的生物，路径节点接触改变区域才重新规划。 */
    private static void refreshPaths(ServerLevel level,AABB changed){
        var bounds=changed.inflate(1);
        for(var mob:level.getEntitiesOfClass(Mob.class,changed.inflate(16),m->!m.getNavigation().isDone())){
            var nav=mob.getNavigation();
            var path=nav.getPath();
            if(path==null)continue;
            for(int i=path.getNextNodeIndex();i<path.getNodeCount();i++){
                var node=path.getNode(i);
                if(bounds.contains(node.x+.5,node.y+.5,node.z+.5)){
                    nav.recomputePath();
                    break;
                }
            }
        }
    }

    /** 同一批先重建所有方块，再恢复带组件的完整 NBT。 */
    private static void place(ServerLevel level,LevelChunk chunk,List<Cell> cells,BlockPos offset){
        for(var cell:cells){
            var pos=cell.pos.offset(offset);
            write(level,chunk,pos,cell.state,cell.data!=null);
            if(chunk.getBlockState(pos)!=cell.state)throw new IllegalStateException("Cannot restore "+pos+" expected "+cell.state+" found "+chunk.getBlockState(pos));
        }
        for(var cell:cells)if(cell.data!=null){
            var pos=cell.pos.offset(offset);
            var be=Objects.requireNonNull(level.getBlockEntity(pos));
            // saveWithFullMetadata 已创建独立快照，回滚时同样先重写坐标。
            var tag=cell.data;
            tag.putInt("x",pos.getX());tag.putInt("y",pos.getY());tag.putInt("z",pos.getZ());
            be.loadWithComponents(tag,level.registryAccess());
            be.setChanged();
            level.sendBlockUpdated(pos,cell.state,cell.state,Block.UPDATE_CLIENTS);
        }
    }
    private static void erase(ServerLevel level,LevelChunk chunk,List<Cell> cells,BlockPos offset){
        for(var cell:cells){
            var pos=cell.pos.offset(offset);
            if(cell.data!=null)level.removeBlockEntity(pos);
            write(level,chunk,pos,Blocks.AIR.defaultBlockState(),cell.data!=null);
            if(!chunk.getBlockState(pos).isAir())throw new IllegalStateException("Cannot clear "+pos);
        }
    }

    CompoundTag save(){
        var tag=new CompoundTag();
        tag.putString("dimension",dimension.location().toString());
        tag.put("area",area.save());
        tag.putString("key",world.key());
        tag.putString("name",world.name());
        tag.putLong("region",world.region());
        tag.putInt("span",world.span());
        tag.putLong("spawn",world.spawn().asLong());
        tag.putLong("exitPos",exitPos.asLong());
        if(movementOwner!=null)tag.putUUID("movementOwner",movementOwner);
        if(entrance!=null)tag.putUUID("entrance",entrance);
        tag.putInt("low",low);
        tag.putInt("high",high);
        tag.putDouble("revival",revival);
        tag.putInt("y",y);
        tag.putBoolean("layerPlaced",layerPlaced);
        tag.putLong("index",index);
        tag.putLong("blocks",blocks);
        tag.putInt("skippedBlocks",skippedBlocks);
        var ids=new ListTag();
        for(var id:rejected)ids.add(NbtUtils.createUUID(id));
        tag.put("rejected",ids);
        return tag;
    }

    static PaintingCapture load(CompoundTag tag){
        var world=new World(tag.getString("key"),tag.getString("name"),tag.getLong("region"),
                BlockPos.of(tag.getLong("spawn")),tag.getInt("span"));
        var job=new PaintingCapture(ResourceKey.create(Registries.DIMENSION,ResourceLocation.parse(tag.getString("dimension"))),
                PaintingFootprint.load(tag.getList("area",Tag.TAG_COMPOUND)),world,BlockPos.of(tag.getLong("exitPos")),
                tag.getInt("low"),tag.getInt("high"));
        if(tag.hasUUID("movementOwner"))job.movementOwner=tag.getUUID("movementOwner");
        if(tag.hasUUID("entrance"))job.entrance=tag.getUUID("entrance");
        job.revival=tag.getDouble("revival");
        job.y=tag.getInt("y");
        job.layerPlaced=tag.getBoolean("layerPlaced");
        job.index=tag.getLong("index");
        job.blocks=tag.getLong("blocks");
        job.skippedBlocks=tag.getInt("skippedBlocks");
        for(var id:tag.getList("rejected",Tag.TAG_INT_ARRAY))job.rejected.add(NbtUtils.loadUUID(id));
        return job;
    }
}
