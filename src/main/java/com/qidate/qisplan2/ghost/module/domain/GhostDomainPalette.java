package com.qidate.qisplan2.ghost.module.domain;

import java.util.List;

/** 无配方、与顺序无关的鬼域混色；服务端粒子和客户端火幕使用同一算法。 */
public final class GhostDomainPalette {
    private GhostDomainPalette() {}
    public record Color(float red, float green, float blue) {}
    /**
     * 色相在色轮上按饱和度加权，饱和度取最大值，明度相乘。
     * 白色不争夺色相，黑色降低亮度；互补色恰好抵消时退化成灰色。
     * 不按模块 ID 或组合顺序分支，也不读取任何实例 NBT。
     */
    public static Color mix(List<GhostDomainAtmosphere> effects) {
        double x=0,y=0;float saturation=0,value=1;
        for(var effect:effects) {
            float r=effect.red(),g=effect.green(),b=effect.blue();
            float max=Math.max(r,Math.max(g,b)),min=Math.min(r,Math.min(g,b)),delta=max-min;
            value*=max;
            if(delta<1e-6F || max==0)continue;
            float s=delta/max;
            double hue=(max==r?(g-b)/delta:max==g?2+(b-r)/delta:4+(r-g)/delta)*Math.PI/3;
            x+=Math.cos(hue)*s;y+=Math.sin(hue)*s;saturation=Math.max(saturation,s);
        }
        if(x*x+y*y<1e-10)return new Color(value,value,value);
        double h=(Math.atan2(y,x)*3/Math.PI+6)%6;
        float c=value*saturation,m=value-c,t=c*(1-(float)Math.abs(h%2-1));
        return switch((int)h) {
            case 0 -> new Color(c+m,t+m,m);case 1 -> new Color(t+m,c+m,m);
            case 2 -> new Color(m,c+m,t+m);case 3 -> new Color(m,t+m,c+m);
            case 4 -> new Color(t+m,m,c+m);default -> new Color(c+m,m,t+m);
        };
    }
}
