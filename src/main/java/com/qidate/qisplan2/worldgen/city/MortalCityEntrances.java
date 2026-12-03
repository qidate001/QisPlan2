package com.qidate.qisplan2.worldgen.city;

import com.google.gson.JsonObject;
import net.minecraft.util.GsonHelper;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** 建筑的可通行边声明。方向属于模板局部空间，摆放时统一旋转，和建筑类型无关。 */
public final class MortalCityEntrances {
    public enum Role { MAIN, SECONDARY, PATH, THROUGH }
    /** offset 是沿模板边从小坐标到大坐标的比例；未指定时用边的中点，width 为接路步道宽度。 */
    public record Entrance(int side, Role role, double offset, int width) {
        public Entrance {
            if (side < 0 || side > 3 || !Double.isFinite(offset) || offset < 0 || offset > 1 || width < 1 || width > 32)
                throw new IllegalArgumentException("Invalid city entrance");
        }
        /** 旋转方向与结构模板保持一致，位置由模板坐标变换器转换。 */
        public int worldSide(int rotation) { return (side + rotation) % 4; }
    }
    private MortalCityEntrances() {}

    /** 新声明覆盖旧 front；保留旧配置兼容，但只允许一个主入口，避免主朝向歧义。 */
    public static List<Entrance> read(JsonObject json) {
        if (!json.has("entrances")) return List.of(new Entrance(direction(GsonHelper.getAsString(json, "front", "south")), Role.MAIN, 0.5, 5));
        List<Entrance> result = new ArrayList<>();
        for (var element : GsonHelper.getAsJsonArray(json, "entrances")) {
            JsonObject value = element.getAsJsonObject();
            Role role = Role.valueOf(GsonHelper.getAsString(value, "role", "secondary").toUpperCase(Locale.ROOT));
            result.add(new Entrance(direction(GsonHelper.getAsString(value, "side")), role,
                    GsonHelper.getAsDouble(value, "offset", 0.5), GsonHelper.getAsInt(value, "width", role == Role.MAIN ? 5 : 3)));
        }
        if (result.stream().filter(e -> e.role() == Role.MAIN).count() != 1)
            throw new IllegalArgumentException("City building requires exactly one main entrance");
        return List.copyOf(result);
    }

    /** 南、西、北、东依次对应原版顺时针四分之一圈。 */
    private static int direction(String name) {
        return switch (name) { case "south" -> 0; case "west" -> 1; case "north" -> 2; case "east" -> 3;
            default -> throw new IllegalArgumentException("Invalid entrance side: " + name); };
    }
}
