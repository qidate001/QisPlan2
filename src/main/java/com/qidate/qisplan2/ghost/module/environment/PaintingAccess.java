package com.qidate.qisplan2.ghost.module.environment;

import com.qidate.qisplan2.ghost.module.domain.GhostDirectory;
import java.util.List;
import net.minecraft.world.entity.LivingEntity;

/** 画中空间服务。位置、物品存储、维度与入口选择均由环境解释。 */
public interface PaintingAccess {
    List<GhostDirectory.Row> worlds();
    boolean useFrame(LivingEntity visitor,String world);
    boolean travel(String world,boolean leave);
    boolean rename(String world,String name);
    boolean produce(String world,boolean exit);
    boolean collect();
    /** 明确区分未满足媒介、预检失败和实际搬运异常。 */
    enum Capture { SUCCESS, CLOSED, NAME, LIMIT, UNLOADED, PARTITION, HEIGHT, INCOMPLETE, RIDERS, OCCUPIED, EXIT, FAILED }
    Capture capture(String name);
}
