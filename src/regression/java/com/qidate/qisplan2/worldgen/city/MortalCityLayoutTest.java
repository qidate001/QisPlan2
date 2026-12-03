package com.qidate.qisplan2.worldgen.city;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** 校验布局几何与确定性，避免旋转、负坐标或街区拼接把建筑放进道路。 */
public final class MortalCityLayoutTest {
    private MortalCityLayoutTest() {}

    /** 验证多种世界种子、正负坐标、所有朝向和边界处的主干道连续性。 */
    public static void run() {
        var templates = List.of(new MortalCityLayout.Footprint(155, 98, 0), new MortalCityLayout.Footprint(164, 98, 0));
        Set<Integer> rotations = new HashSet<>();
        Set<Integer> widths = new HashSet<>();
        for (long seed : new long[]{0, 42, -194729}) for (int rx = -2; rx <= 2; rx++) for (int rz = -2; rz <= 2; rz++) {
            var plan = MortalCityLayout.plan(seed, rx, rz, templates);
            check(plan.equals(MortalCityLayout.plan(seed, rx, rz, templates)), "Layout depends on generation order");
            check(!plan.buildings().isEmpty(), "Empty city region");
            for (var block : plan.blocks()) widths.add(block.width());
            for (int i = 0; i < plan.buildings().size(); i++) {
                var building = plan.buildings().get(i);
                rotations.add(building.rotation());
                var bounds = building.bounds();
                var block = plan.blocks().stream().filter(b -> b.contains(bounds.x(), bounds.z())
                        && b.contains(bounds.maxX() - 1, bounds.maxZ() - 1)).findFirst().orElseThrow();
                int frontX = bounds.x() + bounds.width() / 2, frontZ = bounds.z() + bounds.depth() / 2;
                switch (building.rotation()) {
                    case 0 -> { check(bounds.maxZ() == block.maxZ(), "South frontage detached"); frontZ = bounds.maxZ(); }
                    case 1 -> { check(bounds.x() == block.x(), "West frontage detached"); frontX = bounds.x() - 1; }
                    case 2 -> { check(bounds.z() == block.z(), "North frontage detached"); frontZ = bounds.z() - 1; }
                    case 3 -> { check(bounds.maxX() == block.maxX(), "East frontage detached"); frontX = bounds.maxX(); }
                }
                check(MortalCityLayout.surface(plan, frontX, frontZ) == 2, "Frontage does not meet sidewalk");
                for (int j = i + 1; j < plan.buildings().size(); j++)
                    check(!bounds.intersects(plan.buildings().get(j).bounds()), "Buildings overlap");
                for (int x = bounds.x(); x < bounds.maxX(); x++) for (int z = bounds.z(); z < bounds.maxZ(); z++)
                    check(MortalCityLayout.surface(plan, x, z) == 0, "Building intersects road or sidewalk");
            }
            // 沿跨大街区的主干道行进，中心始终是车道或标线，不会被人行道截断。
            for (int offset = 0; offset < MortalCityLayout.REGION_SIZE; offset++) {
                int a = MortalCityLayout.surface(plan, rx * 768, rz * 768 + offset);
                int b = MortalCityLayout.surface(plan, rx * 768 + offset, rz * 768);
                check((a == 1 || a == 3) && (b == 1 || b == 3), "Arterial disconnected");
            }
        }
        checkChunkTransforms();
        check(rotations.size() == 4, "Not all rotations generated");
        check(widths.size() > 4, "Blocks remain uniform");
        System.out.println("Mortal City frontage, road continuity, rotation and deterministic layout checks passed");
    }

    /** 用原版真实旋转公式验证非对齐原点；每个模板方块必须由所在区块查到，且不能越出占地。 */
    private static void checkChunkTransforms() {
        Rotation[] rotations = {Rotation.NONE, Rotation.CLOCKWISE_90, Rotation.CLOCKWISE_180, Rotation.COUNTERCLOCKWISE_90};
        for (int turn = 0; turn < 4; turn++) {
            int width = 155, depth = 98;
            var rect = new MortalCityLayout.Rect(-173, 19, -173 + (turn % 2 == 0 ? width : depth),
                    19 + (turn % 2 == 0 ? depth : width));
            var placement = new MortalCityLayout.Placement(0, turn, rect, 42);
            var origin = MortalCityTemplateTransform.templateOrigin(placement, width, depth, 3);
            check(origin.getY() == 61, "Building height changed");
            for (int x = 0; x < width; x++) for (int z = 0; z < depth; z++) {
                var world = StructureTemplate.transform(new BlockPos(x, 0, z), Mirror.NONE, rotations[turn], BlockPos.ZERO).offset(origin);
                check(rect.contains(world.getX(), world.getZ()), "Rotated block escapes planned footprint");
                int chunkX = Math.floorDiv(world.getX(), 16) * 16, chunkZ = Math.floorDiv(world.getZ(), 16) * 16;
                var query = MortalCityTemplateTransform.localBounds(new BoundingBox(chunkX, -64, chunkZ, chunkX + 15, 319, chunkZ + 15), origin, turn);
                check(query.contains(x, z), "Chunk inverse transform misses template block");
                check(query.width() == 16 && query.depth() == 16, "Inverse query over-expands chunk");
            }
        }
    }

    /** 检查失败时保留明确的几何约束说明。 */
    private static void check(boolean value, String message) { if (!value) throw new AssertionError(message); }
}
