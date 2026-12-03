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
        var templates = List.of(new MortalCityLayout.Footprint(155, 98, 0), new MortalCityLayout.Footprint(164, 98, 0), new MortalCityLayout.Footprint(223, 233, 1), new MortalCityLayout.Footprint(88, 126, 3), new MortalCityLayout.Footprint(166, 92, 1));
        Set<Integer> rotations = new HashSet<>();
        Set<Integer> widths = new HashSet<>();
        Set<Integer> generated = new HashSet<>();
        boolean facingPair = false;
        for (long seed : new long[]{0, 42, -194729}) for (int rx = -2; rx <= 2; rx++) for (int rz = -2; rz <= 2; rz++) {
            var plan = MortalCityLayout.plan(seed, rx, rz, templates);
            check(plan.equals(MortalCityLayout.plan(seed, rx, rz, templates)), "Layout depends on generation order");
            check(plan.buildings().size() == plan.blocks().size(), "Every plot must hold a building");
            check(plan.buildings().stream().anyMatch(b -> b.template() == 2), "School never generated");
            check(plan.buildings().stream().anyMatch(b -> b.template() != 2), "School displaced all apartments");
            long builtArea = plan.buildings().stream().mapToLong(b -> (long) b.bounds().width() * b.bounds().depth()).sum();
            long lotArea = plan.blocks().stream().mapToLong(b -> (long) b.width() * b.depth()).sum();
            check(builtArea > lotArea * 0.8, "Buildings scattered in oversized plots");
            for (var b : plan.blocks()) {
                int cx = (b.x() + b.maxX()) / 2, cz = (b.z() + b.maxZ()) / 2;
                for (int[] point : new int[][]{{b.x() - 8, cz}, {b.maxX() + 7, cz}, {cx, b.z() - 8}, {cx, b.maxZ() + 7}}) {
                    int surface = MortalCityLayout.surface(plan, point[0], point[1]);
                    check(surface == 1 || surface == 3, "Plot is not surrounded by roads on all four sides");
                }
            }
            for (var block : plan.blocks()) widths.add(block.width());
            for (var a : plan.buildings()) for (var b : plan.buildings()) {
                int af = (templates.get(a.template()).front() + a.rotation()) % 4;
                int bf = (templates.get(b.template()).front() + b.rotation()) % 4;
                if (af == 0 && bf == 2 && a.bounds().maxZ() + 18 == b.bounds().z()
                        && a.bounds().x() < b.bounds().maxX() && a.bounds().maxX() > b.bounds().x()) facingPair = true;
                if (af == 3 && bf == 1 && a.bounds().maxX() + 18 == b.bounds().x()
                        && a.bounds().z() < b.bounds().maxZ() && a.bounds().maxZ() > b.bounds().z()) facingPair = true;
            }
            for (int i = 0; i < plan.buildings().size(); i++) {
                var building = plan.buildings().get(i);
                rotations.add(building.rotation());
                generated.add(building.template());
                var bounds = building.bounds();
                var block = plan.blocks().stream().filter(b -> b.contains(bounds.x(), bounds.z())
                        && b.contains(bounds.maxX() - 1, bounds.maxZ() - 1)).findFirst().orElseThrow();
                int frontX = bounds.x() + bounds.width() / 2, frontZ = bounds.z() + bounds.depth() / 2;
                switch ((building.rotation() + templates.get(building.template()).front()) % 4) {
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
                int a = MortalCityLayout.surface(plan, rx * 768 + 20, rz * 768 + offset);
                int b = MortalCityLayout.surface(plan, rx * 768 + offset, rz * 768 + 20);
                check((a == 1 || a == 3) && (b == 1 || b == 3), "Arterial disconnected");
            }
        }
        check(generated.size() == templates.size(), "Some templates never participate in layouts");
        check(facingPair, "No buildings face each other across a street");
        var apartmentsOnly = templates.subList(0, 2);
        check(!MortalCityLayout.plan(42, -1, 2, apartmentsOnly).buildings().isEmpty(), "Two-template catalog no longer works");
        checkChunkTransforms();
        check(rotations.size() == 4, "Not all rotations generated");
        check(widths.size() > 4, "Blocks remain uniform");
        System.out.println("Mortal City frontage, road continuity, rotation and deterministic layout checks passed");
    }

    /** 用原版真实旋转公式验证非对齐原点；每个模板方块必须由所在区块查到，且不能越出占地。 */
    private static void checkChunkTransforms() {
        Rotation[] rotations = {Rotation.NONE, Rotation.CLOCKWISE_90, Rotation.CLOCKWISE_180, Rotation.COUNTERCLOCKWISE_90};
        for (int[] size : new int[][]{{155, 98}, {223, 233}, {125, 278}, {5, 5}}) for (int turn = 0; turn < 4; turn++) {
            int width = size[0], depth = size[1];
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
