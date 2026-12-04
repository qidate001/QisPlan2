package com.qidate.qisplan2.worldgen.city;

import com.google.gson.JsonObject;
import net.minecraft.util.GsonHelper;
import java.util.Set;

/** 建筑对已有路网的适配偏好；配置本身不再创建任何道路。 */
public final class MortalCityRoadAlignment {
    private MortalCityRoadAlignment() {}
    public record Alignment(double slope,boolean fallback) {}
    /** 声明局部西/东两侧斜率；四向摆放时一起旋转，不把世界方向写死。 */
    public static Alignment read(JsonObject json) {
        if(json==null || !json.has("road_alignment"))return null;
        var config=json.getAsJsonObject("road_alignment");
        var preferred=config.getAsJsonObject("preferred");
        var sides=preferred.getAsJsonArray("sides");
        if(sides.size()!=2 || !Set.of(sides.get(0).getAsString(),sides.get(1).getAsString()).equals(Set.of("west","east")))
            throw new IllegalArgumentException("road_alignment currently requires local west/east sides");
        var direction=preferred.getAsJsonArray("direction");
        if(direction.size()!=2)throw new IllegalArgumentException("road_alignment direction requires [dx,dz]");
        double dx=direction.get(0).getAsDouble(),dz=direction.get(1).getAsDouble();
        if(!Double.isFinite(dx)||!Double.isFinite(dz)||dz==0||dx==0||Math.abs(dx/dz)>0.5)
            throw new IllegalArgumentException("road_alignment requires a nonzero slope no steeper than 1:2");
        String fallback=GsonHelper.getAsString(config,"fallback","orthogonal");
        if(!fallback.equals("orthogonal")&&!fallback.equals("none"))throw new IllegalArgumentException("Unknown road alignment fallback");
        if(!GsonHelper.getAsString(config,"remaining_space","grass").equals("grass"))throw new IllegalArgumentException("Unsupported remaining space");
        return new Alignment(dx/dz,fallback.equals("orthogonal"));
    }

}
