package com.qidate.qisplan2.client;

import com.google.gson.JsonObject;
import com.mojang.logging.LogUtils;
import com.qidate.qisplan2.ghost.module.form.GhostAssets;
import com.qidate.qisplan2.item.GhostPreset;
import net.minecraft.client.renderer.block.model.BlockModel;
import net.minecraft.client.renderer.block.model.ItemOverride;
import net.minecraft.client.resources.model.BlockStateModelLoader.LoadedJson;
import net.minecraft.resources.ResourceLocation;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** 在原版读取资源之后、解析依赖之前连接外壳模型。仅使用本次重载的数据，无跨资源包缓存。 */
public final class GhostShellModels {
    private static final Logger LOGGER = LogUtils.getLogger();
    public static final ResourceLocation BLOCK = ResourceLocation.parse("qisplan2:blockstates/modular_ghost_block.json");
    public static final ResourceLocation ITEM = ResourceLocation.parse("qisplan2:models/item/modular_ghost_item.json");

    private GhostShellModels() {}

    public static ResourceLocation blockFile(GhostPreset preset) {
        return GhostAssets.asset(preset.id(), "body").withPrefix("blockstates/").withSuffix(".json");
    }

    public static ResourceLocation itemFile(GhostPreset preset) {
        return preset.id().withPrefix("models/item/").withSuffix(".json");
    }

    /** 保留原版的逐层覆盖顺序。每份局部配置只能作用于自身外壳，缺失的状态沿用底层模型。 */
    public static Map<ResourceLocation, List<LoadedJson>> blocks(Map<ResourceLocation, List<LoadedJson>> files) {
        var layers = new ArrayList<>(files.getOrDefault(BLOCK, List.of()));
        for (var preset : GhostPreset.values()) {
            if (!preset.placeable()) continue;
            var path = blockFile(preset);
            for (var layer : files.getOrDefault(path, List.of())) {
                var local = layer.data().getAsJsonObject().get("variants");
                if (local == null || !local.isJsonObject()) {
                    LOGGER.warn("外壳配置 {} 缺少 variants，资源包 {}", path, layer.source());
                    continue;
                }
                var scoped = new JsonObject();
                String prefix = "shell=" + preset.getSerializedName();
                for (var entry : local.getAsJsonObject().entrySet()) {
                    String key = entry.getKey();
                    if (key.contains("shell=")) {
                        LOGGER.warn("外壳配置 {} 不允许指定 shell，忽略 {}", path, key);
                        continue;
                    }
                    scoped.add(key.isEmpty() ? prefix : prefix + "," + key, entry.getValue());
                }
                if (scoped.size() == 0) continue;
                var json = new JsonObject();
                json.add("variants", scoped);
                layers.add(new LoadedJson(layer.source(), json));
            }
        }
        var result = new HashMap<>(files);
        result.put(BLOCK, List.copyOf(layers));
        return result;
    }

    /** 原版物品只选一次覆盖模型，因此将局部点燃等条件与外壳谓词合并，后定义的条件优先。 */
    public static Map<ResourceLocation, BlockModel> items(Map<ResourceLocation, BlockModel> files) {
        var base = files.get(ITEM);
        if (base == null) return files;
        var overrides = new ArrayList<ItemOverride>();
        for (var preset : GhostPreset.values()) {
            var local = files.get(itemFile(preset));
            var shell = new ItemOverride.Predicate(preset.id().withPrefix("shell/"), 1);
            if (local == null) {
                // 没有单独配置展示矩阵时，复用通用实体展示入口，由栈中的形态树决定模型。
                if (preset != GhostPreset.EMPTY_BLOCK && files.containsKey(itemFile(GhostPreset.EMPTY)))
                    overrides.add(new ItemOverride(GhostPreset.EMPTY.id().withPrefix("item/"), List.of(shell)));
                continue;
            }
            overrides.add(new ItemOverride(preset.id().withPrefix("item/"), List.of(shell)));
            for (var override : local.getOverrides()) {
                var conditions = new ArrayList<ItemOverride.Predicate>();
                conditions.add(shell);
                override.getPredicates().forEach(conditions::add);
                overrides.add(new ItemOverride(override.getModel(), conditions));
            }
        }
        // 原版每次重载都会重新解析 BlockModel。保留资源包显式提供的全局覆盖。
        base.getOverrides().addAll(0, overrides);
        return files;
    }
}
