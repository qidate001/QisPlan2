package com.qidate.qisplan2.ghost.module.implementation.fire;

import com.qidate.qisplan2.ghost.domain.shape.SphereDomainShape;
import com.qidate.qisplan2.ghost.module.component.GhostSuppressionAura;
import com.qidate.qisplan2.ghost.module.domain.GhostDomainAtmosphere;
import com.qidate.qisplan2.ghost.module.domain.GhostDomainDefinition;
import com.qidate.qisplan2.ghost.module.domain.GhostDomainVisualEffect;
import net.minecraft.resources.ResourceLocation;
import java.util.Set;
import com.qidate.qisplan2.ghost.module.domain.DomainTint;
import com.qidate.qisplan2.ghost.module.domain.GhostDomainPalette;
import com.qidate.qisplan2.ghost.module.domain.GhostDomainTargetEffect;
import com.qidate.qisplan2.ghost.domain.particle.DomainFlameOptions;
import org.joml.Vector3f;
import java.util.List;

/** 鬼火的鬼域身体：青绿火幕和常态压制，完全通过声明接入通用运行器。 */
public final class GhostFireModuleDomain {
    private GhostFireModuleDomain() {}
    /**
     * 默认三级且不分层，不采用强度成长；复苏后自动展开。
     * 零染色、零雾密度使天空保留细节，仅火舌发光；颜色仍参与融合。
     * 灼烧是灵异压制，采用有效强度，不造成原版火焰伤害或点燃地形。
     */
    public static final GhostDomainDefinition DEFINITION = new GhostDomainDefinition(
            48,3,true,SphereDomainShape::new,true,false,0,true,true,
            List.of(new GhostDomainAtmosphere(.25F,1F,.65F),
                    new GhostDomainFlames(1F,.22F,1F)))
            .withSuppression(new GhostSuppressionAura(1,1));

    /** 体积火幕声明；颜色取共享空间混色，目标外观由宿主适配层解释。 */
    public record GhostDomainFlames(float intensity, float scale, float speed) implements GhostDomainVisualEffect, GhostDomainTargetEffect {
        @Override public boolean active(){return intensity>0;}

        /** 鬼火选择随目标移动的火舌，颜色跟随该层的融合结果。 */
        @Override public DomainFlameOptions particle(GhostDomainPalette.Color color,int trackingId){
            return new DomainFlameOptions(new Vector3f(color.red(),color.green(),color.blue()),trackingId);
        }

        private static final Fragment SHADER=new Fragment(ResourceLocation.fromNamespaceAndPath("qisplan2","effects/fire.glsl"),
                "qisFire",Set.of(Stage.VOLUME,Stage.EMISSION));

        @Override public Fragment fragment(){return SHADER;}

        /** 移动端直接复用染色效果，不加载火焰采样代码。 */
        @Override public GhostDomainVisualEffect lightweight(){
            return new DomainTint(0,0,0,Math.min(.65F,.45F*intensity));
        }

        /** 同一空间只计算一次火幕。 */
        @Override public void merge(float[] row,int i,int grade,double strength){
            row[i]=Math.max(row[i],intensity);
            row[i+1]=Math.max(row[i+1],scale);
            row[i+2]=Math.max(row[i+2],speed);
        }

        /** 强度为零关闭效果；限制参数，避免无限亮度或噪声频率。 */
        public GhostDomainFlames {
            if (!Float.isFinite(intensity) || intensity < 0 || intensity > 4
                    || !Float.isFinite(scale) || scale <= 0 || scale > 4
                    || !Float.isFinite(speed) || speed <= 0 || speed > 8)
                throw new IllegalArgumentException("Invalid flame parameters");
        }
    }
}
