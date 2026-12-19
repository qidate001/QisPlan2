package com.qidate.qisplan2.client.renderer;

/** 与穿画转场最深处相同的多重水墨扰动。所有未成画的画框共用一张低分辨率纹理。 */
public final class PaintingInk {
    private PaintingInk(){}
    public static final int WIDTH=160,HEIGHT=112;
    @FunctionalInterface public interface Pixel { void put(int x,int y,int abgr); }

    private static final float[] NOISE=new float[256*256];
    static {
        var random=new java.util.Random(0x716973L);
        for(int i=0;i<NOISE.length;i++)NOISE[i]=random.nextFloat();
    }
    private static float sample(int x,int y){return NOISE[((y&255)<<8)|(x&255)];}
    private static float smooth(float t){return t*t*(3-2*t);}
    private static float wash(float x,float y){
        int i=(int)Math.floor(x),j=(int)Math.floor(y);
        float u=smooth(x-i),v=smooth(y-j);
        float a=sample(i,j),b=sample(i,j+1);
        return (1-v)*(a+(sample(i+1,j)-a)*u)+v*(b+(sample(i+1,j+1)-b)*u);
    }
    public static void paint(long millis,Pixel out){
        float t=(millis%2_560_000L)*.001f;
        for(int y=0;y<HEIGHT;y++)for(int x=0;x<WIDTH;x++){
            float u=(x-WIDTH*.5f)/HEIGHT,v=(y-HEIGHT*.5f)/HEIGHT;
            float q=u+.38f*(wash(3.7f*u-.2f*t,3.7f*v+.1f*t)-.5f);
            float r=v+.38f*(wash(4.1f*u+.1f*t,4.1f*v-.2f*t+8)-.5f);
            float a=q+.11f*(wash(q*7+.1f*t,r*7)-.5f);
            float b=r+.11f*(wash(q*8+21,r*8-.2f*t)-.5f);
            float water=.62f*wash(a*3-.2f*t,b*4+.1f*t)+.26f*wash(a*11+.1f*t,b*16+4)+.12f*wash(a*51,b*32);
            float edge=u*u+v*v;
            int grey=(int)(24+190*smooth(Math.clamp((water-.2f)/.58f,0f,1f))
                    +15*sample(x,y)-24*edge);
            out.put(x,y,0xff000000|((grey-4)<<16)|(grey<<8)|(grey+3));
        }
    }
}
