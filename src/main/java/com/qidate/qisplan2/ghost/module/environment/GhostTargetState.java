package com.qidate.qisplan2.ghost.module.environment;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.LivingEntity;

/** 当前模块与某个目标之间的专属状态；存储位置由载体适配层决定。 */
public interface GhostTargetState {
    /** 精确累计目标上的计数；适配器可选择局部存储，避免高频改写整个来源模块。 */
    default int accumulate(LivingEntity target,String key,int amount,int interval){
        var data=read(target);int rounds=accumulate(data,key,amount,interval);write(target,data);return rounds;
    }
    /** 纯计数运算，保留余数；离开后没有采样即没有增长。 */
    static int accumulate(CompoundTag data,String key,int amount,int interval){
        if(amount<0||interval<=0)throw new IllegalArgumentException("Invalid accumulation");
        long total=Math.max(0,data.getInt(key))+(long)amount;
        data.putInt(key,(int)(total%interval));return (int)(total/interval);
    }
    /** 读取目标关联状态的副本；无记录时返回空标签。 */
    CompoundTag read(LivingEntity target);

    /** 保存目标关联状态；模块不接触载体，也不自行选择实体附件或物品组件。 */
    void write(LivingEntity target, CompoundTag data);
}
