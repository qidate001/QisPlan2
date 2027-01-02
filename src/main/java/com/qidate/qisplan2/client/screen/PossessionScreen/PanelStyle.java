package com.qidate.qisplan2.client.screen.PossessionScreen;

import com.mojang.blaze3d.vertex.VertexConsumer;
import com.qidate.qisplan2.ghost.module.GhostModule;
import com.qidate.qisplan2.ghost.module.GhostModuleRegistry;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;

import static java.lang.Math.*;

/** 驭鬼面板共用的色板和矢量装饰。细线使用面板坐标，保留非整数缩放精度。 */
public final class PanelStyle {
    static final int TEXT = 0xfff4ecd9, MUTED = 0xffbdb6aa, GOLD = 0xffd7bb78,
            LIGHT = 0xffffedb3, TRACK = 0xff33303a, BASE = 0xe510101a;
    private PanelStyle() {}

    static int tint(int rgb, int alpha) {
        return (rgb & 0xffffff) | (clamp(alpha,0,255) << 24);
    }

    static int accent(ResourceLocation id) {
        var type = GhostModuleRegistry.get(id);
        return type == null ? GOLD : tint(type.panelColor(),255);
    }

    private static void vertex(GuiGraphics g, VertexConsumer v, double x, double y, int color) {
        v.addVertex(g.pose().last().pose(),(float)x,(float)y,0).setColor(color);
    }

    static void gradient(GuiGraphics g,double x,double y,double w,double h,int top,int bottom) {
        var v=g.bufferSource().getBuffer(RenderType.gui());
        vertex(g,v,x,y,top);
        vertex(g,v,x,y+h,bottom);
        vertex(g,v,x+w,y+h,bottom);
        vertex(g,v,x+w,y,top);
    }

    static void stroke(GuiGraphics g,double x,double y,double endX,double endY,double width,int start,int end) {
        double dx=endX-x,dy=endY-y,len=sqrt(dx*dx+dy*dy);
        if (len < .001) return;
        double a=dy*width/(2*len),b=-dx*width/(2*len);
        var v=g.bufferSource().getBuffer(RenderType.gui());
        vertex(g,v,x+a,y+b,start);
        vertex(g,v,x-a,y-b,start);
        vertex(g,v,endX-a,endY-b,end);
        vertex(g,v,endX+a,endY+b,end);
    }

    /** 从线芯到两侧衰减，避免叠画半透明矩形产生硬边。 */
    static void bloom(GuiGraphics g,double x,double y,double endX,double endY,double radius,int color) {
        double dx=endX-x, dy=endY-y, length=sqrt(dx*dx+dy*dy);
        if (length<.001) return;
        double a=radius*dy/length,b=-radius*dx/length;
        int clear=tint(color,0);
        var v=g.bufferSource().getBuffer(RenderType.gui());
        vertex(g,v,x+a,y+b,clear);
        vertex(g,v,x,y,color);
        vertex(g,v,endX,endY,color);
        vertex(g,v,endX+a,endY+b,clear);
        vertex(g,v,x,y,color);
        vertex(g,v,x-a,y-b,clear);
        vertex(g,v,endX-a,endY-b,clear);
        vertex(g,v,endX,endY,color);
    }

    static void jewel(GuiGraphics g,double x,double y,double r,int color) {
        var v=g.bufferSource().getBuffer(RenderType.gui());
        vertex(g,v,x,y-r,color);
        vertex(g,v,x-r,y,color);
        vertex(g,v,x,y+r,color);
        vertex(g,v,x+r,y,color);
    }

    // 中心向外衰减的椭圆辉光，无额外纹理或后处理。
    static void glow(GuiGraphics g,double x,double y,double rx,double ry,int color) {
        var v=g.bufferSource().getBuffer(RenderType.gui());
        int clear=tint(color,0);
        for (int i=0;i<16;i++) {
            vertex(g,v,x,y,color);
            vertex(g,v,x+rx*COS[i+1],y+ry*SIN[i+1],clear);
            vertex(g,v,x+rx*COS[i],y+ry*SIN[i],clear);
            vertex(g,v,x,y,color);
        }
    }
    private static final double[] COS=new double[17], SIN=new double[17];
    static {
        for (int i=0;i<=16;i++) {
            COS[i]=cos(PI*i/8);
            SIN[i]=sin(PI*i/8);
        }
    }

    /** 柔光波峰两侧渐隐，覆盖画布时没有固定的范围边线。 */
    static void wave(GuiGraphics g, double x, double y, double radius, double halfWidth, int color) {
        var v=g.bufferSource().getBuffer(RenderType.gui());
        int clear=tint(color,0);
        int steps=80;
        double cs=cos(2*PI/steps), sn=sin(2*PI/steps), dx=1, dy=0;
        double inner=max(0,radius-halfWidth), outer=radius+halfWidth;
        for(int i=0;i<steps;i++){
            double nx=cs*dx-sn*dy,ny=sn*dx+cs*dy;
            vertex(g,v,x+inner*dx,y+inner*dy,clear);
            vertex(g,v,x+inner*nx,y+inner*ny,clear);
            vertex(g,v,x+radius*nx,y+radius*ny,color);
            vertex(g,v,x+radius*dx,y+radius*dy,color);
            vertex(g,v,x+radius*dx,y+radius*dy,color);
            vertex(g,v,x+radius*nx,y+radius*ny,color);
            vertex(g,v,x+outer*nx,y+outer*ny,clear);
            vertex(g,v,x+outer*dx,y+outer*dy,clear);
            dx=nx;dy=ny;
        }
    }

    static void background(GuiGraphics g, double left, double top, double width, double height) {
        double phase=Util.getMillis()%8000*PI/4000;
        double bottom = top+height-1;
        gradient(g,left,top,width,height,0xec10101e,0xe8090913);
        glow(g,310,103,280,208,0x203f354e);
        glow(g,102,29,202,155,0x25c08c43);
        glow(g,498,288,212,136,0x16ad7f4e);
        // 固定的星屑只改变亮度，不随帧重新抽样。
        for(int i=1;i<=106;i++){
            int x=5+(i*173+i*i*7)%589, y=30+(i*71+i*i*11)%286;
            int alpha=(int)(35+21*sin(phase+i));
            jewel(g,x,y,i%7==0?.95:.45,tint(LIGHT,alpha));
        }
        gradient(g,0,0,600,26,0xf01c1b28,0xe60f0e18);
        stroke(g,0,26,600,26,.65,0xccddbc74,0x555d4d35);
        stroke(g,0,bottom,600,bottom,.6,0x456f6047,0xa0c9a567);
        for (int x:new int[]{1,599}) {
            stroke(g,x,top,x,bottom+1,.6,0x905f553e,0x375f553e);
            int end=x==1?20:580;
            stroke(g,x,top+1,end,top+1,1,LIGHT,tint(GOLD,0));
            stroke(g,x,bottom,end,bottom,1,LIGHT,tint(GOLD,0));
        }
        glow(g,18,13,22,12,tint(GOLD,(int)(54+12*sin(phase))));
        for (int sign:new int[]{-1,1}) {
            stroke(g,7,13,18,13+sign*6,.85,GOLD,LIGHT);
            stroke(g,18,13+sign*6,29,13,.85,LIGHT,GOLD);
        }
        jewel(g,18,13,3.1,LIGHT);
        jewel(g,18,13,1.5,0xff31273a);
    }

    static void tab(GuiGraphics g,int x,boolean active,boolean hovered) {
        if (active || hovered) {
            gradient(g,x,2,92,23,0x00edc677,tint(GOLD,active?60:27));
            glow(g,x+46,24,55,13,tint(GOLD,active?62:29));
            stroke(g,x+3,25,x+89,25,active?1.6:.75,GOLD,LIGHT);
            if (active) jewel(g,x+46,25,2.6,LIGHT);
        }
    }

    static void pane(GuiGraphics g,int x,int y,int w,int h) {
        gradient(g,x,y,w,h,0xd11c1b27,0xca0d0d17);
        stroke(g,x,y+.5,x+w,y+.5,.65,0x83dac18c,0x1edac18c);
        stroke(g,x,y+h-.5,x+w,y+h-.5,.6,0x22dac18c,0x55dac18c);
    }

    public static void button(GuiGraphics g,int x,int y,int w,int h,boolean active,boolean hover) {
        gradient(g,x,y,w,h,active?0xdf39312a:hover?0xec32303a:0xc42a2934,
                active?0xd455452e:hover?0xe540382c:0xc51b1b28);
        int rim=active?LIGHT:hover?GOLD:0x537c6c52;
        stroke(g,x,y+h-.6,x+w,y+h-.6,active?1.25:.65,rim,rim);
        if (active || hover) {
            glow(g,x+w*.5,y+h-1,w*.55,h*.65,tint(GOLD,active?59:31));
            stroke(g,x,y,x,y+h,1,rim,tint(GOLD,50));
        }
    }

    /** 内层刻线属于厉鬼本身，外沿留给配平来源和选中态。 */
    static void card(GuiGraphics g,int x,int y,int w,int h,int accent,boolean focus) {
        gradient(g,x+1,y+2,w,h,0x52000000,0xac06060b);
        gradient(g,x,y,w,h,focus?0xff322d2e:0xff21212f,0xff0d0e17);
        glow(g,x+17,y+h*.42,37,h*.72,tint(accent,57));
        gradient(g,x+1,y+1,w-2,h-2,tint(accent,20),tint(accent,1));
        int rim=focus?LIGHT:0xa898835e;
        stroke(g,x,y,x+w,y,.7,rim,tint(GOLD,72));
        stroke(g,x,y+h,x+w,y+h,.8,tint(GOLD,88),rim);
        stroke(g,x,y,x,y+h,1.1,accent,tint(accent,92));
        stroke(g,x+w,y,x+w,y+h,.7,tint(GOLD,56),rim);
        stroke(g,x+1,y+1,x+23,y+1,1.4,accent,tint(accent,0));
        stroke(g,x+w-12,y+h-1,x+w,y+h-1,1,tint(rim,0),rim);
        glow(g,x+w*.5,y+h,20,4,tint(focus?GOLD:accent,95));
        jewel(g,x+w*.5,y+h,2,focus?LIGHT:accent);
        if (focus) {
            stroke(g,x+1,y+1,x+1,y+h-1,1,LIGHT,GOLD);
            glow(g,x+w*.65,y+1,w*.43,7,tint(GOLD,97));
        }
    }

    /** 使用模块原有图标，未声明图标的模块以识别色绘制印记。 */
    static void icon(GuiGraphics g,GhostModule module,int x,int y,int size) {
        ResourceLocation texture=module==null?null:module.iconTexture();
        if (module!=null && texture==null) texture=module.form().visual().icon();
        if (texture!=null) {
            g.flush();
            g.blit(texture,x,y,0,0,size,size,size,size);
            return;
        }
        int c=module==null?MUTED:tint(module.panelColor(),255);
        double cx=x+size*.5,cy=y+size*.5,r=size*.43;
        for (int side=-1;side<=1;side+=2) {
            stroke(g,cx-r,cy,cx,cy+side*r*.7,.95,GOLD,LIGHT);
            stroke(g,cx,cy+side*r*.7,cx+r,cy,.95,LIGHT,GOLD);
            jewel(g,cx,cy+side*r,1.05,c);
        }
        jewel(g,cx,cy,r*.47,c);
        jewel(g,cx,cy,r*.23,BASE);
    }

    static void field(GuiGraphics g,EditBox box,int mx,int my,float partial) {
        int x=box.getX(),y=box.getY(),w=box.getWidth(),h=box.getHeight();
        gradient(g,x,y,w,h,0xff090911,0xff181824);
        int rim=box.isFocused()?LIGHT:0x998d784f;
        stroke(g,x,y+h-.5,x+w,y+h-.5,1,rim,rim);
        g.flush();
        box.setTextColor(TEXT);
        box.setBordered(false);
        g.pose().pushPose();
        g.pose().translate(0,(h-8)/2,0);
        box.render(g,mx,my,partial);
        g.pose().popPose();
    }
}
