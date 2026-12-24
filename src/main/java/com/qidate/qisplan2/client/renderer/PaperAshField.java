package com.qidate.qisplan2.client.renderer;

import net.minecraft.util.Mth;

/** 可重复查询的三维纸灰场。只用世界列、纵向序号和时间确定轨迹，不保留粒子实体。 */
public final class PaperAshField {
    // 每列的平均垂直间隔。两种画质都比原来少约 22% 的灰屑。
    private static final double STEP=1.6;
    private PaperAshField(){}

    /** 种子决定大小、颜色及翻转相位，渲染器只消费最终世界坐标。 */
    @FunctionalInterface
    public interface Sink {
        void accept(long seed,double x,double y,double z,double seconds);
    }

    /** 整数散列保留远处分区的精度，移动相机不会重新播种。 */
    private static long mix(long value){
        value=(value^(value>>>30))*0xbf58476d1ce4e5b9L;
        value=(value^(value>>>27))*0x94d049bb133111ebL;
        return value^(value>>>31);
    }

    /** 相机只裁剪候选范围。纵向序号随下落反推，跨格和跨层均不重置纸片。 */
    public static void sample(double cx,double cy,double cz,double seconds,int radius,boolean lite,Sink sink){
        int x0=Mth.floor(cx),z0=Mth.floor(cz);
        double limit=radius*radius;
        for(int x=x0-radius-1;x<=x0+radius+1;x++){
            for(int z=z0-radius-1;z<=z0+radius+1;z++){
                double dx=x+.5-cx,dz=z+.5-cz;
                if(dx*dx+dz*dz>(radius+1.0)*(radius+1.0))continue;
                long column=mix(((long)x<<32)^(z&0xffffffffL));
                double fall=seconds*(.43+.32*((column>>>48)/65536.0));
                long center=(long)Math.floor((cy+fall)/STEP);
                int span=(int)Math.ceil(radius/STEP)+1;
                for(long k=center-span;k<=center+span;k++){
                    long seed=mix(column+k*0x9e3779b97f4a7c15L);
                    if(lite && seed<0)continue;
                    double y=(k+.12+.76*((seed>>>16)&255)/255.0)*STEP-fall;
                    double dy=y-cy;
                    if(dy*dy>=limit)continue;
                    float phase=(float)((seconds*(.68+.24*((seed>>>24)&255)/255.0))% (Math.PI*2))
                            +(seed&255)*.024543693F;
                    double px=x+.15+.7*((seed>>>8)&255)/255.0+.22*Mth.sin(phase);
                    double pz=z+.15+.7*((seed>>>32)&255)/255.0+.17*Mth.cos(phase);
                    if((px-cx)*(px-cx)+dy*dy+(pz-cz)*(pz-cz)<limit)
                        sink.accept(seed,px,y,pz,seconds);
                }
            }
        }
    }
}
