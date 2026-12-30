package com.qidate.qisplan2.ghost.module.implementation.painting;

import com.qidate.qisplan2.ghost.domain.shape.SphereDomainShape;
import com.qidate.qisplan2.ghost.module.domain.*;
import java.util.List;
import java.util.Set;
import net.minecraft.resources.ResourceLocation;

/** 源头鬼画的灰白领地。世界搬运必须由显式能力触发，单纯展开不会破坏存档。 */
public final class GhostPaintingModuleDomain {
    private GhostPaintingModuleDomain(){}
    private static final ResourceLocation CORE=ResourceLocation.parse("qisplan2:painting_core");
    public static final GhostDomainDefinition DEFINITION=new GhostDomainDefinition(
            120,false,SphereDomainShape::new,true,false,0,true,true,
            List.of(new GhostDomainAtmosphere(.83F,.82F,.78F),new PaperTone(),
                    new PaperAsh(CORE),new DimensionVisual(CORE,ResourceLocation.parse("qisplan2:modules/ghost_painting/core"))));

    /** 纸灰以世界坐标下落，核心维度全境常驻，其他维度只在有效鬼域中出现。 */
    public record PaperAsh(ResourceLocation permanentDimension) implements GhostDomainEffect {}

    /** 灰白基调继续参加鬼域合批，着色器不再根据视线生成纸片。 */
    public record PaperTone() implements GhostDomainVisualEffect {
        private static final Fragment PART=new Fragment(ResourceLocation.parse("qisplan2:modules/ghost_painting/painting.glsl"),
                "qisPainting",Set.of(Stage.EMISSION));
        @Override public Fragment fragment(){return PART;}
        @Override public void merge(float[] row,int i,int layers,double strength){row[i]=1;}
    }
}
