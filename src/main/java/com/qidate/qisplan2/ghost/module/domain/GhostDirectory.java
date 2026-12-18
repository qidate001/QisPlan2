package com.qidate.qisplan2.ghost.module.domain;
import com.qidate.qisplan2.ghost.module.data.GhostModuleData;

import com.qidate.qisplan2.ghost.module.GhostModuleContext;
import com.qidate.qisplan2.ghost.module.ability.GhostAbilityParameters;
import java.util.List;
import net.minecraft.resources.ResourceLocation;

/** 可在没有可展开鬼域时使用的目录控件。客户端只提交稳定编号，服务端重新校验授权。 */
public interface GhostDirectory {
    record Row(String key,String name){}
    record Input(String key,String text) implements GhostAbilityParameters {}
    List<Row> rows(GhostModuleContext context);
    List<ResourceLocation> actions(GhostModuleData.Entry entry);
    default boolean confirm(ResourceLocation action){return false;}
}
