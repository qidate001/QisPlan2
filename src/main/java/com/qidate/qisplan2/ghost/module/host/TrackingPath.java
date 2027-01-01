package com.qidate.qisplan2.ghost.module.host;

import com.qidate.qisplan2.core.ModBlocks;
import com.qidate.qisplan2.ghost.module.GhostPhysicalFacts;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.phys.Vec3;

/** 行动搜索和实际袭击使用同一条灵异阻隔检测路径。 */
final class TrackingPath {
    private TrackingPath() {}

    static boolean clear(Level level, Vec3 origin, LivingEntity target) {
        var start = origin.add(0, .8, 0);
        var end = target.getEyePosition();
        int steps = Math.max(1, (int)Math.ceil(start.distanceTo(end) / .5));
        for (int i = 1; i < steps; i++) {
            var pos = BlockPos.containing(start.lerp(end, (double)i / steps));
            if (!level.hasChunkAt(pos)) return false;
            var state = level.getBlockState(pos);
            if (state.is(ModBlocks.GHOST_STONE_BRICKS.get())
                    || GhostPhysicalFacts.ghostDoor(state) && !state.getValue(DoorBlock.OPEN)) return false;
        }
        return true;
    }
}
