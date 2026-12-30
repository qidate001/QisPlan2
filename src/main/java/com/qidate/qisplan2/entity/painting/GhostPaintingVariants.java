package com.qidate.qisplan2.entity.painting;

import com.qidate.qisplan2.ghost.module.form.GhostAssets;
import com.qidate.qisplan2.QisPlan2;
import com.qidate.qisplan2.ghost.module.data.GhostModuleData;
import com.qidate.qisplan2.ghost.module.domain.GhostDirectory.Row;
import com.qidate.qisplan2.ghost.module.host.item.GhostItemData;
import com.qidate.qisplan2.ghost.module.implementation.painting.GhostPaintingModule;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;

import java.util.List;
import java.util.Map;
import java.util.LinkedHashMap;

/** 画面由世界编号和方向决定。旧画框的 landscape / orokin 只用于辨别方向。 */
public final class GhostPaintingVariants {
    private GhostPaintingVariants() {}
    public static final String TAG = "PaintingVariant";
    public static final ResourceLocation LANDSCAPE = id("city",false);
    public static String presetName(String key) { return Row.translated("painting.qisplan2." + key); }
    public static final List<Row> DEFAULTS = List.of(new Row("core",presetName("core")),new Row("city",presetName("city")));
    private static List<Row> gallery = DEFAULTS;
    public static List<Row> gallery() { return gallery; }
    private static Map<String,String> names = Map.of();
    static { gallery(DEFAULTS); }
    public static void gallery(List<Row> rows) {
        var index=new LinkedHashMap<String,String>();
        for(var row:rows)if(row.key().matches("[a-z0-9_-]{1,48}"))index.put(row.key(),row.name());
        names=Map.copyOf(index);
        gallery=index.entrySet().stream().map(e->new Row(e.getKey(),e.getValue())).toList();
    }
    public static Component name(String key) { return Row.label(names.getOrDefault(key,key)); }
    public static String world(ResourceLocation id) {
        String path=id.getPath();
        return path.substring(0,path.lastIndexOf('_'));
    }

    public static ResourceLocation id(String key, boolean vertical) {
        return ResourceLocation.fromNamespaceAndPath(QisPlan2.MODID, key + (vertical ? "_vertical" : "_horizontal"));
    }

    public static boolean vertical(ResourceLocation id) {
        return id.getPath().equals("orokin") || id.getPath().endsWith("_vertical");
    }

    public static ResourceLocation of(ItemStack stack) {
        var tag = stack.getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY).copyTag();
        var previous = ResourceLocation.tryParse(tag.getString(TAG));
        return of(stack,previous == null ? LANDSCAPE : previous);
    }

    public static ResourceLocation of(ItemStack stack, ResourceLocation previous) {
        return of(GhostItemData.getModules(stack), previous);
    }

    public static ResourceLocation of(List<GhostModuleData.Entry> modules, ResourceLocation previous) {
        for(var entry : modules) {
            if(!entry.id().equals(GhostPaintingModule.ID)) continue;
            String key = GhostPaintingModule.boundWorld(entry);
            if(key.matches("[a-z0-9_-]{1,48}")) return id(key,vertical(previous));
        }
        return id("city",vertical(previous));
    }

    public static GhostPaintingVariant get(ResourceLocation id) {
        boolean vertical = vertical(id);
        return new GhostPaintingVariant(GhostAssets.texture(GhostAssets.asset(GhostPaintingModule.ID,"gallery/"+id.getPath())),
                vertical ? 3 : 13, vertical ? 4 : 7);
    }
}
