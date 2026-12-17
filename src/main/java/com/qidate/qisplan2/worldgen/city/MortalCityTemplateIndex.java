package com.qidate.qisplan2.worldgen.city;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.Tag;
import net.minecraft.nbt.TagTypes;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;
import java.util.zip.GZIPInputStream;

/**
 * 城市模板的两阶段读取器。规划只读 size；第一次放置才顺序解压方块列表。
 * 原版 gzip 无法按区块随机跳转，因此只保留紧凑的调色板编号及有额外数据的方块。
 * 需要某一片时才恢复这一片的 NBT，避免同时构造整栋楼的数百万个复合标签。
 */
final class MortalCityTemplateIndex {
    record Size(int width,int height,int depth) {}

    private final Size size;
    private final CompoundTag metadata = new CompoundTag();
    private final Slice[] slices;
    private final int stride;

    private MortalCityTemplateIndex(Size size) {
        this.size=size;
        stride=(size.depth+15)/16;
        slices=new Slice[((size.width+15)/16)*stride];
    }

    /** 空位编码为零，空气也是有效状态，必须和结构中未声明的位置分开。 */
    private static final class Slice {
        final char[] states;
        final Map<Integer, CompoundTag> extra = new HashMap<>();
        Slice(int height) { states=new char[256*height]; }
    }

    /** 读取带名称的根复合标签，兼容 size 不在首位的数据包。 */
    private static void root(DataInputStream in) throws IOException {
        if(in.readUnsignedByte()!=Tag.TAG_COMPOUND)throw new IOException("Expected compound structure root");
        in.readUTF();
    }

    /** 通常只需读到原始数据的第 27 字节。其余字段用原版跳过逻辑，不保留方块列表。 */
    static Size readSize(InputStream input) throws IOException {
        try(var in=new DataInputStream(new GZIPInputStream(input))){
            root(in);
            var budget=NbtAccounter.unlimitedHeap();
            for(int type;(type=in.readUnsignedByte())!=Tag.TAG_END;){
                if(in.readUTF().equals("size") && type==Tag.TAG_LIST){
                    if(in.readUnsignedByte()!=Tag.TAG_INT || in.readInt()!=3)throw new IOException("Invalid structure size");
                    return new Size(in.readInt(),in.readInt(),in.readInt());
                }
                TagTypes.getType(type).skip(in,budget);
            }
            throw new IOException("Missing structure size");
        }
    }

    /** 每次只读一条方块记录，调色板可以位于 blocks 之后。 */
    static MortalCityTemplateIndex read(InputStream input,Size size) throws IOException {
        var index=new MortalCityTemplateIndex(size);
        try(var in=new DataInputStream(new BufferedInputStream(new GZIPInputStream(input,65536),65536))){
            root(in);
            var budget=NbtAccounter.unlimitedHeap();
            boolean blocks=false;
            for(int type;(type=in.readUnsignedByte())!=Tag.TAG_END;){
                String name=in.readUTF();
                if(name.equals("blocks") && type==Tag.TAG_LIST){
                    int kind=in.readUnsignedByte(),count=in.readInt();
                    if(count<0 || (count>0 && kind!=Tag.TAG_COMPOUND))throw new IOException("Invalid block list");
                    byte[] field=new byte[5];
                    for(int i=0;i<count;i++)index.readBlock(in,budget,field);
                    blocks=true;
                } else if(name.equals("palette") || name.equals("palettes") || name.equals("size")){
                    index.metadata.put(name,TagTypes.getType(type).load(in,budget));
                } else TagTypes.getType(type).skip(in,budget);
            }
            var actual=index.metadata.getList("size",Tag.TAG_INT);
            if(!blocks || actual.getInt(0)!=size.width || actual.getInt(1)!=size.height || actual.getInt(2)!=size.depth
                    || !(index.metadata.contains("palette") || index.metadata.contains("palettes")))
                throw new IOException("Incomplete or changed structure");
        }
        return index;
    }

    /** 只解读坐标和状态两个热点字段，方块实体交给原版 NBT 读取器，支持任意字段顺序。 */
    private void readBlock(DataInputStream in,NbtAccounter budget,byte[] field) throws IOException {
        int x=-1,y=-1,z=-1,state=-1;
        CompoundTag nbt=null;
        for(int type;(type=in.readUnsignedByte())!=Tag.TAG_END;){
            // 高频字段都是 ASCII，复用缓冲区，避免每栋楼分配上千万个字符串。
            int length=in.readUnsignedShort();
            if(length<=field.length)in.readFully(field,0,length);else in.skipNBytes(length);
            if(type==Tag.TAG_LIST && matches(field,length,"pos")){
                if(in.readUnsignedByte()!=Tag.TAG_INT || in.readInt()!=3)throw new IOException("Invalid block position");
                x=in.readInt(); y=in.readInt(); z=in.readInt();
            } else if(type==Tag.TAG_INT && matches(field,length,"state"))state=in.readInt();
            else if(type==Tag.TAG_COMPOUND && matches(field,length,"nbt"))nbt=CompoundTag.TYPE.load(in,budget);
            else TagTypes.getType(type).skip(in,budget);
        }
        if(x<0 || x>=size.width || z<0 || z>=size.depth || y<0 || y>=size.height || state<0)
            throw new IOException("Invalid structure block at "+x+","+y+","+z);
        int key=(x>>4)*stride+(z>>4);
        Slice slice=slices[key];
        if(slice==null)slices[key]=slice=new Slice(size.height);
        int offset=(y<<8)|((z&15)<<4)|(x&15);
        slice.states[offset]=(char)Math.min(65535L,1L+state);
        if(nbt!=null || state>=65534){
            CompoundTag extra=new CompoundTag();
            if(nbt!=null)extra.put("nbt",nbt);
            extra.putInt("state",state);
            slice.extra.put(offset,extra);
        }
    }

    private static boolean matches(byte[] field,int length,String name){
        if(length!=name.length())return false;
        for(int i=0;i<length;i++)if(field[i]!=name.charAt(i))return false;
        return true;
    }

    /** 恢复模板局部绝对坐标，仍由原版结构放置器负责旋转、方块实体及区块裁剪。 */
    CompoundTag slice(int sx,int sz,int groundY,boolean decoration) {
        Slice slice=slices[sx*stride+sz];
        if(slice==null)return null;
        var palette=metadata.contains("palette")?metadata.getList("palette",10):metadata.getList("palettes",9).getList(0);
        var blocks=new ListTag();
        for(int k=0;k<slice.states.length;k++){
            int state=slice.states[k]-1;
            if(state<0)continue;
            int y=k>>8;
            var extra=slice.extra.isEmpty()?null:slice.extra.get(k);
            if(extra!=null)state=extra.getInt("state");
            if(decoration){
                String name=palette.getCompound(state).getString("Name");
                if(y<groundY || name.equals("minecraft:air") || name.equals("minecraft:structure_void")
                        || name.equals("minecraft:short_grass"))continue;
            }
            CompoundTag block=extra==null?new CompoundTag():extra.copy();
            var pos=new ListTag();
            pos.add(IntTag.valueOf(sx*16+(k&15)));
            pos.add(IntTag.valueOf(y));
            pos.add(IntTag.valueOf(sz*16+((k>>4)&15)));
            block.put("pos",pos);
            block.putInt("state",state);
            blocks.add(block);
        }
        if(blocks.isEmpty())return null;
        var part=metadata.copy();
        part.put("blocks",blocks);
        part.put("entities",new ListTag());
        return part;
    }
}
