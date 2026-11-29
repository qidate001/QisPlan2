package com.qidate.qisplan2.ghost.module.process;

import net.minecraft.resources.ResourceLocation;
import java.util.UUID;
import java.util.Objects;

/** 可介入的灵异过程。它是操作上下文，不冒充世界语义事件，也不透露来源宿主。 */
public final class GhostProcess {
    public enum Stage { ATTACK, SUPPRESSION, CURSE, CURSE_RUNNING, INSCRIPTION, DOMAIN, REVIVAL }
    private final UUID target;
    private final Stage stage;
    private final ResourceLocation form;
    private double remaining;
    private String text;
    /** 一次过程在各订阅者间共享剩余量，避免重复抵挡已经消失的强度。 */
    public GhostProcess(UUID target, Stage stage, ResourceLocation form, double strength, String text) {
        this.target=Objects.requireNonNull(target);this.stage=Objects.requireNonNull(stage);this.form=Objects.requireNonNull(form);
        if(!Double.isFinite(strength)||strength<0)throw new IllegalArgumentException("Invalid process strength");
        this.remaining=strength;this.text=text==null?"":text;
    }
    public UUID target(){return target;}
    public Stage stage(){return stage;}
    public ResourceLocation form(){return form;}
    public double remaining(){return remaining;}
    public String text(){return text;}
    public boolean blocked(){return remaining<=0;}
    /** 只允许削减，不能通过负数给灵异强度增幅。 */
    public void absorb(double value){if(!Double.isFinite(value)||value<0)throw new IllegalArgumentException("Invalid absorption");remaining=Math.max(0,remaining-value);}
    /** 文字变形属于本次过程的结果；如何把它显示在世界中由宿主决定。 */
    public void text(String value){text=Objects.requireNonNull(value);}
}
