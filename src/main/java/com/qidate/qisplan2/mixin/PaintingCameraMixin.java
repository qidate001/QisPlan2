package com.qidate.qisplan2.mixin;

import com.qidate.qisplan2.client.renderer.PaintingCamera;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Camera.class)
public abstract class PaintingCameraMixin {
    @Shadow protected abstract void setPosition(Vec3 position);
    @Shadow protected abstract void setRotation(float yaw,float pitch,float roll);

    @Inject(method="setup",at=@At("TAIL"))
    private void qisplan2$composePainting(CallbackInfo ci){
        if((Object)this!=Minecraft.getInstance().gameRenderer.getMainCamera())return;
        var shot=PaintingCamera.position();
        if(shot==null)return;
        setPosition(shot.position());
        setRotation(shot.yaw(),shot.pitch(),0);
    }
}
