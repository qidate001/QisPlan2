package com.qidate.qisplan2.client.renderer;

import com.google.gson.JsonParser;
import com.mojang.blaze3d.platform.NativeImage;
import com.qidate.qisplan2.QisPlan2;
import com.qidate.qisplan2.ghost.module.form.GhostMaterial;
import com.qidate.qisplan2.ghost.module.form.GhostShapePlan;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;

import java.util.*;

/** 资源重载时一次性解析。按计划对象缓存骨骼映射，避免每帧对每根骨骼重复竞争。 */
final class GhostMaterials {
    private static final String DIRECTORY = "ghost_materials";
    private static final Map<ResourceLocation,GhostMaterial> definitions = new HashMap<>();
    private static final Map<GhostShapePlan,Map<String,ResourceLocation>> cache = new IdentityHashMap<>();

    private GhostMaterials() {}

    static void reload(ResourceManager manager) {
        var textures = Minecraft.getInstance().getTextureManager();
        for (var material : definitions.values())
            if (!material.glaze().isEmpty()) textures.release(material.texture());
        cache.clear();
        definitions.clear();
        manager.listResources(DIRECTORY,id -> id.getPath().endsWith(".json")).forEach((id,file) -> {
            try (var reader = file.openAsReader()) {
                var key = id.withPath(id.getPath().substring(DIRECTORY.length()+1,id.getPath().length()-5));
                var material = GhostMaterial.parse(key,JsonParser.parseReader(reader).getAsJsonObject());
                if (!material.glaze().isEmpty())
                    textures.register(material.texture(),new DynamicTexture(glaze(material.glaze())));
                else if (material.texture()!=null && manager.getResource(material.texture()).isEmpty())
                    throw new IllegalArgumentException("缺少材质 "+material.texture());
                definitions.put(key,material);
            } catch (Exception e) {
                QisPlan2.LOGGER.warn("无法读取形态材质 {}",id,e);
            }
        });
    }

    static float rigidScale(ResourceLocation asset) {
        var definition = definitions.get(asset);
        return definition == null ? 1 : definition.rigidScale();
    }

    static GhostMaterial.Offset offset(GhostShapePlan plan,String bone) {
        var definition = definitions.get(plan.body().asset());
        return definition==null ? null : definition.offsets().get(bone);
    }

    static Map<String,ResourceLocation> bones(GhostShapePlan plan) {
        if (plan.materials().isEmpty()) return Map.of();
        if (cache.size()>=256 && !cache.containsKey(plan)) cache.clear();
        return cache.computeIfAbsent(plan,key -> GhostMaterial.resolve(definitions,key));
    }

    /** 用无方向的流釉和开片纹理适应不同模型的 UV。只在重载时生成，不复制供体模型的眼鼻等图案。 */
    private static NativeImage glaze(List<Integer> colors) {
        var image = new NativeImage(256,256,false);
        for (int y=0;y<256;y++) for (int x=0;x<256;x++) {
            double u = x*.045 + .24*Math.sin(y*.069)+.05*Math.cos((x+y)*.24);
            double v = y*.045 + .31*Math.sin(x*.083)+.04*Math.sin((x-y)*.21);
            double first=10, second=10;
            for (int i=(int)Math.floor(u)-1;i<=(int)Math.floor(u)+1;i++)
                for (int j=(int)Math.floor(v)-1;j<=(int)Math.floor(v)+1;j++) {
                    double dx=u-i-.5-.35*Math.sin(i*54.2+j*93.1);
                    double dy=v-j-.5-.35*Math.cos(i*43.8-j*28.7);
                    double d=dx*dx+dy*dy;
                    if (d<first) { second=first; first=d; }
                    else second=Math.min(second,d);
                }
            double seam=second-first;
            double flow=Math.sin(2*u+Math.cos(4*v))+.55*Math.sin(3*v+u);
            double body=Math.clamp(.45+.6*flow,0,1)*Math.min(1,seam*16);
            double shine=.48*Math.exp(-Math.pow((seam-.063)*56,2))+.3*Math.pow(Math.max(0,flow/1.55),10);
            int rgb=mix(mix(colors.get(0),colors.get(1),body),colors.get(2),shine);
            image.setPixelRGBA(x,y,0xff000000 | (rgb&255)<<16 | (rgb&0xff00) | rgb>>16);
        }
        return image;
    }

    private static int mix(int a,int b,double weight) {
        int rgb=0;
        for (int shift=0;shift<=16;shift+=8)
            rgb |= (int)(((a>>shift)&255)*(1-weight)+((b>>shift)&255)*weight)<<shift;
        return rgb;
    }
}
