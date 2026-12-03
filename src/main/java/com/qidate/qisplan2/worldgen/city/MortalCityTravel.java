package com.qidate.qisplan2.worldgen.city;

import com.qidate.qisplan2.core.ModDimensions;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.phys.Vec3;

/** 首版鬼画入口：所有画种共用同一个维度与入口位置。 */
public final class MortalCityTravel {
    private MortalCityTravel(){}
    /** 在道路交叉口落脚，不在建筑内部生成传送平台或覆盖方块。 */
    public static void enter(ServerPlayer player){
        var destination=player.server.getLevel(ModDimensions.MORTAL_CITY);
        if(destination==null){player.displayClientMessage(Component.translatable("message.qisplan2.mortal_city.unavailable"),true);return;}
        if(player.level()==destination)return;
        if(player.isPassenger())player.stopRiding();
        player.changeDimension(new DimensionTransition(destination,new Vec3(4.5,64,4.5),Vec3.ZERO,0,0,DimensionTransition.DO_NOTHING));
    }
}
