package com.qidate.qisplan2.ghost.module.domain;

import net.minecraft.resources.ResourceLocation;
import java.util.Objects;
import java.util.Set;

/** 同一空间内可合批的视觉声明。仅描述资源和参数，不依赖客户端类、宿主或其他效果。 */
public interface GhostDomainVisualEffect extends GhostDomainEffect {
    enum Stage { PREPARE, VOLUME, COMPOSITE, EMISSION }

    /** 文件相对于 shaders/include；前缀与阶段共同确定 GLSL 入口。每种效果独占一个 RGBA 参数槽。 */
    record Fragment(ResourceLocation file, String prefix, Set<Stage> stages) {
        public Fragment {
            Objects.requireNonNull(file);
            stages=Set.copyOf(stages);
            if(!prefix.matches("[a-zA-Z][a-zA-Z0-9_]*") || stages.isEmpty()
                    || !file.getPath().matches("[a-z0-9_/-]+\\.glsl"))
                throw new IllegalArgumentException("Invalid domain fragment: "+file);
        }
    }

    /** 相同片段共享参数与累计状态，画质切换可直接换用不同片段。 */
    Fragment fragment();

    /** 默认复用普通实现，也可退化成另一种效果。 */
    default GhostDomainVisualEffect lightweight(){return this;}

    /** 在本效果的四个连续浮点数上合并参数。首值大于零时启用，初始值全零。 */
    void merge(float[] row,int offset,int layers,double strength);

    /** 统一检查声明中的非负光学参数。 */
    static void validate(float... values){
        for(float value:values)if(!Float.isFinite(value)||value<0)
            throw new IllegalArgumentException("Invalid domain visual parameter");
    }
}
