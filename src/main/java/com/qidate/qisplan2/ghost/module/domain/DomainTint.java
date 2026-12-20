package com.qidate.qisplan2.ghost.module.domain;

import net.minecraft.resources.ResourceLocation;
import java.util.Set;

/** 普通染色按透射率合并；轻量替代效果可指定最低染色量，避免重复加深。 */
public record DomainTint(float base,float perLayer,float maximum,float minimum) implements GhostDomainVisualEffect {
    private static final Fragment SHADER=new Fragment(ResourceLocation.fromNamespaceAndPath("qisplan2","effects/tint.glsl"),
            "qisTint",Set.of(Stage.COMPOSITE));

    public DomainTint {
        GhostDomainVisualEffect.validate(base,perLayer,maximum,minimum);
        if(maximum>1 || minimum>1)throw new IllegalArgumentException("Invalid tint");
    }
    @Override public Fragment fragment(){return SHADER;}

    /** 分开累计正常染色与最低染色，合并顺序不影响结果。 */
    @Override public void merge(float[] row,int i,int layers,double strength){
        float opacity=Math.min(maximum,base+Math.max(0,layers-1)*perLayer);
        row[i+1]=1-(1-row[i+1])*(1-opacity);
        row[i+2]=Math.max(row[i+2],minimum);
        row[i]=Math.max(row[i+1],row[i+2]);
    }
}
