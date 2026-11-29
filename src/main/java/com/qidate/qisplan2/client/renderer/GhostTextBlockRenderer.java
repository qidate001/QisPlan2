package com.qidate.qisplan2.client.renderer;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.qidate.qisplan2.ghost.module.form.GhostTextSurface;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.*;
import net.minecraft.world.level.block.entity.BlockEntity;
import java.util.List;
import java.util.function.BiFunction;

/** 通用文字形态绘制器。宿主提供版面，模块和诅咒类型不进入渲染分支。 */
public final class GhostTextBlockRenderer<T extends BlockEntity & GhostTextSurface> implements BlockEntityRenderer<T> {
    public record Glyph(String text,float x,float y,float rotation,float scale) {}
    private final Font font;
    private final BiFunction<String,Font,List<Glyph>> layout;
    /** 默认居中横排；独特宿主可在注册渲染器时提供自己的排版函数。 */
    public GhostTextBlockRenderer(BlockEntityRendererProvider.Context context){
        this(context,(text,font)->List.of(new Glyph(text,0,0,0,Math.min(1F,28F/Math.max(1,font.width(text))))));
    }
    public GhostTextBlockRenderer(BlockEntityRendererProvider.Context context,BiFunction<String,Font,List<Glyph>> layout){
        this.font=context.getFont();this.layout=layout;
    }
    @Override public void render(T surface,float partialTick,PoseStack pose,MultiBufferSource buffers,int light,int overlay){
        var placement=surface.textLayout();String text=surface.text();
        if(!placement.visible()||text.isEmpty())return;
        pose.pushPose();pose.translate(.5,0,.5);pose.mulPose(Axis.YP.rotationDegrees(placement.yaw()));
        pose.translate(0,placement.height(),placement.depth());pose.scale(placement.scale(),-placement.scale(),placement.scale());
        for(var glyph:layout.apply(text,font)){
            pose.pushPose();pose.translate(glyph.x(),glyph.y(),0);pose.mulPose(Axis.ZP.rotationDegrees(glyph.rotation()));
            pose.scale(glyph.scale(),glyph.scale(),glyph.scale());
            font.drawInBatch(glyph.text(),-font.width(glyph.text())/2F,0,placement.color(),false,pose.last().pose(),buffers,Font.DisplayMode.NORMAL,0,light);
            pose.popPose();
        }
        pose.popPose();
    }
}
