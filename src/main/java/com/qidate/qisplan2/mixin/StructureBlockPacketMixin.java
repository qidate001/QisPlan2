package com.qidate.qisplan2.mixin;
import com.qidate.qisplan2.core.QisConfig;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.game.ServerboundSetStructureBlockPacket;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
/** 包尾附加完整整数，避免原版单字节将大结构尺寸截断。 */
@Mixin(ServerboundSetStructureBlockPacket.class)
public abstract class StructureBlockPacketMixin {
    @Shadow @Final @Mutable private BlockPos offset;
    @Shadow @Final @Mutable private Vec3i size;
    /** 开启时补充完整尺寸，关闭时发送原版格式。 */
    @Inject(method="write", at=@At("TAIL"))
    private void writeFull(FriendlyByteBuf b, CallbackInfo ci) {
        if (!QisConfig.UNLIMITED_STRUCTURE_SIZE.get()) return;
        b.writeInt(offset.getX()); b.writeInt(offset.getY()); b.writeInt(offset.getZ());
        b.writeInt(size.getX()); b.writeInt(size.getY()); b.writeInt(size.getZ());
    }
    /** 消费在途扩展报文，服务端开关决定是否允许使用扩展值。 */
    @Inject(method="<init>(Lnet/minecraft/network/FriendlyByteBuf;)V", at=@At("TAIL"))
    private void readFull(FriendlyByteBuf b, CallbackInfo ci) {
        if (b.readableBytes()!=24) return;
        BlockPos pos=new BlockPos(b.readInt(),b.readInt(),b.readInt());
        Vec3i dimensions=new Vec3i(Math.max(0,b.readInt()),Math.max(0,b.readInt()),Math.max(0,b.readInt()));
        if (QisConfig.UNLIMITED_STRUCTURE_SIZE.get()) { offset=pos; size=dimensions; }
    }
}
