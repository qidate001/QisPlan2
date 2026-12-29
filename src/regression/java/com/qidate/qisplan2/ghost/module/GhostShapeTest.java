package com.qidate.qisplan2.ghost.module;

import com.qidate.qisplan2.ghost.module.composition.GhostModuleComponents;
import com.qidate.qisplan2.ghost.module.data.GhostModuleData;
import com.qidate.qisplan2.ghost.module.form.GhostForm;
import com.qidate.qisplan2.ghost.module.form.GhostShape;
import com.qidate.qisplan2.ghost.module.form.GhostShapePlan;
import com.qidate.qisplan2.ghost.module.implementation.calling.CallingGhostModule;
import com.qidate.qisplan2.ghost.module.implementation.door.knock.KnockingGhostModule;
import com.qidate.qisplan2.ghost.module.implementation.eye.GhostEyeModule;
import com.qidate.qisplan2.ghost.module.implementation.fire.GhostFireModule;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.resources.ResourceLocation;

import java.util.List;
import java.util.Map;

/** 不启动客户端即可验证组装、动态切换以及同步数据的边界。 */
final class GhostShapeTest {
    private static void check(boolean ok,String reason) { if (!ok) throw new AssertionError(reason); }

    private static GhostShapePlan plan(ResourceLocation root,int revival,boolean active,ResourceLocation... parts) {
        var data=new CompoundTag();
        var ids=new ListTag();
        for (var id:parts) ids.add(StringTag.valueOf(id.toString()));
        data.put(GhostModuleComponents.KEY,ids);
        data.putBoolean("domainOpen",active);
        data.putInt("domainLayer",6);
        data.putString("private","unrelated-business-data");
        var entry=new GhostModuleData.Entry(root,100,revival,data);
        var states=GhostShapePlan.snapshot(List.of(entry));
        var packet=GhostShapePlan.encode(states);
        check(!packet.toString().contains("unrelated-business-data"),"Leaked private data");
        var decoded=GhostShapePlan.decode(packet);
        check(decoded.equals(GhostShapePlan.resolve(states)),"Shape snapshot mismatch");
        return decoded;
    }

    static void run() {
        for (GhostModule module:List.of(new KnockingGhostModule(),new CallingGhostModule(),new GhostEyeModule(),new GhostFireModule()))
            if (!GhostModuleRegistry.contains(module.getId())) GhostModuleRegistry.register(module);
        var knock=KnockingGhostModule.ID;
        var call=CallingGhostModule.ID;
        var fire=GhostFireModule.ID;
        var eye=GhostEyeModule.ID;
        check(GhostShapePlan.resolve(List.of()).body().equals(GhostShape.STEVE),"Empty fallback");
        check(plan(fire,0,false).body().renderer().equals(GhostShape.FLAME) && plan(fire,0,false).mounts().isEmpty(),"Standalone flame");
        check(plan(eye,4,false).mounts().containsKey("head"),"Humanoid surface");
        var fused=plan(knock,12,true,eye,fire);
        check(fused.equals(plan(knock,12,true,fire,eye)),"Component order");
        check(fused.equals(plan(fire,12,true,knock,eye)),"Structural body and compatible parts");
        check(fused.body().actions().containsKey("knock") && !fused.body().actions().containsKey("call"),"Wrong action set");
        var mounts=fused.mounts().values().stream().flatMap(List::stream).toList();
        check(mounts.size()==9 && mounts.stream().map(GhostShapePlan.Mount::socket).distinct().count()==9,"Duplicate sockets");
        check(mounts.stream().filter(m->m.asset().getPath().endsWith("_open")).count()==6,"Six open eyes");
        check(mounts.stream().filter(m->m.part().role().equals(GhostShape.ENERGY)).count()==3,"Three fire points");
        var selected=new CompoundTag();
        selected.putBoolean("domainOpen",true);
        selected.putInt("domainLayer",2);
        selected.putInt("eyeMask",6);
        var pair=GhostShapePlan.resolve(GhostShapePlan.snapshot(List.of(new GhostModuleData.Entry(eye,100,12,selected))));
        check(pair.mounts().get("head").getFirst().asset().getPath().endsWith("_closed")
                && pair.mounts().get("body").stream().filter(m->m.asset().getPath().endsWith("_open")).count()==2,
                "Individual active parts");
        var closed=plan(call,99,false,eye,fire);
        check(closed.body().actions().containsKey("call") && closed.mounts().values().stream()
                .flatMap(List::stream).filter(m->m.asset().getPath().endsWith("_closed")).count()==10,"Calling body");
        check(plan(call,12,false,knock).body().asset().equals(call),"Primary wins ties");

        // 使用从未出现在内置模块中的语义和模型，证明不需要给组合写配方。
        var id=ResourceLocation.parse("test:receptacle");
        var part=ResourceLocation.parse("test:plume");
        var role=ResourceLocation.parse("test:crest");
        var socket=new GhostShape.Socket(role,"tip",0,0,0,1);
        var alternate=GhostShape.Body.geo(id,List.of(socket),Map.of());
        register(id,new GhostShape(GhostShape.STEVE,"domainOpen",alternate,List.of()));
        register(part,new GhostShape(GhostShape.STEVE,"",null,List.of(
                new GhostShape.Part(role,GhostShape.ITEM,part,null,0xffffff,4,false,false))));
        check(plan(id,0,false,part).mounts().isEmpty(),"Unsupported slot");
        check(plan(id,0,true,part).mounts().get("tip").size()==1,"Dynamic body + limited capacity");
        System.out.println("Ghost shape, generic sockets, animation selection and visual snapshot checks passed");
    }

    private static void register(ResourceLocation key,GhostShape shape) {
        GhostModuleRegistry.register(new GhostModule() {
            @Override public ResourceLocation getId() { return key; }
            @Override public GhostForm form() { return GhostForm.DEFAULT.withShape(shape); }
        });
    }
}
