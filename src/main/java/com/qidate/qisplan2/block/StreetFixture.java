package com.qidate.qisplan2.block;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.*;

/** 朝北模型以柱脚中心为原点，单位为 1/16 格。按方块切开碰撞体，横跨的牌面也能被选中。 */
public enum StreetFixture {
    BUS_STOP_SIGN(1.55f,1.25f,
            box(-2,0,-2,2,1,2),box(-1,0,-1,1,52,1),box(-13.2,26.5,-1,0,51,1)),
    DOUBLE_ROAD_SIGN(1.6f,1.3f,
            box(-2,0,-2,2,1,2),box(-1,0,-1,1,62.5,1),box(-11.6,50.5,-1.6,11.6,60.5,1)),
    PORT_BILLBOARD(.95f,.95f,
            box(-8,0,-8,8,2,8),box(-5.5,0,-5.5,5.5,81,5.5),
            box(-17,61,-1.5,17,69,1.5),box(-33,69,-1.5,33,75,1.5),
            box(-46,75,-1.5,46,80,1.5),box(-77,79,-6.5,77,82,6.5),
            box(-76,82,-7.9,76,144,7),box(-78,80,-18.2,77,82,-6),
            box(-77,82,-17.8,77,90,-17),box(-78,82,-7, -76,144,4),
            box(-55,144,-23.2,-47,150,-5),box(-4,144,-23.2,4,150,-5),box(47,144,-23.2,55,150,-5)),
    SINGLE_ARM_STREETLIGHT(1.55f,1.25f,
            box(-3.3,0,-3.3,3.3,1,3.3),box(-1.75,0,-1.75,1.75,152,1.75),
            box(-1.5,150,-14,1.5,155,1.5),box(-1.5,153,-27,1.5,158,-14),
            box(-3.75,154.8,-46.8,3.75,158.2,-24));

    public final float widthScale,heightScale;
    public final String id=name().toLowerCase(Locale.ROOT);
    public final Map<BlockPos,VoxelShape> shapes;
    public final List<BlockPos> sections;

    StreetFixture(float width,float height,AABB... boxes){
        widthScale=width;
        heightScale=height;
        Map<BlockPos,VoxelShape> parts=new LinkedHashMap<>();
        for(var b:boxes){
            for(int x=(int)Math.floor(b.minX);x<b.maxX;x++)
                for(int y=(int)Math.floor(b.minY);y<b.maxY;y++)
                    for(int z=(int)Math.floor(b.minZ);z<b.maxZ;z++){
                        var pos=new BlockPos(x,y,z);
                        var cut=b.intersect(new AABB(pos)).move(-x,-y,-z);
                        parts.merge(pos,Shapes.create(cut),Shapes::or);
                    }
        }
        shapes=Map.copyOf(parts);
        sections=parts.keySet().stream().filter(p->!p.equals(BlockPos.ZERO)).toList();
    }

    private static AABB box(double x,double y,double z,double ex,double ey,double ez){
        return new AABB((8+x)/16,y/16,(8+z)/16,(8+ex)/16,ey/16,(8+ez)/16);
    }

    public static BlockPos rotate(BlockPos offset,Direction facing){
        int x=offset.getX(),y=offset.getY(),z=offset.getZ();
        return switch(facing){
            case EAST -> new BlockPos(-z,y,x);
            case SOUTH -> new BlockPos(-x,y,-z);
            case WEST -> new BlockPos(z,y,-x);
            default -> offset;
        };
    }

    public VoxelShape shape(BlockPos offset,Direction facing){
        var shape=shapes.get(offset);
        if(facing==Direction.NORTH)return shape;
        var result=Shapes.empty();
        for(var b:shape.toAabbs()){
            var rotated=switch(facing){
                case EAST -> new AABB(1-b.maxZ,b.minY,b.minX,1-b.minZ,b.maxY,b.maxX);
                case SOUTH -> new AABB(1-b.maxX,b.minY,1-b.maxZ,1-b.minX,b.maxY,1-b.minZ);
                default -> new AABB(b.minZ,b.minY,1-b.maxX,b.maxZ,b.maxY,1-b.minX);
            };
            result=Shapes.or(result,Shapes.create(rotated));
        }
        return result;
    }
}
