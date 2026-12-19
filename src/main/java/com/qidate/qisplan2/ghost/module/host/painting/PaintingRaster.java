package com.qidate.qisplan2.ghost.module.host.painting;

import com.qidate.qisplan2.entity.painting.GhostPaintingVariants;
import com.qidate.qisplan2.network.payload.PaintingPhotos;
import java.io.*;
import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.Map;
import java.util.zip.CRC32;
import java.util.zip.DeflaterOutputStream;

/** 方块色快照。没有对世界、实体或客户端的引用，空层不分配体素。 */
final class PaintingRaster {
    static final int SIZE=112;
    private final int[][] layers;
    private final int[] heights=new int[SIZE*SIZE];
    private int x0=SIZE,z0=SIZE,x1=-1,z1=-1;
    PaintingRaster(int height){layers=new int[height][];}

    void set(int x,int y,int z,int rgb){
        if(layers[y]==null)layers[y]=new int[SIZE*SIZE];
        int i=z*SIZE+x;
        layers[y][i]=rgb|0xff000000;
        heights[i]=Math.max(heights[i],y+1);
        x0=Math.min(x0,x);x1=Math.max(x1,x);
        z0=Math.min(z0,z);z1=Math.max(z1,z);
    }

    Map<String,byte[]> render(String key){
        return Map.of(GhostPaintingVariants.id(key,false).getPath(),draw(false),
                GhostPaintingVariants.id(key,true).getPath(),draw(true));
    }

    private record View(double x,double y,double z,double sin,double cos,double pitch,double span){}

    /** 以地表中位数构图，竖幅更偏向突出的屋顶和树冠。优先选视线通畅的一侧。 */
    private View view(boolean tall){
        int[] sorted=Arrays.stream(heights).filter(v->v>0).sorted().toArray();
        if(sorted.length==0)return new View(56,30,20,0,1,.1,100);
        double ground=sorted[sorted.length/2];
        double span=Math.max(8,Math.max(x1-x0+1,z1-z0+1));
        double cx=(x0+x1+1)*.5,cz=(z0+z1+1)*.5;
        double best=-1,tx=cx,tz=cz,ty=ground;
        for(int z=z0;z<=z1;z++)for(int x=x0;x<=x1;x++){
            int h=heights[z*SIZE+x];
            if(h<=ground)continue;
            double score=h-ground-.32*Math.hypot(x-cx,z-cz);
            if(score>best){best=score;tx=x+.5;tz=z+.5;ty=h;}
        }
        double weight=tall?.68:.32;
        cx+=(tx-cx)*weight;cz+=(tz-cz)*weight;
        double focusY=ground+(ty-ground)*(tall?.54:.33);
        double distance=span*(tall?.34:.43);
        View selected=null;
        double lowest=Double.POSITIVE_INFINITY;
        for(int n=0;n<12;n++){
            double angle=Math.toRadians(n*30+(tall?14:28));
            double sin=Math.sin(angle),cos=Math.cos(angle);
            double px=cx-sin*distance,pz=cz-cos*distance;
            if(px<1||pz<1||px>=SIZE-1||pz>=SIZE-1)continue;
            double py=focusY+distance*(tall?.48:.58);
            for(int k=0;k<14;k++){
                double f=k/18.0;
                int height=heights[(int)(pz+cos*distance*f)*SIZE+(int)(px+sin*distance*f)];
                py=Math.max(py,focusY+(height+1.8-focusY)/(1-f));
            }
            double cost=py+.12*n;
            if(cost<lowest){
                lowest=cost;
                selected=new View(px,py,pz,sin,cos,Math.atan2(py-focusY,distance)-(tall?.065:.045),span);
            }
        }
        return selected!=null?selected:new View(56,ground+30,20,0,1,.35,span);
    }

    private byte[] draw(boolean tall){
        int w=PaintingPhotos.width(tall),h=PaintingPhotos.height(tall);
        var eye=view(tall);
        double cp=Math.cos(eye.pitch),sp=Math.sin(eye.pitch);
        double focal=h*(tall?.79:1.04);
        byte[] pixels=new byte[h*(w*3+1)];
        int out=0;
        for(int y=0;y<h;y++){
            pixels[out++]=0;
            for(int x=0;x<w;x++){
                int r=0,g=0,b=0;
                for(int sample=0;sample<2;sample++){
                    double u=(x+.25+.5*sample-w*.5)/focal;
                    double v=(h*.5-y-.75+.5*sample)/focal;
                    double forward=cp+v*sp;
                    int color=trace(eye,eye.sin*forward+eye.cos*u,v*cp-sp,eye.cos*forward-eye.sin*u);
                    r+=color>>16&255;g+=color>>8&255;b+=color&255;
                }
                double dx=(x+.5)/w-.5,dy=(y+.5)/h-.5;
                double gain=.5*(1-.26*(dx*dx+dy*dy));
                int grain=(hash(x,y)&7)-3;
                pixels[out++]=(byte)clamp(r*gain+grain+3);
                pixels[out++]=(byte)clamp(g*gain+grain+1);
                pixels[out++]=(byte)clamp(b*gain+grain);
            }
        }
        return png(w,h,pixels);
    }

    /** 沿射线跨越方块边界，按入射面、地表遮蔽和远景雾区分景深。 */
    private int trace(View eye,double dx,double dy,double dz){
        int x=(int)eye.x,y=(int)eye.y,z=(int)eye.z;
        int sx=dx>0?1:-1,sy=dy>0?1:-1,sz=dz>0?1:-1;
        double ix=1/Math.max(1e-9,Math.abs(dx)),iy=1/Math.max(1e-9,Math.abs(dy)),iz=1/Math.max(1e-9,Math.abs(dz));
        double ax=(sx>0?x+1-eye.x:eye.x-x)*ix;
        double ay=(sy>0?y+1-eye.y:eye.y-y)*iy;
        double az=(sz>0?z+1-eye.z:eye.z-z)*iz;
        double distance=0;
        int face=1;
        while(x>=0 && z>=0 && x<SIZE && z<SIZE && y>=0){
            if(y>=layers.length && sy>0)break;
            int color=y>=layers.length || layers[y]==null?0:layers[y][z*SIZE+x];
            if(color!=0){
                double light=face==1?(sy<0?1.14:.49):face==0?(sx>0?.94:.65):(sz>0?.74:.86);
                if(face==1 && sy<0){
                    for(int k=1;k<=12 && x>=k && z>=k;k++){
                        if(heights[(z-k)*SIZE+x-k]>y+1+k*.85){light*=.73;break;}
                    }
                }
                light*=.94+(hash(x+17*y,z)&255)*.00047;
                double a=eye.x+distance*dx,b=eye.y+distance*dy,c=eye.z+distance*dz;
                double u=face==0?c:a,v=face==1?c:b;
                if(u-Math.floor(u)<.026 || v-Math.floor(v)<.026)light*=.88;
                light+=((hash((int)(u*8),(int)(v*8))&15)-7)*.004;
                double fog=Math.clamp((distance/eye.span-.18)*.83,0,.92);
                return mix(shade(color,light),0xe5ddc9,fog*fog);
            }
            if(ax<ay && ax<az){x+=sx;distance=ax;ax+=ix;face=0;}
            else if(ay<az){y+=sy;distance=ay;ay+=iy;face=1;}
            else {z+=sz;distance=az;az+=iz;face=2;}
        }
        double sky=Math.clamp(dy+.16,0,.95);
        int base=mix(0xe6ddcb,0x64899e,Math.sqrt(sky));
        double cloud=.5+.22*Math.sin(dx*14+dz*7+dy*28)+.17*Math.sin(dx*21-dz*12-dy*45)+.11*Math.sin(dx*38+dy*96);
        return mix(base,0xfff7df,Math.clamp((cloud-.46)*sky*2.8,0,.62));
    }

    private static int hash(int x,int y){
        int n=x*0x1f1f1f1f+y*0x6c8e9cf5;
        n=(n^(n>>>16))*0x45d9f3b;
        return n^(n>>>16);
    }
    private static int clamp(double v){return Math.clamp((int)v,0,255);}
    private static int shade(int color,double value){
        return clamp((color>>16&255)*value)<<16 | clamp((color>>8&255)*value)<<8 | clamp((color&255)*value);
    }
    private static int mix(int a,int b,double t){
        return ((int)((a>>16&255)*(1-t)+(b>>16&255)*t)<<16)
                | ((int)((a>>8&255)*(1-t)+(b>>8&255)*t)<<8) | (int)((a&255)*(1-t)+(b&255)*t);
    }

    private static final long SIGNATURE=0x89504e470d0a1a0aL;
    static boolean valid(byte[] png,boolean vertical){
        if(png.length<45 || png.length>600000)return false;
        var in=ByteBuffer.wrap(png);
        if(in.getLong()!=SIGNATURE || in.getInt(12)!=0x49484452 || in.getInt(16)!=PaintingPhotos.width(vertical)
                || in.getInt(20)!=PaintingPhotos.height(vertical))return false;
        var crc=new CRC32();
        while(in.remaining()>=12){
            int n=in.getInt();
            if(n<0 || n>in.remaining()-8)return false;
            crc.reset();
            crc.update(png,in.position(),4+n);
            int type=in.getInt();
            in.position(in.position()+n);
            if(in.getInt()!=(int)crc.getValue())return false;
            if(type==0x49454e44)return !in.hasRemaining();
        }
        return false;
    }

    /** 固定 RGB8，逐行无过滤。专服和移动端都不依赖桌面图形库。 */
    private static byte[] png(int w,int h,byte[] pixels){
        try{
            var file=new ByteArrayOutputStream();
            var out=new DataOutputStream(file);
            out.writeLong(SIGNATURE);
            var header=ByteBuffer.allocate(13).putInt(w).putInt(h).put((byte)8).put((byte)2);
            chunk(out,"IHDR",header.array());
            var compressed=new ByteArrayOutputStream();
            try(var deflater=new DeflaterOutputStream(compressed)){deflater.write(pixels);}
            chunk(out,"IDAT",compressed.toByteArray());
            chunk(out,"IEND",new byte[0]);
            return file.toByteArray();
        }catch(IOException e){throw new UncheckedIOException(e);}
    }
    private static void chunk(DataOutputStream out,String name,byte[] data)throws IOException{
        var crc=new CRC32();
        var tag=name.getBytes(java.nio.charset.StandardCharsets.US_ASCII);
        out.writeInt(data.length);out.write(tag);out.write(data);
        crc.update(tag);crc.update(data);out.writeInt((int)crc.getValue());
    }
}
