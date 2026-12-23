package com.qidate.qisplan2.client.screen;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonParser;
import com.qidate.qisplan2.ghost.module.ability.GhostAbilityCatalog;
import java.util.List;

/** 用真实配置编码器验证旧十槽迁移和跨圈编辑后的重新加载。 */
public final class AbilityWheelProfileTest {
    private AbilityWheelProfileTest() {}

    public static void run(List<GhostAbilityCatalog.Entry> catalog) {
        var keys = catalog.stream().map(AbilityWheelSlots.Key::of).toList();
        var legacy = AbilityWheelPreferences.encode(new AbilityWheelSlots(keys.subList(0, 10))).get("slots");
        var layout = AbilityWheelPreferences.decode(legacy);
        layout.include(catalog);
        if (!layout.snapshot().equals(keys)) throw new AssertionError("旧十槽配置没有正确追加第二圈");
        layout.assign(1, keys.get(11));
        layout.clear(10);
        var json = new GsonBuilder().setPrettyPrinting().create().toJson(AbilityWheelPreferences.encode(layout));
        var loaded = AbilityWheelPreferences.decode(JsonParser.parseString(json));
        loaded.include(catalog);
        var actual = loaded.resolve(catalog);
        if (actual.size() != 12 || actual.get(1) != catalog.get(11) || actual.get(10) != null
                || actual.get(11) != catalog.get(1)) throw new AssertionError("第二圈顺序或移除状态未保存");
        loaded.assign(10, keys.get(10));
        if (!loaded.hidden().isEmpty()) throw new AssertionError("重新装备后应解除隐藏");
    }
}
