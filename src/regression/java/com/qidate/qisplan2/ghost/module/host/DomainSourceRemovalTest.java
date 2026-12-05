package com.qidate.qisplan2.ghost.module.host;

import com.qidate.qisplan2.ghost.module.GhostModuleHost;
import com.qidate.qisplan2.ghost.module.GhostModuleCustomDataModifier;
import com.qidate.qisplan2.ghost.module.data.GhostModuleData;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import java.util.List;
import java.util.UUID;

/** 回归曝光回调移除来源后，旧鬼域状态端口不能再访问或恢复已移除的模块。 */
public final class DomainSourceRemovalTest {
    private static final ResourceLocation MODULE=ResourceLocation.parse("qisplan2:ghost_umbrella");
    private static final ResourceLocation RULE=ResourceLocation.parse("qisplan2_test:domain_rule");
    private static final class Host implements GhostModuleHost,GhostModuleCustomDataModifier {
        boolean present=true;
        int writes;
        CompoundTag data=new CompoundTag();
        public List<GhostModuleData.Entry> getModules(){return present?List.of(new GhostModuleData.Entry(MODULE,30,0,false,false,data)):List.of();}
        public CompoundTag getModuleCustomData(ResourceLocation id){
            if(!present)throw new AssertionError("removed module must not be read");return data.copy();
        }
        public boolean setModuleCustomData(ResourceLocation id,CompoundTag value){
            if(!present)throw new AssertionError("removed module must not be recreated");data=value.copy();writes++;return true;
        }
    }
    /** 同时验证持有中的端口和回调结束后重新取得的端口。 */
    public static void run(){
        var host=new Host();var behavior=new ModuleGhostDomainBehavior(host,MODULE,null);
        var target=UUID.randomUUID();var state=behavior.ruleState(target);
        var tag=new CompoundTag();tag.putString("phase","exposed");state.write(RULE,tag);
        if(!state.read(RULE).getString("phase").equals("exposed"))throw new AssertionError("live state must persist");
        host.present=false;
        if(!state.read(RULE).isEmpty())throw new AssertionError("stale state must be empty");
        state.write(RULE,tag);
        var afterExposure=behavior.ruleState(target);
        afterExposure.write(RULE,tag);
        if(!afterExposure.read(RULE).isEmpty()||host.writes!=1)throw new AssertionError("removed module must stay removed");
        System.out.println("Domain source removal and stale rule-state lifecycle checks passed");
    }
}
