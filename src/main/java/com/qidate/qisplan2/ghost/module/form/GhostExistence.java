package com.qidate.qisplan2.ghost.module.form;

import com.qidate.qisplan2.ghost.bearing.GhostModuleForm;
import com.qidate.qisplan2.ghost.bearing.SpiritualPart;
import com.qidate.qisplan2.ghost.corrosion.GhostCorrosion;
import java.util.Objects;

/** 存在声明：承载方式、侵蚀和力量来源属于同一只厉鬼，与载体种类无关。 */
public record GhostExistence(GhostModuleForm bearing, GhostCorrosion corrosion,
        boolean source, double initialPower) {
    public static final GhostExistence SOURCE = new GhostExistence(GhostModuleForm.independent(),
            GhostCorrosion.builder().add(SpiritualPart.GLOBAL, 10).build(), true, 0);
    /** 源头无限力量用类型表达，不把无穷大写入 NBT。 */
    public GhostExistence {
        Objects.requireNonNull(bearing); Objects.requireNonNull(corrosion);
        if (!Double.isFinite(initialPower) || initialPower < 0 || (!source && initialPower == 0))
            throw new IllegalArgumentException("Invalid initial spiritual power");
    }
    /** 改变承载关系，不改变力量来源。 */
    public GhostExistence withBearing(GhostModuleForm value) { return new GhostExistence(value,corrosion,source,initialPower); }
    /** 更换侵蚀声明；所有宿主共享同一份声明。 */
    public GhostExistence withCorrosion(GhostCorrosion value) { return new GhostExistence(bearing,value,source,initialPower); }
    /** 显式声明非源头，普通安装不会自动融合。 */
    public GhostExistence finite(double value) { return new GhostExistence(bearing,corrosion,false,value); }
}
