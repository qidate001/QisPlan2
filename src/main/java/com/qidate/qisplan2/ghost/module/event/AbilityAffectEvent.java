package com.qidate.qisplan2.ghost.module.event;

import com.qidate.qisplan2.ghost.module.ability.flow.GhostEffectTarget;
import java.util.*;

/** 某存在即将承受灵异能力。只描述作用事实，不包含实体、物品或方块类型。 */
public final class AbilityAffectEvent implements GhostEvent {
    public record Share(GhostEffectTarget target,double intensity) {}
    private final GhostEffectTarget original;
    private final List<Share> substitutions=new ArrayList<>();
    private double remaining;
    /** 同一次能力对不同目标分别创建事实，不允许一个目标的保护吞掉整个范围。 */
    public AbilityAffectEvent(GhostEffectTarget original,double intensity){
        this.original=Objects.requireNonNull(original);
        if(!Double.isFinite(intensity)||intensity<0)throw new IllegalArgumentException("Invalid effect intensity");
        remaining=intensity;
    }
    public GhostEffectTarget target(){return original;}
    public double remaining(){return remaining;}
    /** 仅替换尚未分配的强度；保留剩余部分继续作用于原目标。 */
    public double redirect(GhostEffectTarget replacement,double intensity){
        Objects.requireNonNull(replacement);
        if(!Double.isFinite(intensity)||intensity<0)throw new IllegalArgumentException("Invalid redirected intensity");
        if(!replacement.available()||replacement.identity().equals(original.identity()))return 0;
        double accepted=Math.min(remaining,intensity);
        if(accepted>0){substitutions.add(new Share(replacement,accepted));remaining-=accepted;}
        return accepted;
    }
    /** 返回不可变的最终分配，调用者不能修改已完成的选择。 */
    public List<Share> shares(){
        var shares=new ArrayList<>(substitutions);
        if(remaining>0)shares.add(new Share(original,remaining));
        return List.copyOf(shares);
    }
}
