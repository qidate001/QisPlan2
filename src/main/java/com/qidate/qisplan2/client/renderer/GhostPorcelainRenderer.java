package com.qidate.qisplan2.client.renderer;

import com.qidate.qisplan2.block.entity.GhostPorcelainBlockEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import software.bernie.geckolib.renderer.GeoBlockRenderer;

/** 下半部渲染完整两格高模型，文字继续复用宿主声明的通用文字绘制器。 */
public final class GhostPorcelainRenderer extends GeoBlockRenderer<GhostPorcelainBlockEntity> {
    private final GhostTextBlockRenderer<GhostPorcelainBlockEntity> text;
    /** 创建模型渲染与附着文字渲染，不在渲染层执行模块能力。 */
    public GhostPorcelainRenderer(BlockEntityRendererProvider.Context context){
        super(new GhostPorcelainModel<>());text=new GhostTextBlockRenderer<>(context);
    }
    /** 先绘制骨骼模型，再绘制宿主声明的文字表面。 */
    @Override public void render(GhostPorcelainBlockEntity entity,float partialTick,PoseStack pose,MultiBufferSource buffers,int light,int overlay){
        super.render(entity,partialTick,pose,buffers,light,overlay);
        text.render(entity,partialTick,pose,buffers,light,overlay);
    }
    /** 下半格离开视锥时仍可能看到上半部，不能按单格包围盒裁掉整个人像。 */
    @Override public boolean shouldRenderOffScreen(GhostPorcelainBlockEntity entity){return true;}
}
