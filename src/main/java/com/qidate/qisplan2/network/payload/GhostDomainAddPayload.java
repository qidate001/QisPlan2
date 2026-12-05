package com.qidate.qisplan2.network.payload;

import com.qidate.qisplan2.QisPlan2;
import com.qidate.qisplan2.ghost.domain.shape.CylinderDomainShape;
import com.qidate.qisplan2.ghost.domain.GhostDomain;
import com.qidate.qisplan2.ghost.domain.shape.SphereDomainShape;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.UUID;
import java.util.List;
import com.qidate.qisplan2.ghost.module.composition.GhostAreaEffectRef;

public record GhostDomainAddPayload(
        UUID id,
        UUID sourceUUID,
        ResourceLocation domainType,
        ResourceLocation dimension,
        double x,
        double y,
        double z,
        double strength,
        int layer,
        int shapeType,
        double radius,
        List<GhostAreaEffectRef> areaEffects
) implements CustomPacketPayload {
    public GhostDomainAddPayload {areaEffects=List.copyOf(areaEffects);}

    /**
     * 0 = 圆柱
     * 1 = 球体
     */
    public static final int SHAPE_CYLINDER = 0;
    public static final int SHAPE_SPHERE = 1;

    public static final Type<GhostDomainAddPayload> TYPE =
            new Type<>(
                    ResourceLocation.fromNamespaceAndPath(
                            QisPlan2.MODID,
                            "ghost_domain_add"
                    )
            );

    public static final StreamCodec<
            RegistryFriendlyByteBuf,
            GhostDomainAddPayload
            > STREAM_CODEC = StreamCodec.of(

            (buf, payload) -> {

                buf.writeUUID(payload.id());
                buf.writeUUID(payload.sourceUUID());

                buf.writeResourceLocation(
                        payload.domainType()
                );

                buf.writeResourceLocation(
                        payload.dimension()
                );

                buf.writeDouble(payload.x());
                buf.writeDouble(payload.y());
                buf.writeDouble(payload.z());

                buf.writeDouble(payload.strength());
                buf.writeInt(payload.layer());

                buf.writeInt(payload.shapeType());

                buf.writeDouble(payload.radius());
                GhostAreaEffectRef.write(buf,payload.areaEffects());
            },

            buf -> new GhostDomainAddPayload(

                    buf.readUUID(),
                    buf.readUUID(),

                    buf.readResourceLocation(),
                    buf.readResourceLocation(),

                    buf.readDouble(),
                    buf.readDouble(),
                    buf.readDouble(),

                    buf.readDouble(),
                    buf.readInt(),

                    buf.readInt(),

                    buf.readDouble(),
                    GhostAreaEffectRef.read(buf)
            )
    );

    public static GhostDomainAddPayload from(
            GhostDomain domain
    ) {

        int shapeType = SHAPE_CYLINDER;
        double radius = 0.0D;

        if (domain.getShape()
                instanceof SphereDomainShape sphere) {

            shapeType = SHAPE_SPHERE;
            radius = domain.getBaseRadius();

        } else if (domain.getShape()
                instanceof CylinderDomainShape cylinder) {

            shapeType = SHAPE_CYLINDER;
            radius = domain.getBaseRadius();
        }

        return new GhostDomainAddPayload(
                domain.getId(),
                domain.getSourceUUID(),
                domain.getType(),
                domain.getDimension().location(),
                domain.getX(),
                domain.getY(),
                domain.getZ(),
                domain.getStrength(),
                domain.getLayer(),
                shapeType,
                radius,
                domain.getBehavior().areaEffects()
        );
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}