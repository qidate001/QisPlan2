package com.qidate.qisplan2.ghost.module.form;

import com.google.gson.JsonObject;
import net.minecraft.resources.ResourceLocation;

import java.util.*;

/** 模型只声明自己能提供的材质和可变骨骼。通道是表面性质，不能引用另一种厉鬼。 */
public record GhostMaterial(Map<String,String> bones, Set<String> channels, ResourceLocation texture,
                            List<Integer> glaze, Map<String,Offset> offsets, float rigidScale) {
    /** 静态基岩模型按统一比例适配世界尺寸，插槽仍使用建模时的原始坐标。 */
    public GhostMaterial {
        if (!Float.isFinite(rigidScale) || rigidScale <= 0) throw new IllegalArgumentException("无效的基岩模型缩放");
    }

    /** 资源包骨架比例不同时，只修正显示坐标，不能凭空增加插槽或改变匹配结果。 */
    public record Offset(float x,float y,float z) {
        public Offset {
            if (!Float.isFinite(x) || !Float.isFinite(y) || !Float.isFinite(z))
                throw new IllegalArgumentException("无效的挂点偏移");
        }
    }

    public static GhostMaterial parse(ResourceLocation model, JsonObject data) {
        float scale = data.has("rigid_scale") ? data.get("rigid_scale").getAsFloat() : 1;
        var bones = new LinkedHashMap<String,String>();
        if (data.has("replaceable")) {
            for (var group : data.getAsJsonObject("replaceable").entrySet()) {
                for (var bone : group.getValue().getAsJsonArray()) {
                    String name = bone.getAsString();
                    if (name.isBlank() || bones.put(name,group.getKey())!=null)
                        throw new IllegalArgumentException("空白或重复的骨骼名 "+name);
                }
            }
        }
        var offsets = new HashMap<String,Offset>();
        if (data.has("socket_offsets")) {
            for (var entry : data.getAsJsonObject("socket_offsets").entrySet()) {
                var xyz = entry.getValue().getAsJsonArray();
                if (xyz.size()!=3) throw new IllegalArgumentException("挂点偏移需要三个坐标");
                offsets.put(entry.getKey(),new Offset(xyz.get(0).getAsFloat(),xyz.get(1).getAsFloat(),xyz.get(2).getAsFloat()));
            }
        }
        if (!data.has("offer")) return new GhostMaterial(Map.copyOf(bones),Set.of(),null,List.of(),Map.copyOf(offsets),scale);
        var offer = data.getAsJsonObject("offer");
        var channels = new HashSet<String>();
        for (var channel : offer.getAsJsonArray("channels")) channels.add(channel.getAsString());
        if (channels.isEmpty() || offer.has("texture")==offer.has("glaze"))
            throw new IllegalArgumentException("需要材质通道，并且只能提供一种贴图来源");
        var colors = new ArrayList<Integer>();
        ResourceLocation texture;
        if (offer.has("glaze")) {
            for (var color : offer.getAsJsonArray("glaze")) {
                String hex = color.getAsString();
                if (!hex.matches("#[0-9a-fA-F]{6}")) throw new IllegalArgumentException(hex);
                colors.add(Integer.parseInt(hex.substring(1),16));
            }
            if (colors.size()!=3) throw new IllegalArgumentException("釉面需要底色、釉色和亮色");
            texture = model.withPrefix("dynamic/ghost_glaze/");
        } else texture = ResourceLocation.parse(offer.get("texture").getAsString());
        return new GhostMaterial(Map.copyOf(bones),Set.copyOf(channels),texture,List.copyOf(colors),Map.copyOf(offsets),scale);
    }

    /** 候选已经按实际强度降序排列。每个通道独立竞争，不继承父骨骼的替换。 */
    public static Map<String,ResourceLocation> resolve(Map<ResourceLocation,GhostMaterial> definitions,
                                                       GhostShapePlan plan) {
        var target = definitions.get(plan.body().asset());
        if (target==null || target.bones.isEmpty() || plan.materials().isEmpty()) return Map.of();
        var winners = new HashMap<String,ResourceLocation>();
        for (var key : plan.materials()) {
            var source = definitions.get(key);
            if (source==null) continue;
            for (var channel : source.channels) winners.putIfAbsent(channel,source.texture);
        }
        var result = new HashMap<String,ResourceLocation>();
        target.bones.forEach((bone,channel) -> {
            var texture = winners.get(channel);
            if (texture!=null) result.put(bone,texture);
        });
        return Map.copyOf(result);
    }
}
