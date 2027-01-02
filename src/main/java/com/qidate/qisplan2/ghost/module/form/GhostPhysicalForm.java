package com.qidate.qisplan2.ghost.module.form;

import net.minecraft.resources.ResourceLocation;

/** 声明模型对应的结构和交互语义。实际占格、碰撞、穿戴和点击由各媒介的适配器执行。 */
public record GhostPhysicalForm(Structure structure, Handling handling, int durability,
                                ResourceLocation garment, Listing listing) {
    /** 只有显式声明物理形态才生成预设，专属目录可自行列出变体。 */
    public enum Listing { NONE, STANDARD, SEPARATE }
    public static final GhostPhysicalForm UNBOUND =
            new GhostPhysicalForm(Structure.NONE, Handling.PLAIN, 0, null, Listing.NONE);

    public GhostPhysicalForm(Structure structure, Handling handling, int durability,
                             ResourceLocation garment) {
        this(structure, handling, durability, garment, Listing.STANDARD);
    }

    public GhostPhysicalForm separateListing() {
        return new GhostPhysicalForm(structure, handling, durability, garment, Listing.SEPARATE);
    }

    public enum Structure { NONE, CUBE, HINGED, PLAQUE, KEYBOARD, STATUE, TABLET }
    public enum Handling { PLAIN, BLADE, GARMENT, FOLDING, STYLUS, CANVAS, WICK }
    public static final GhostPhysicalForm PLAIN = structure(Structure.NONE);

    public static GhostPhysicalForm structure(Structure value) {
        return new GhostPhysicalForm(value, Handling.PLAIN, 0, null);
    }

    public static GhostPhysicalForm handheld(Handling value, int durability) {
        return new GhostPhysicalForm(Structure.NONE, value, durability, null);
    }

    public static GhostPhysicalForm garment(ResourceLocation texture) {
        return new GhostPhysicalForm(Structure.NONE, Handling.GARMENT, 0, texture);
    }
}
