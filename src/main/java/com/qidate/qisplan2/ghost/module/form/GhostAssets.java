package com.qidate.qisplan2.ghost.module.form;

import net.minecraft.resources.ResourceLocation;

/** 模块资源按声明 ID 和用途寻址。模型、骨架、贴图和动画共用相对路径，宿主不参与选目录。 */
public final class GhostAssets {
    private GhostAssets() {}

    public static ResourceLocation asset(ResourceLocation module, String name) {
        return module.withPath("modules/" + module.getPath() + "/" + name);
    }

    public static ResourceLocation geometry(ResourceLocation asset) {
        return asset.withPath("geo/" + asset.getPath() + ".geo.json");
    }

    public static ResourceLocation texture(ResourceLocation asset) {
        return asset.withPath("textures/" + asset.getPath() + ".png");
    }

    public static ResourceLocation animation(ResourceLocation asset) {
        return asset.withPath("animations/" + asset.getPath() + ".animation.json");
    }
}
