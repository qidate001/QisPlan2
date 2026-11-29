package com.qidate.qisplan2.ghost.module.form;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

/** 宿主的文字呈现接口。模块只声明文字形态，版面与空间定位由宿主负责。 */
public interface GhostTextSurface {
    String text();
    void text(String value);
    BlockPos textPosition();
    ResourceKey<Level> textDimension();
    /** 局部中心基准的文字布局，颜色、朝向与缩放均属于外观载体。 */
    record Layout(double height,double depth,float scale,float yaw,int color,boolean visible) {}
    default Layout textLayout(){return new Layout(.7,-.32,.018F,0,0xFFCC4444,true);}
}
