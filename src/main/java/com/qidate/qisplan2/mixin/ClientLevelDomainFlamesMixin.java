package com.qidate.qisplan2.mixin;

import com.qidate.qisplan2.ghost.domain.client.DomainBlockFlames;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 只复用原版已经抽取的附近位置，不为鬼域另建方块扫描器。 */
@Mixin(ClientLevel.class)
public abstract class ClientLevelDomainFlamesMixin {
    /** doAnimateTick 保留其抽样坐标；原版表现结束后附加模块形态外观。 */
    @Inject(method="doAnimateTick",at=@At("TAIL"))
    private void qisplan2$domainFlames(int x,int y,int z,int range,RandomSource random,Block block,
            BlockPos.MutableBlockPos position,CallbackInfo callback) {
        DomainBlockFlames.animate((ClientLevel)(Object)this,position);
    }
}
