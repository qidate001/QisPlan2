package com.qidate.qisplan2.worldgen.city;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

/** 模板与世界空间的坐标变换；不依赖生成器注册表或世界加载状态。 */
final class MortalCityTemplateTransform {
    private MortalCityTemplateTransform() {}

    /** 旋转围绕模板零点进行；补偿负方向偏移，让占地最小角始终与规划矩形一致。 */
    static BlockPos templateOrigin(MortalCityLayout.Placement placement, int width, int depth, int groundY) {
        var rect = placement.bounds();
        int turn = placement.rotation();
        int x = rect.x() + (turn == 1 ? depth - 1 : turn == 2 ? width - 1 : 0);
        int z = rect.z() + (turn == 2 ? depth - 1 : turn == 3 ? width - 1 : 0);
        return new BlockPos(x, 64 - groundY, z);
    }

    /** 将组合内部的子段矩形整体旋转到世界空间，返回精确半开包围盒。 */
    static MortalCityLayout.Rect worldBounds(MortalCityLayout.Rect local, BlockPos origin, int turn) {
        Rotation rotation = switch (turn) { case 1 -> Rotation.CLOCKWISE_90; case 2 -> Rotation.CLOCKWISE_180;
            case 3 -> Rotation.COUNTERCLOCKWISE_90; default -> Rotation.NONE; };
        int minX = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
        for (int x : new int[]{local.x(), local.maxX() - 1}) for (int z : new int[]{local.z(), local.maxZ() - 1}) {
            var point = StructureTemplate.transform(new BlockPos(x, 0, z), Mirror.NONE, rotation, BlockPos.ZERO).offset(origin);
            minX = Math.min(minX, point.getX()); maxX = Math.max(maxX, point.getX());
            minZ = Math.min(minZ, point.getZ()); maxZ = Math.max(maxZ, point.getZ());
        }
        return new MortalCityLayout.Rect(minX, minZ, maxX + 1, maxZ + 1);
    }

    /** 四角反变换得到模板空间的半开查询矩形，覆盖非区块对齐时涉及的所有切片。 */
    static MortalCityLayout.Rect localBounds(BoundingBox box, BlockPos origin, int turn) {
        int minX = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
        for (int x : new int[]{box.minX(), box.maxX()}) for (int z : new int[]{box.minZ(), box.maxZ()}) {
            int dx = x - origin.getX(), dz = z - origin.getZ();
            int localX = switch (turn) { case 1 -> dz; case 2 -> -dx; case 3 -> -dz; default -> dx; };
            int localZ = switch (turn) { case 1 -> -dx; case 2 -> -dz; case 3 -> dx; default -> dz; };
            minX = Math.min(minX, localX); maxX = Math.max(maxX, localX);
            minZ = Math.min(minZ, localZ); maxZ = Math.max(maxZ, localZ);
        }
        return new MortalCityLayout.Rect(minX, minZ, maxX + 1, maxZ + 1);
    }

}
