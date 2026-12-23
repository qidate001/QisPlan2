package com.qidate.qisplan2.client.screen;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.qidate.qisplan2.QisPlan2;
import com.qidate.qisplan2.ghost.module.ability.GhostAbilityCatalog;
import com.qidate.qisplan2.ghost.module.host.player.PlayerGhostModuleHost;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.AtomicMoveNotSupportedException;
import java.util.ArrayList;
import java.util.List;

/** 客户端个人技能布局持久化；服务端仍只接受已驾驭能力，不信任此文件。 */
public final class AbilityWheelPreferences {
    private static JsonObject profiles;

    /** 工具类无需实例化。 */
    private AbilityWheelPreferences() {}

    /** 配置属于当前客户端，按玩家 UUID 隔离。 */
    private static Path path() { return Minecraft.getInstance().gameDirectory.toPath().resolve("config/qisplan2-ability-wheel.json"); }

    /** 首次读取配置；损坏文件记录错误并保留备份以便恢复。 */
    private static void load() {
        if (profiles != null) return;
        profiles = new JsonObject();
        if (!Files.exists(path())) return;
        try { profiles = JsonParser.parseString(Files.readString(path())).getAsJsonObject(); }
        catch (Exception error) {
            QisPlan2.LOGGER.warn("Cannot load ability wheel preferences", error);
            try { Files.copy(path(), path().resolveSibling("qisplan2-ability-wheel.json.broken"), StandardCopyOption.REPLACE_EXISTING); }
            catch (Exception backupError) { QisPlan2.LOGGER.warn("Cannot back up wheel preferences", backupError); }
        }
    }

    /** 尚未配置时使用全部公开能力；保存过的空槽不自动补满。 */
    public static AbilityWheelSlots current() {
        var player = Minecraft.getInstance().player;
        return current(player == null ? List.of() : GhostAbilityCatalog.wheel(new PlayerGhostModuleHost(player)));
    }

    public static AbilityWheelSlots current(List<GhostAbilityCatalog.Entry> catalog) {
        load();
        var player = Minecraft.getInstance().player;
        if (player == null) return new AbilityWheelSlots(List.of());
        String id = player.getUUID().toString();
        var layout = new AbilityWheelSlots(List.of());
        try {
            if (profiles.has(id)) layout = decode(profiles.get(id));
        } catch (RuntimeException error) { QisPlan2.LOGGER.warn("Invalid wheel profile", error); }
        layout.include(catalog);
        return layout;
    }

    /** 旧版本直接保存十槽数组。新版本同时记住主动移除的技能，避免刷新时重新追加。 */
    static AbilityWheelSlots decode(JsonElement profile) {
        if (profile.isJsonArray()) return new AbilityWheelSlots(readKeys(profile.getAsJsonArray()));
        var data = profile.getAsJsonObject();
        return new AbilityWheelSlots(readKeys(data.getAsJsonArray("slots")), readKeys(data.getAsJsonArray("hidden")));
    }

    private static List<AbilityWheelSlots.Key> readKeys(JsonArray array) {
        var keys = new ArrayList<AbilityWheelSlots.Key>();
        if (array == null) return keys;
        for (var element : array) {
            AbilityWheelSlots.Key key = null;
            if (element.isJsonObject()) try {
                var object = element.getAsJsonObject();
                key = AbilityWheelSlots.Key.restore(ResourceLocation.parse(object.get("module").getAsString()),
                        ResourceLocation.parse(object.get("ability").getAsString()));
            } catch (RuntimeException ignored) { /* 无效项只使当前槽失效。 */ }
            keys.add(key);
        }
        return keys;
    }

    static JsonObject encode(AbilityWheelSlots layout) {
        var profile = new JsonObject();
        profile.add("slots", writeKeys(layout.snapshot()));
        profile.add("hidden", writeKeys(layout.hidden()));
        return profile;
    }

    private static JsonArray writeKeys(List<AbilityWheelSlots.Key> keys) {
        var array = new JsonArray();
        for (var key : keys) {
            if (key == null) { array.add(JsonNull.INSTANCE); continue; }
            var object = new JsonObject();
            object.addProperty("module", key.module().toString());
            object.addProperty("ability", key.ability().toString());
            array.add(object);
        }
        return array;
    }

    /** 原子保存；磁盘写入失败时返回失败，界面明确提示。 */
    public static boolean save(AbilityWheelSlots layout) {
        load();
        var player = Minecraft.getInstance().player;
        if (player == null) return false;
        var next = profiles.deepCopy();
        next.add(player.getUUID().toString(), encode(layout));
        try {
            Files.createDirectories(path().getParent());
            Path temporary = path().resolveSibling(path().getFileName() + ".tmp");
            Files.writeString(temporary, new GsonBuilder().setPrettyPrinting().create().toJson(next));
            try { Files.move(temporary, path(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE); }
            catch (AtomicMoveNotSupportedException ignored) { Files.move(temporary, path(), StandardCopyOption.REPLACE_EXISTING); }
            profiles = next;
            return true;
        } catch (Exception error) { QisPlan2.LOGGER.warn("Cannot save wheel preferences", error); return false; }
    }
}
