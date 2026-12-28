package com.qidate.qisplan2.network.payload;

import com.qidate.qisplan2.QisPlan2;
import com.qidate.qisplan2.ghost.possession.manager.BalanceProfiles;
import com.qidate.qisplan2.ghost.possession.manager.BalanceProfiles.Action;
import net.minecraft.network.RegistryFriendlyByteBuf;
import com.qidate.qisplan2.ghost.possession.manager.BalancePlan;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** 每次操作携带编辑时的方案下标，旧界面的迟到编辑不能覆盖新选中的方案。 */
public record GhostSuppressionAllocationPayload(int active, Action action, int index, String name, BalancePlan plan) implements CustomPacketPayload {
    public static final Type<GhostSuppressionAllocationPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(QisPlan2.MODID, "balance_profiles"));
    public static final StreamCodec<RegistryFriendlyByteBuf, GhostSuppressionAllocationPayload> STREAM_CODEC =
            StreamCodec.of((buf, p) -> {
                buf.writeVarInt(p.active);
                buf.writeEnum(p.action);
                switch (p.action) {
                    case EDIT -> BalancePlan.STREAM_CODEC.encode(buf, p.plan);
                    case SELECT -> buf.writeVarInt(p.index);
                    case RENAME -> buf.writeUtf(p.name, BalanceProfiles.NAME_LIMIT);
                    default -> { }
                }
            }, buf -> {
                int active = buf.readVarInt();
                var action = buf.readEnum(Action.class);
                return new GhostSuppressionAllocationPayload(active, action,
                        action == Action.SELECT ? buf.readVarInt() : 0,
                        action == Action.RENAME ? buf.readUtf(BalanceProfiles.NAME_LIMIT) : "",
                        action == Action.EDIT ? BalancePlan.STREAM_CODEC.decode(buf) : BalancePlan.EMPTY);
            });

    @Override public Type<GhostSuppressionAllocationPayload> type() { return TYPE; }
}
