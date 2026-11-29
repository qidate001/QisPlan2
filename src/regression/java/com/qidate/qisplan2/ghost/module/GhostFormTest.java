package com.qidate.qisplan2.ghost.module;

import com.qidate.qisplan2.ghost.module.data.GhostModuleData;
import com.qidate.qisplan2.ghost.module.form.*;
import com.qidate.qisplan2.ghost.module.process.*;
import com.qidate.qisplan2.ghost.module.implementation.porcelain.GhostPorcelainModule;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.nbt.*;
import java.util.*;

/** 存在与过程介入的框架边界测试；不用实体类型模拟模块宿主。 */
public final class GhostFormTest {
    private static final ResourceLocation ID=GhostPorcelainModule.ID;
    private static class Host implements GhostModuleDataModifier,GhostModuleCustomDataModifier {
        GhostModuleData.Entry entry=new GhostModuleData.Entry(ID,30);
        public List<GhostModuleData.Entry> getModules(){return entry==null?List.of():List.of(entry);}
        public boolean addModule(ResourceLocation id,double strength){return false;}
        public boolean removeModule(ResourceLocation id){entry=null;return true;}
        public boolean setIntensity(ResourceLocation id,double value){return false;}
        public boolean setRevival(ResourceLocation id,double value){return false;}
        public boolean setSleeping(ResourceLocation id,boolean value){return false;}
        public boolean setDeadlocked(ResourceLocation id,boolean value){return false;}
        public CompoundTag getModuleCustomData(ResourceLocation id){return entry.customData();}
        public boolean setModuleCustomData(ResourceLocation id,CompoundTag data){entry=entry.withCustomData(data);return true;}
    }
    private static void check(boolean value,String message){if(!value)throw new AssertionError(message);}
    public static void run(){
        if(GhostModuleRegistry.get(ID)==null)GhostModuleRegistry.register(new GhostPorcelainModule());
        var definition=GhostModuleRegistry.get(ID);
        Host host=new Host();var context=new GhostModuleContext(host,ID);
        check(context.remainingPower()==1000,"finite instance starts at declared power");
        check(context.spendPower(500),"spending succeeds");
        var other=new GhostModuleData.Entry(ID,30);var data=other.customData();data.putDouble(GhostPower.KEY,300);other=other.withCustomData(data);
        check(GhostPower.assimilate(host,other)&&context.remainingPower()==800,"explicit assimilation sums 500 + 300");
        var encoded=GhostModuleData.CODEC.encodeStart(NbtOps.INSTANCE,host.getModules()).getOrThrow();
        var restored=GhostModuleData.CODEC.parse(NbtOps.INSTANCE,encoded).getOrThrow().getFirst();
        check(GhostPower.remaining(restored)==800,"power survives serialization and transfer");
        check(context.spendPower(800)&&!host.hasModule(ID),"exhaustion removes module");
        GhostModuleHost immutable=()->List.of(new GhostModuleData.Entry(ID,30));
        var staticContext=new GhostModuleContext(immutable,ID);
        check(staticContext.spendPower(2000)&&immutable.hasModule(ID),"immutable host stays immutable and does not deplete");
        check(Double.isInfinite(staticContext.remainingPower()),"immutable runtime has no finite counter");
        host=new Host();context=new GhostModuleContext(host,ID);
        UUID target=UUID.randomUUID();data=context.getCustomData();data.putUUID("certifiedTarget",target);context.setCustomData(data);
        var interceptor=definition.processInterceptors().getFirst();
        check(target.equals(interceptor.target(context)),"certification exposes only target identity");
        var first=new GhostProcess(target,GhostProcess.Stage.SUPPRESSION,GhostForm.NONE,30,"");
        interceptor.intercept(context,first);double left=context.remainingPower();
        var repeated=new GhostProcess(target,GhostProcess.Stage.SUPPRESSION,GhostForm.NONE,30,"");
        interceptor.intercept(context,repeated);
        check(first.blocked()&&repeated.blocked()&&left==context.remainingPower(),"repeated suppression queries do not charge twice");
        var stronger=new GhostProcess(target,GhostProcess.Stage.SUPPRESSION,GhostForm.NONE,50,"");
        interceptor.intercept(context,stronger);
        check(stronger.blocked()&&context.remainingPower()==left-20,"stronger ongoing pressure pays only increment");
        var text=new GhostProcess(target,GhostProcess.Stage.INSCRIPTION,GhostForm.TEXT,1,"齐");
        interceptor.intercept(context,text);
        check(text.blocked()&&text.text().equals("齊")&&context.getCustomData().getString("inscription").equals("齊"),"text interference mirrors distorted glyph on protector");
        data=context.getCustomData();UUID replacement=UUID.randomUUID();data.putUUID("certifiedTarget",replacement);context.setCustomData(data);
        check(interceptor.target(context).equals(replacement),"new certification replaces old target");
        System.out.println("Form, immutable existence, finite power, assimilation and process protection checks passed");
    }
}
