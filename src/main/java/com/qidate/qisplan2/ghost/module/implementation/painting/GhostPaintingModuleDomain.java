package com.qidate.qisplan2.ghost.module.implementation.painting;

import com.qidate.qisplan2.ghost.domain.shape.SphereDomainShape;
import com.qidate.qisplan2.ghost.module.domain.*;
import java.util.List;
import java.util.Set;
import net.minecraft.resources.ResourceLocation;

/** 源头鬼画的灰白领地。世界搬运必须由显式能力触发，单纯展开不会破坏存档。 */
public final class GhostPaintingModuleDomain {
    private GhostPaintingModuleDomain(){}
    public static final GhostDomainDefinition DEFINITION=new GhostDomainDefinition(
            12,1,false,SphereDomainShape::new,true,false,0,true,true,
            List.of(new GhostDomainAtmosphere(.83F,.82F,.78F),new PaperAsh(),
                    new DimensionVisual(ResourceLocation.parse("qisplan2:painting_core"),
                            ResourceLocation.parse("qisplan2:painting_core"))));

    /** 同一纸灰片段也用于核心维度，融合时仍受本层空间归属与可见度限制。 */
    public record PaperAsh(boolean lite) implements GhostDomainVisualEffect {
        public PaperAsh(){this(false);}
        @Override public GhostDomainVisualEffect lightweight(){return new PaperAsh(true);}
        private static final Fragment PART=new Fragment(ResourceLocation.parse("qisplan2:effects/painting.glsl"),
                "qisPainting",Set.of(Stage.EMISSION));
        @Override public Fragment fragment(){return PART;}
        @Override public void merge(float[] row,int i,int grade,double strength){row[i]=1;row[i+1]=lite?1:0;}
    }
}
