package com.qidate.qisplan2.ghost.module.host.painting;

import com.qidate.qisplan2.ghost.domain.GhostDomainConflict;
import com.qidate.qisplan2.ghost.domain.GhostDomainConflict.Node;
import com.qidate.qisplan2.ghost.partition.PartitionSpaceManager;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** 施放瞬间的有效领地。只保存本域和实际扣除的形状，不保留世界、实体或整片地形。 */
record PaintingFootprint(Node main,List<Cut> cuts) {
    record Cut(Node area, double protectedRadius) {}
    static PaintingFootprint freeze(GhostDomainConflict.Result result,UUID id,double intensity){
        var owner=result.nodes().stream().filter(n->n.id().equals(id)).findFirst().orElseThrow();
        var cuts=new ArrayList<Cut>();
        for(var n:result.nodes()) if(result.cuts(id,n.id()))
            cuts.add(new Cut(snapshot(n,result.cutRadius(owner,n)),result.protectedRadius(owner,n)));
        var main=new Node(id,owner.center(),result.radius(id),intensity,owner.shape(),owner.source(),owner.region(),owner.isolation());
        return new PaintingFootprint(main,List.copyOf(cuts));
    }

    private static Node snapshot(Node n,double radius){
        return new Node(n.id(),n.center(),radius,n.strength(),n.shape(),n.source(),n.region(),n.isolation());
    }

    /** 只有没有裁剪、没有隔绝区的凸形鬼域才能整层通过。边缘仍用原始几何。 */
    boolean coversLayer(ChunkPos chunk,int y){
        if(!cuts.isEmpty() || main.region()!=null || (main.isolation()!=null && !main.isolation().isEmpty()))return false;
        var c=main.center();
        double dx=Math.abs(chunk.getMinBlockX()+8.0-c.x)+7.5;
        double dz=Math.abs(chunk.getMinBlockZ()+8.0-c.z)+7.5;
        double dy=main.shape()==1 ? y+.5-c.y : 0;
        return dx*dx+dy*dy+dz*dz<=main.radius()*main.radius();
    }

    boolean owns(Vec3 pos){
        if(!main.contains(pos,main.radius()))return false;
        for(int i=0;i<cuts.size();i++){
            var cut=cuts.get(i);
            if(cut.area().contains(pos,cut.area().radius()) && !main.contains(pos,cut.protectedRadius()))return false;
        }
        return true;
    }

    BlockPos center(){return BlockPos.containing(main.center());}
    int rings(){return (int)Math.ceil(main.radius()/16);}
    long count(){long width=2L*rings()+1;return width*width;}
    int span(){return Math.ceilDiv(2*rings()+1,PartitionSpaceManager.REGION_CHUNKS);}

    /** 方形螺旋。断点只需序号，不必生成或保存区块队列。 */
    ChunkPos chunk(long index){
        int x=center().getX()>>4,z=center().getZ()>>4;
        if(index==0)return new ChunkPos(x,z);
        int r=(int)((Math.sqrt(index)+1)/2);
        int side=2*r;
        int i=(int)(index-(long)(side-1)*(side-1));
        return switch(i/side){
            case 0 -> new ChunkPos(x+r,z-r+1+i);
            case 1 -> new ChunkPos(x+r-1-i%side,z+r);
            case 2 -> new ChunkPos(x-r,z+r-1-i%side);
            default -> new ChunkPos(x-r+1+i%side,z-r);
        };
    }

    /** 对最近的水平点求球体高度范围，保守覆盖实体脚坐标，仍由 owns 精确判定。 */
    record Band(int bottom,int top) {}

    Band band(ChunkPos chunk,int low,int high){
        var c=main.center();
        double dx=c.x-Math.clamp(c.x,chunk.getMinBlockX(),chunk.getMinBlockX()+16);
        double dz=c.z-Math.clamp(c.z,chunk.getMinBlockZ(),chunk.getMinBlockZ()+16);
        double horizontal=dx*dx+dz*dz;
        double squared=main.radius()*main.radius();
        if(horizontal>squared)return null;
        if(main.shape()==0)return new Band(low,high);
        double extent=Math.sqrt(squared-horizontal);
        int bottom=Math.max(low,(int)Math.floor(c.y-extent));
        int top=Math.min(high,(int)Math.floor(c.y+extent));
        return bottom<=top?new Band(bottom,top):null;
    }

    ListTag save(){
        var list=new ListTag();
        write(list,main);
        for(var cut:cuts){
            write(list,cut.area());
            if(cut.protectedRadius()>0)list.getCompound(list.size()-1).putDouble("protectedRadius",cut.protectedRadius());
        }
        return list;
    }

    private static void write(ListTag list,Node node){
        var tag=new CompoundTag();
        tag.putUUID("id",node.id());
        tag.putUUID("source",node.source());
        tag.putDouble("x",node.center().x);
        tag.putDouble("y",node.center().y);
        tag.putDouble("z",node.center().z);
        tag.putDouble("radius",node.radius());
        tag.putDouble("strength",node.strength());
        tag.putInt("shape",node.shape());
        if(node.region()!=null)tag.putUUID("region",node.region());
        if(node.isolation()!=null){
            var boxes=new ListTag();
            for(var b:node.isolation()){
                var box=new CompoundTag();
                box.putDouble("x0",b.minX);box.putDouble("y0",b.minY);box.putDouble("z0",b.minZ);
                box.putDouble("x1",b.maxX);box.putDouble("y1",b.maxY);box.putDouble("z1",b.maxZ);
                boxes.add(box);
            }
            tag.put("boxes",boxes);
        }
        list.add(tag);
    }

    static PaintingFootprint load(ListTag list){
        var nodes=new ArrayList<Node>();
        for(var raw:list){
            var tag=(CompoundTag)raw;
            var center=new Vec3(tag.getDouble("x"),tag.getDouble("y"),tag.getDouble("z"));
            var boxes=new ArrayList<AABB>();
            for(var item:tag.getList("boxes",Tag.TAG_COMPOUND)){
                var b=(CompoundTag)item;
                boxes.add(new AABB(b.getDouble("x0"),b.getDouble("y0"),b.getDouble("z0"),
                        b.getDouble("x1"),b.getDouble("y1"),b.getDouble("z1")));
            }
            nodes.add(new Node(tag.getUUID("id"),center,tag.getDouble("radius"),tag.getDouble("strength"),tag.getInt("shape"),
                    tag.getUUID("source"),tag.hasUUID("region")?tag.getUUID("region"):null,tag.contains("boxes")?boxes:null));
        }
        var cuts=new ArrayList<Cut>();
        for(int i=1;i<nodes.size();i++)cuts.add(new Cut(nodes.get(i),list.getCompound(i).getDouble("protectedRadius")));
        return new PaintingFootprint(nodes.getFirst(),List.copyOf(cuts));
    }
}
