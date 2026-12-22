package com.qidate.qisplan2.ghost.possession.target;

import net.minecraft.server.level.ServerPlayer;

/**
 * 一个可以被驾驭的目标。
 *
 * 驾驭系统本身不关心目标究竟是实体、物品
 * 还是其他形式的灵异存在。
 */
public interface GhostPossessionTarget {

    /** 已沉睡或死机时跳过概率会话，仍然校验承载、距离及来源。 */
    default boolean direct() { return false; }
    /** 是否允许开始本次驾驭；具体来源可在这里检查宿主承载容量。 */
    default boolean canStart(ServerPlayer player) { return true; }


    /**
     * 驾驭成功。
     *
     * @return 是否真正完成了驾驭
     */
    boolean onSuccess(
            ServerPlayer player
    );

    /**
     * 驾驭失败。
     */
    void onFailure(
            ServerPlayer player
    );
}