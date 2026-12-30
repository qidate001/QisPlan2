package com.qidate.qisplan2.ghost.module.implementation.mist;

import com.qidate.qisplan2.ghost.module.component.GhostSuppressionAura;
import com.qidate.qisplan2.ghost.module.domain.GhostDomainDefinition;
import com.qidate.qisplan2.ghost.module.domain.GhostDomainAtmosphere;
import com.qidate.qisplan2.ghost.domain.shape.SphereDomainShape;
import com.qidate.qisplan2.ghost.module.domain.GhostDomainVisualEffect;
import net.minecraft.resources.ResourceLocation;
import java.util.Set;
import java.util.List;

/** GhostMist 的鬼域组件：声明形态、规则能力和框架几何；只随完整模块注册。 */
public final class GhostMistModuleDomain {
    private GhostMistModuleDomain() {}
    /** 定义不可变，可被所有宿主实例共享；实例状态仍放在模块数据中。 */
    public static final GhostDomainDefinition DEFINITION = new GhostDomainDefinition(80, true, SphereDomainShape::new,
                true, false, 20, true, true,
                List.of(new GhostDomainAtmosphere(.78F,.80F,.80F),
                        // 旧版默认密度为 .045 × 5。战斗强度改用百位数后，保留原来的光学厚度。
                        new DomainMist(.225F,1,12,false)))
                            .withSuppression(new GhostSuppressionAura(1,1));

    /** 体积雾独立定义密度、雾带波动和边缘渐隐。 */
    public record DomainMist(float density,float noise,float fade,boolean lite) implements GhostDomainVisualEffect {
        private static final Fragment NORMAL=shader("mist"), SIMPLE=shader("mist_lite");

        private static Fragment shader(String name){
            return new Fragment(ResourceLocation.fromNamespaceAndPath("qisplan2","modules/ghost_mist/"+name+".glsl"),
                    "qisMist",Set.of(Stage.VOLUME,Stage.COMPOSITE));
        }
        public DomainMist {
            GhostDomainVisualEffect.validate(density,noise,fade);
            if(noise > 1) throw new IllegalArgumentException("Invalid noise");
        }
        @Override public Fragment fragment(){return lite?SIMPLE:NORMAL;}
        @Override public GhostDomainVisualEffect lightweight(){return new DomainMist(density,noise,fade,true);}

        /** 融合时叠加实际密度，保留最大的噪声和渐隐参数。 */
        @Override public void merge(float[] row, int i, int layers, double strength){
            row[i] += density;
            row[i + 1] = Math.max(row[i + 1], noise);
            row[i + 2] = Math.max(row[i + 2], fade);
        }
    }
}
