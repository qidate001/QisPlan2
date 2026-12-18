package com.qidate.qisplan2.ghost.module.form;
import com.qidate.qisplan2.ghost.module.data.GhostModuleData;
import com.qidate.qisplan2.ghost.module.domain.GhostDirectory;
import net.minecraft.server.MinecraftServer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.nbt.CompoundTag;
import java.util.List;
import java.util.function.Function;

import com.qidate.qisplan2.ghost.bearing.GhostModuleForm;
import com.qidate.qisplan2.ghost.bearing.SpiritualPart;
import com.qidate.qisplan2.ghost.corrosion.GhostCorrosion;
import java.util.Objects;

/** 存在声明：承载方式、侵蚀和力量来源属于同一只厉鬼，与载体种类无关。 */
public record GhostExistence(GhostModuleForm bearing, GhostCorrosion corrosion,
        boolean defaultSource, double initialPower, Derivatives derivatives) {
    public GhostExistence(GhostModuleForm bearing,GhostCorrosion corrosion,boolean source,double power){
        this(bearing,corrosion,source,power,null);
    }

    /** 同一声明允许存在多种衍生实例。稳定编号同时充当衍生标志，不再存一份容易失配的布尔值。 */
    public record Derivatives(String dataKey,double intensity,double power,
            Function<MinecraftServer,List<GhostDirectory.Row>> choices){
        public Derivatives{
            Objects.requireNonNull(choices);
            if(dataKey.isBlank() || !Double.isFinite(intensity) || intensity<0 || !Double.isFinite(power) || power<=0)
                throw new IllegalArgumentException("Invalid derivative defaults");
        }
        public GhostModuleData.Entry create(ResourceLocation id,String key){
            if(key.isBlank())throw new IllegalArgumentException("Missing derivative key");
            var data=new CompoundTag();
            data.putString(dataKey,key);
            return new GhostModuleData.Entry(id,intensity,0,data);
        }
        /** 门票等不在可选目录中的衍生物仍可通行，但不能被驾驭。 */
        public boolean valid(MinecraftServer server,String key){
            return choices.apply(server).stream().anyMatch(row->row.key().equals(key));
        }
    }

    /** 只读实例标识，无需复制整个模块数据。固定的源头或有限模块沿用原声明。 */
    public boolean isSource(GhostModuleData.Entry entry){
        return defaultSource && (derivatives==null || entry==null || !entry.hasCustomKey(derivatives.dataKey()));
    }
    public double powerFor(GhostModuleData.Entry entry){
        if(isSource(entry))return Double.POSITIVE_INFINITY;
        return derivatives==null?initialPower:derivatives.power();
    }
    public GhostExistence withDerivatives(Derivatives variants){
        return new GhostExistence(bearing,corrosion,true,0,Objects.requireNonNull(variants));
    }

    /** 驾驭只允许源头替换同名衍生，永远不合并两份不同归属的实例。 */
    public boolean replaces(GhostModuleData.Entry existing,GhostModuleData.Entry incoming){
        return derivatives!=null && existing.id().equals(incoming.id()) && !isSource(existing) && isSource(incoming);
    }
    public static final GhostExistence SOURCE = new GhostExistence(GhostModuleForm.independent(),
            GhostCorrosion.builder().add(SpiritualPart.GLOBAL, 10).build(), true, 0);
    /** 源头无限力量用类型表达，不把无穷大写入 NBT。 */
    public GhostExistence {
        Objects.requireNonNull(bearing); Objects.requireNonNull(corrosion);
        if (!Double.isFinite(initialPower) || initialPower < 0 || (!defaultSource && initialPower == 0))
            throw new IllegalArgumentException("Invalid initial spiritual power");
    }
    /** 改变承载关系，不改变力量来源。 */
    public GhostExistence withBearing(GhostModuleForm value) { return new GhostExistence(value,corrosion,defaultSource,initialPower,derivatives); }
    /** 更换侵蚀声明；所有宿主共享同一份声明。 */
    public GhostExistence withCorrosion(GhostCorrosion value) { return new GhostExistence(bearing,value,defaultSource,initialPower,derivatives); }
    /** 显式声明非源头，普通安装不会自动融合。 */
    public GhostExistence finite(double value) { return new GhostExistence(bearing,corrosion,false,value); }
}
