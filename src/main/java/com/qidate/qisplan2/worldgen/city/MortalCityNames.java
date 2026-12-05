package com.qidate.qisplan2.worldgen.city;

import com.google.gson.JsonObject;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.GsonHelper;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;

/** 名称词库来自数据包，词条可同时携带任意语言；城市身份不依赖翻译结果。 */
public final class MortalCityNames {
    private MortalCityNames() {}
    public record Name(Map<String,String> translations) {
        public String text(String language){return translations.getOrDefault(language,translations.getOrDefault("en_us","?"));}
    }
    /** 固定词库下按城市名称种子选词，不使用生成线程随机数或玩家客户端语言。 */
    public static Name generate(JsonObject data,long seed) {
        var prefixes=data.getAsJsonArray("prefixes");var suffixes=data.getAsJsonArray("suffixes");
        if(prefixes==null||suffixes==null||prefixes.isEmpty()||suffixes.isEmpty())throw new IllegalArgumentException("City name pools must not be empty");
        var a=prefixes.get((int)Math.floorMod(seed,prefixes.size())).getAsJsonObject().getAsJsonObject("names");
        var b=suffixes.get((int)Math.floorMod(seed>>>24,suffixes.size())).getAsJsonObject().getAsJsonObject("names");
        var separators=data.getAsJsonObject("separators");Map<String,String> result=new LinkedHashMap<>();
        for(var entry:a.entrySet())if(b.has(entry.getKey())){
            String language=entry.getKey();String separator=separators!=null&&separators.has(language)?separators.get(language).getAsString():"";
            result.put(language,entry.getValue().getAsString()+separator+b.get(language).getAsString());
        }
        if(!result.containsKey("zh_cn")||!result.containsKey("en_us"))throw new IllegalArgumentException("City names require zh_cn and en_us");
        return new Name(Map.copyOf(result));
    }
    /** 仅查询时读取小型词库，支持数据包覆盖和 /reload，不在逐方块生成循环内读取文件。 */
    public static Name get(ResourceManager resources,MortalCityAtlas.City city)throws IOException {
        var id=ResourceLocation.fromNamespaceAndPath("qisplan2","city_names/the_mortal_city.json");
        try(var reader=resources.getResourceOrThrow(id).openAsReader()){return generate(GsonHelper.parse(reader),city.nameSeed());}
    }
}
