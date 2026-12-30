package com.qidate.qisplan2.ghost.module;

import com.qidate.qisplan2.ghost.module.form.GhostAssets;
import com.qidate.qisplan2.ghost.module.composition.GhostModuleComponents;
import com.qidate.qisplan2.ghost.module.data.GhostModuleData;
import com.qidate.qisplan2.ghost.module.form.GhostForm;
import com.qidate.qisplan2.ghost.module.form.GhostShape;
import com.qidate.qisplan2.ghost.module.form.GhostShapePlan;
import com.qidate.qisplan2.ghost.module.implementation.calling.CallingGhostModule;
import com.qidate.qisplan2.ghost.module.implementation.door.knock.KnockingGhostModule;
import com.qidate.qisplan2.ghost.module.implementation.eye.GhostEyeModule;
import com.qidate.qisplan2.ghost.module.implementation.fire.GhostFireModule;
import com.qidate.qisplan2.ghost.module.implementation.umbrella.GhostUmbrellaModule;
import com.qidate.qisplan2.ghost.module.implementation.porcelain.GhostPorcelainModule;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.resources.ResourceLocation;

import java.util.List;
import java.util.Map;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import software.bernie.geckolib.loading.json.raw.Model;
import software.bernie.geckolib.loading.json.typeadapter.KeyFramesAdapter;
import software.bernie.geckolib.loading.object.BakedModelFactory;
import software.bernie.geckolib.loading.object.GeometryTree;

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

    /** 通过实际的 GeckoLib 烘焙器校验两个资源包，防止骨骼改名后附件静默丢失。 */
    private static void bake(GhostShape.Body body, boolean legacy) {
        var prefix = legacy ? "/resourcepacks/qisplan2_old_assets" : "";
        var file = prefix+"/assets/qisplan2/"+GhostAssets.geometry(body.asset()).getPath();
        try (var stream = GhostShapeTest.class.getResourceAsStream(file)) {
            check(stream!=null,"Missing "+file);
            var raw = KeyFramesAdapter.GEO_GSON.fromJson(new InputStreamReader(stream,StandardCharsets.UTF_8),Model.class);
            var baked = BakedModelFactory.DEFAULT_FACTORY.constructGeoModel(GeometryTree.fromModel(raw));
            if (body.renderer().equals(GhostShape.GEO)) {
                var animation = prefix+"/assets/qisplan2/"+GhostAssets.animation(body.asset()).getPath();
                check(GhostShapeTest.class.getResource(animation)!=null,"Missing "+animation);
            }
            var points = new java.util.ArrayList<>(body.sockets());
            for (var region : body.regions()) points.addAll(region.points());
            for (var p : points) check(baked.getBone(p.bone()).isPresent(),file+" missing "+p.bone());
        } catch (java.io.IOException error) {
            throw new AssertionError(file,error);
        }
    }

    static void run() {
        for (GhostModule module:List.of(new KnockingGhostModule(),new CallingGhostModule(),new GhostEyeModule(),new GhostFireModule(),new GhostUmbrellaModule(),new GhostPorcelainModule()))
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
        check(mounts.size()==25 && mounts.stream().map(GhostShapePlan.Mount::socket).distinct().count()==25,"Duplicate sockets");
        check(mounts.stream().filter(m->m.asset().getPath().endsWith("/open")).count()==6,"Six open eyes");
        check(mounts.stream().filter(m->m.part().role().equals(GhostShape.ENERGY)).count()==19,"全身覆盖");
        var umbrella = GhostUmbrellaModule.ID;
        var spread = plan(umbrella,12,true,fire);
        check(spread.equals(plan(fire,12,true,umbrella)) && spread.mounts().size()==16
                && spread.mounts().keySet().stream().allMatch(k->k.startsWith("leaf_")),"仅沿伞沿传播");
        var tip = plan(umbrella,12,false,fire);
        check(!tip.body().equals(spread.body()) && tip.mounts().keySet().equals(java.util.Set.of("ferrule")),"收伞只点亮伞尖");
        var held = plan(knock,12,true,fire,umbrella);
        check(held.mounts().get("LeftWrist").stream().anyMatch(m -> m.asset().equals(spread.body().asset()))
                && held.mounts().size()==plan(knock,12,true,fire).mounts().size(),"握持与皮肤传播互不干扰");
        check(plan(GhostPorcelainModule.ID,0,false,fire).mounts().size()==1,"瓷质局部附着");
        check(GhostShapePlan.carried(List.of(),umbrella).body().equals(tip.body()),"没有模块仍保留空壳");
        var carrier = new CompoundTag();
        carrier.putBoolean("domainOpen",true);
        check(GhostShapePlan.carried(List.of(new GhostModuleData.Entry(umbrella,1,12,carrier),
                new GhostModuleData.Entry(fire,1)),umbrella).equals(spread),"独立模块和融合使用同一形态");
        for (var body : List.of(fused.body(),spread.body(),tip.body(),plan(GhostPorcelainModule.ID,0,false).body())) {
            bake(body,false);
            bake(body,true);
        }
        bake(plan(call,0,false).body(),false);
        var cache = new GhostShapePlan.Carrier(umbrella);
        var first = cache.update(List.of(new GhostModuleData.Entry(umbrella,1,12,carrier)));
        check(first==cache.update(List.of(new GhostModuleData.Entry(umbrella,1,12.1,carrier))),"连续复苏应复用外观");
        check(cache.update(List.of()).body().equals(tip.body()),"清空组件必须刷新空壳");
        var selected=new CompoundTag();
        selected.putBoolean("domainOpen",true);
        selected.putInt("domainLayer",2);
        selected.putInt("eyeMask",6);
        var pair=GhostShapePlan.resolve(GhostShapePlan.snapshot(List.of(new GhostModuleData.Entry(eye,100,12,selected))));
        check(pair.mounts().get("head").getFirst().asset().getPath().endsWith("/closed")
                && pair.mounts().get("body").stream().filter(m->m.asset().getPath().endsWith("/open")).count()==2,
                "Individual active parts");
        var closed=plan(call,99,false,eye,fire);
        check(closed.body().actions().containsKey("call") && closed.mounts().values().stream()
                .flatMap(List::stream).filter(m->m.asset().getPath().endsWith("/closed")).count()==10,"Calling body");
        check(plan(call,12,false,knock).body().asset().equals(GhostAssets.asset(call,"body")),"Primary wins ties");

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
        // 低优先级区域在前。容器容量不足时，不能改为沿外壳继续扩散。
        var vessel = ResourceLocation.parse("test:vessel");
        var outer = new GhostShape.Socket(GhostShape.ENERGY,"outside",0,0,0,3);
        var inner = new GhostShape.Socket(GhostShape.ENERGY,"inside",0,1,0,3);
        var inner2 = new GhostShape.Socket(GhostShape.ENERGY,"inside",0,2,0,3);
        register(vessel,new GhostShape(GhostShape.Body.rigid(vessel,List.of(outer)).withRegions(
                GhostShape.Region.local(GhostShape.RIM,outer),
                new GhostShape.Region(GhostShape.CHAMBER,1,List.of(inner,inner2)))));
        var contained = plan(vessel,0,false,fire);
        check(contained.mounts().size()==1 && contained.mounts().get("inside").size()==1,"容器优先并限制传播");
        System.out.println("Ghost shape, generic sockets, animation selection and visual snapshot checks passed");
    }

    private static void register(ResourceLocation key,GhostShape shape) {
        GhostModuleRegistry.register(new GhostModule() {
            @Override public ResourceLocation getId() { return key; }
            @Override public GhostForm form() { return GhostForm.DEFAULT.withShape(shape); }
        });
    }
}
