package com.qidate.qisplan2.ghost.module.form;

import net.minecraft.resources.ResourceLocation;

import java.util.List;
import java.util.Map;

import static com.qidate.qisplan2.ghost.module.form.GhostShape.*;

/** 常用形态的声明工具。只处理坐标、材质与插槽，不查注册表或组合成员。 */
public final class GhostShapes {
    private GhostShapes() {}

    public static Socket at(ResourceLocation role, float x, float y, float z, float size) {
        return new Socket(role,"root",x,y,z,size);
    }

    public static Socket face(float x, float y, float z) {
        return at(SURFACE,x,y,z,.72f);
    }

    public static Socket energy(float x, float y, float z, float size) {
        return at(ENERGY,x,y,z,size);
    }

    public static Piece piece(ResourceLocation id, String name, float x, float y, float z, float yaw) {
        return new Piece(GhostAssets.asset(id,name),x,y,z,yaw);
    }

    /** 附件使用模型原始坐标，不应用展示框和背包的显示变换。 */
    public static Part accessory(ResourceLocation role, ResourceLocation asset, ResourceLocation active) {
        return new Part(role,BAKED,asset,active,0xffffff,1,false,true);
    }

    /** 默认直立的小物件。受力点由声明者提供，点燃前后的外形共享空间布局。 */
    public static GhostShape handheld(ResourceLocation id, String key, String activeName, Region zone, Socket... points) {
        var base = piece(id,"icon",0,8,0,0);
        var active = activeName.isEmpty() ? null : piece(id,activeName,0,8,0,0);
        var sockets = List.of(points);
        var lit = active == null ? null : active.asset();
        return new GhostShape(Body.baked(60,sockets,zone,base),key,
                active == null ? null : Body.baked(60,sockets,zone,active),
                List.of(accessory(GRIP,base.asset(),lit).asStructure(8,0),
                        accessory(REST,base.asset(),lit).asStructure(0,0)));
    }

    /** 共用人形骨骼，传播区只取明确声明的能量点。 */
    public static Body humanoid(ResourceLocation texture, int priority) {
        var points = STEVE.sockets().stream().filter(s -> s.accepts().equals(ENERGY)).toList();
        return new Body(HUMANOID,texture,priority,0xffffff,STEVE.sockets(),Map.of(),
                List.of(new Region(FLESH,points.size(),points)));
    }
}
