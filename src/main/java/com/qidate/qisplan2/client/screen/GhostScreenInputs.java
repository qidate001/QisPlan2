package com.qidate.qisplan2.client.screen;

import com.qidate.qisplan2.core.QisConfig;
import com.qidate.qisplan2.ghost.module.implementation.GhostBookModule;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;

/** 客户端界面适配。问答服务与凭据保留在原客户端流程中，不进入厉鬼模块。 */
public final class GhostScreenInputs {
    /** 工具类无需实例化。 */
    private GhostScreenInputs() {}
    /** 仅在客户端收包后解析 Screen 类型，专服注册网络包时不加载界面类。 */
    public static void openPossession(){Minecraft.getInstance().setScreen(new GhostPossessionScreen());}
    public static void closePossession(){
        var minecraft=Minecraft.getInstance();
        if(minecraft.screen instanceof GhostPossessionScreen)minecraft.setScreen(null);
    }
    public static void openDoorPlate(BlockPos pos){Minecraft.getInstance().setScreen(new GhostDoorPlateScreen(pos));}
    public static void openTombstone(BlockPos pos){Minecraft.getInstance().setScreen(new GhostTombstoneScreen(pos));}

    /** 打开已知界面；沿用鬼书原有问答服务，不自动提交任何问题。 */
    public static void open(ResourceLocation screen) {
        var minecraft=Minecraft.getInstance();
        if (minecraft.player==null || !minecraft.player.isAlive()) return;
        if (GhostBookModule.ID.equals(screen)) minecraft.setScreen(new GhostBookScreen(
                QisConfig.CLIENT.API_KEY.get(),QisConfig.CLIENT.MODEL_NAME.get()));
    }
}
