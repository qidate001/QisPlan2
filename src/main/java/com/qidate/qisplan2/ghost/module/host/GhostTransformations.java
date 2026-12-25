package com.qidate.qisplan2.ghost.module.host;

import com.qidate.qisplan2.ghost.module.GhostHostProperties;
import com.qidate.qisplan2.ghost.module.GhostModuleHost;
import com.qidate.qisplan2.ghost.module.host.block.GhostBlockDataLocator;
import com.qidate.qisplan2.ghost.module.host.block.GhostBlockHosts;
import com.qidate.qisplan2.ghost.module.host.item.GhostItemModuleHost;
import com.qidate.qisplan2.ghost.module.host.player.PlayerGhostModuleHost;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;

import java.util.UUID;

/** 物理目标只在环境适配层解析，自愿通行与自身移动不进入强制变更判定。 */
public final class GhostTransformations {
    private GhostTransformations() {}

    /** 仅实体宿主可以豁免自身移动，手持物和穿戴物不借用持有人的身份。 */
    public static UUID movementOwner(GhostModuleHost host) {
        return GhostAbilityHostAccess.owner(host) instanceof Entity entity ? entity.getUUID() : null;
    }

    public static boolean allowsMovement(double intensity, UUID owner, Entity target) {
        return target.getUUID().equals(owner) || allows(intensity, target);
    }

    public static boolean allows(double intensity, Entity target) {
        GhostModuleHost host = switch (target) {
            case Player player -> new PlayerGhostModuleHost(player);
            case GhostModuleHost intrinsic -> intrinsic;
            case ItemEntity item -> new GhostItemModuleHost(item.getItem(),item);
            default -> null;
        };
        return GhostHostProperties.allowsTransformation(intensity, host);
    }

    public static boolean allows(double intensity, ServerLevel level, BlockPos pos, BlockState state) {
        // 大范围逐格搬运时，普通地形无需查找宿主、分配坐标或访问方块实体。
        if (!state.hasBlockEntity() && !(state.getBlock() instanceof GhostBlockDataLocator)) {
            if (!(state.getBlock() instanceof GhostModuleHost host))
                return GhostHostProperties.allowsTransformation(intensity, null);
            if (!host.allowsAbilityRevivalStimulation())
                return GhostHostProperties.allowsTransformation(intensity, host);
        }
        return GhostHostProperties.allowsTransformation(intensity, GhostBlockHosts.find(level, pos));
    }
}
