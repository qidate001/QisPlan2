package com.qidate.qisplan2.client.renderer;
import com.qidate.qisplan2.ghost.module.composition.GhostModuleComposition;
import com.qidate.qisplan2.ghost.module.composition.GhostCompositionView;
import com.qidate.qisplan2.ghost.module.composition.GhostModuleComponents;

import com.mojang.blaze3d.vertex.PoseStack;
import com.qidate.qisplan2.ghost.module.GhostModuleRegistry;
import com.qidate.qisplan2.ghost.module.host.GhostLivingHosts;
import com.qidate.qisplan2.ghost.module.form.GhostForm;
import com.qidate.qisplan2.ghost.module.form.GhostFormOverride;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.*;
import net.minecraft.resources.ResourceLocation;
import java.util.*;
import java.util.function.Consumer;

/** 宿主外观投影：只解释通用锚点与模型声明，不判断鬼眼等具体模块 ID。 */
public final class GhostFormRendering {
    public record Projection(GhostForm.Appearance appearance,ResourceLocation model) {}
    private GhostFormRendering(){}
    /** 只读取身体内在承载；拿着某种模块物品不改变携带者身体外观。 */
    public static List<Projection> collect(LivingEntity entity){
        var result=new ArrayList<Projection>();
        for(var original:GhostLivingHosts.intrinsic(entity))for(var host:GhostModuleComposition.hosts(original))for(var entry:host.getModules()){
            if(!host.carriesModule(entry.id()))continue;
            var visual = GhostFormOverride.model(entry);
            var module=GhostModuleRegistry.get(visual);if(module==null)continue;
            for(var appearance:module.form().appearances()){
                if(appearance.anchor().getPath().equals("embedded"))continue;
                var data=entry.customData();
                if(appearance.activeState().equals("domainOpen")&&host instanceof GhostCompositionView child){
                    var root=GhostModuleComponents.root(child.parent(),child.rootId());
                    if(root!=null)data=root.customData();
                }
                var key = appearance.activeState();
                boolean active = entry.hasCustomKey(GhostFormOverride.KEY,"active")
                        ? GhostFormOverride.read(entry).getBoolean("active")
                        : (visual.equals(entry.id()) || GhostModuleComponents.shared(key)) && data.getBoolean(key);
                var model=active&&appearance.activeModel()!=null?appearance.activeModel():appearance.closedModel();
                if(model!=null)result.add(new Projection(appearance,model));
            }
        }
        return result;
    }
    /** 具体骨骼定位由宿主传入；框架负责加载并绘制模型。 */
    public static void render(Projection projection,PoseStack pose,MultiBufferSource buffers,int light,Consumer<ResourceLocation> anchor){
        pose.pushPose();anchor.accept(projection.appearance().anchor());
        var minecraft=Minecraft.getInstance();
        var model=minecraft.getModelManager().getModel(ModelResourceLocation.standalone(projection.model()));
        minecraft.getItemRenderer().render(new ItemStack(Items.PAPER),ItemDisplayContext.FIXED,false,pose,buffers,light,OverlayTexture.NO_OVERLAY,model);
        pose.popPose();
    }
}
