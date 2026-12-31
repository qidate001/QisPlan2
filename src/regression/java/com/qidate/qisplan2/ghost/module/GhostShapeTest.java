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
import com.qidate.qisplan2.ghost.module.implementation.painting.GhostPaintingModule;
import com.qidate.qisplan2.ghost.module.implementation.candle.RedGhostCandleModule;
import com.qidate.qisplan2.ghost.module.implementation.candle.WhiteGhostCandleModule;
import com.qidate.qisplan2.ghost.module.implementation.GhostStoneBricksModule;
import com.qidate.qisplan2.ghost.module.implementation.GhostCarpetModule;
import com.qidate.qisplan2.ghost.module.implementation.door.GhostDoorModule;
import com.qidate.qisplan2.ghost.module.implementation.GhostStoveModule;
import com.qidate.qisplan2.ghost.module.implementation.CoffinNailModule;
import com.qidate.qisplan2.ghost.module.implementation.door.GhostDoorPlateModule;
import com.qidate.qisplan2.ghost.module.implementation.GhostGrassModule;
import com.qidate.qisplan2.ghost.module.implementation.GhostShroudModule;
import com.qidate.qisplan2.ghost.module.implementation.InvisibleGhostModule;
import com.qidate.qisplan2.ghost.module.implementation.tombstone.GhostTombstoneModule;
import com.qidate.qisplan2.ghost.module.implementation.GhostPianoModule;
import com.qidate.qisplan2.ghost.module.host.entity.GhostModuleGoals;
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

    /** 独立启动真实注册表，避免其他裁决用例的同名替身覆盖形态声明。 */
    public static void main(String[] args) {
        GhostModuleRegistry.bootstrap();
        var modeled = GhostModuleRegistry.getAll().stream().filter(module -> {
            // 纯几何模型可以引用原版材质，不能只从贴图目录推断是否有模型。
            String path = "/modules/"+module.getId().getPath()+"/";
            return java.util.stream.Stream.of("models","geo","textures")
                    .anyMatch(kind -> GhostShapeTest.class.getResource("/assets/qisplan2/"+kind+path)!=null);
        }).toList();
        check(modeled.size()>=25,"模型资源目录未完整加载");
        checkModeledForms(modeled);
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

    private static void model(ResourceLocation asset) {
        String file = "/assets/"+asset.getNamespace()+"/models/"+asset.getPath()+".json";
        check(GhostShapeTest.class.getResource(file)!=null,"模型缺失 "+file);
    }

    /** 所有带资源的声明都走一次真实快照。任意顺序组合均须保留最高优先级和挂点独占性。 */
    private static void checkModeledForms(List<GhostModule> modules) {
        for (var module : modules) {
            var shape = module.form().shape();
            var id = module.getId();
            check(shape!=GhostShape.DEFAULT,"遗漏形态 "+id);
            for (var body : new GhostShape.Body[]{shape.body(),shape.activeBody()}) {
                if (body==null) continue;
                check(!body.sockets().isEmpty() || !body.regions().isEmpty(),"遗漏挂点 "+id);
                if (body.renderer().equals(GhostShape.BAKED)) {
                    check(!body.pieces().isEmpty(),"烘焙结构为空 "+id);
                    for (var piece : body.pieces()) model(piece.asset());
                }
                if (body.renderer().equals(GhostShape.HUMANOID))
                    check(GhostShapeTest.class.getResource("/assets/qisplan2/"+body.asset().getPath())!=null,"人形贴图缺失 "+id);
            }
            for (var part : shape.parts()) {
                if (part.renderer().equals(GhostShape.BAKED) || part.renderer().equals(GhostShape.ITEM)) {
                    model(part.asset());
                    if (part.activeAsset()!=null) model(part.activeAsset());
                }
            }
            for (var other : modules) {
                if (module==other) continue;
                var pair = plan(id,99,false,other.getId());
                check(pair.body().priority()==Math.max(shape.body().priority(),other.form().shape().body().priority()),
                        "主结构优先级 "+id+" "+other.getId());
                var sockets = pair.mounts().values().stream().flatMap(List::stream).map(GhostShapePlan.Mount::socket).toList();
                check(sockets.size()==sockets.stream().distinct().count(),"重复占用挂点 "+id);
            }
        }
        bake(plan(InvisibleGhostModule.ID,99,false).body(),false);
        for (var id : List.of(GhostPianoModule.ID,GhostPorcelainModule.ID,GhostGrassModule.ID,
                GhostStoneBricksModule.ID,GhostDoorModule.ID,GhostStoveModule.ID,GhostCarpetModule.ID,
                GhostTombstoneModule.ID,GhostDoorPlateModule.ID)) {
            GhostModuleHost host = () -> List.of(new GhostModuleData.Entry(id,100));
            check(GhostModuleGoals.bindings(GhostModuleRegistry.get(id),host).isEmpty(),"静物出现自主任务 "+id);
        }
        var lit = new CompoundTag();
        lit.putBoolean("lit",true);
        for (var id : List.of(RedGhostCandleModule.ID,WhiteGhostCandleModule.ID)) {
            var candle = new GhostModuleData.Entry(id,10,99,lit);
            var flame = new GhostModuleData.Entry(GhostFireModule.ID,800);
            var burning = GhostShapePlan.resolve(GhostShapePlan.snapshot(List.of(candle,flame)));
            check(burning.body().asset().getPath().endsWith("/lit") && burning.mounts().get("root").size()==1
                    && burning.body().regions().getFirst().property().equals(GhostShape.WICK),"点燃及烛芯边界");
            var held = GhostShapePlan.resolve(GhostShapePlan.snapshot(List.of(candle,new GhostModuleData.Entry(KnockingGhostModule.ID,100))));
            check(held.mounts().get("LeftWrist").getFirst().asset().equals(burning.body().asset()),"携带状态变体");
        }
        var table = plan(GhostPianoModule.ID,99,false,GhostPorcelainModule.ID);
        check(table.mounts().get("root").getFirst().socket().accepts().equals(GhostShape.REST),"承托挂点");
        var frame = new GhostShapePlan.Carrier(GhostDoorModule.ID,true);
        var fixed = frame.update(List.of(new GhostModuleData.Entry(KnockingGhostModule.ID,100),
                new GhostModuleData.Entry(GhostDoorPlateModule.ID,100)));
        check(fixed.body().pieces().size()==2 && fixed.mounts().get("root").size()==1,"固定双片结构和铭牌");
        var worn = plan(KnockingGhostModule.ID,99,false,GhostShroudModule.ID,CoffinNailModule.ID);
        check(worn.mounts().get("Body").size()==2,"衣身与穿刺挂点");
        var photo = GhostShapePlan.snapshot(List.of(GhostPaintingModule.ticket("w_42")));
        check(GhostShapePlan.decode(GhostShapePlan.encode(photo)).body().asset().getPath().equals("w_42_vertical"),"画幅同步");
        var hung = GhostShapePlan.snapshot(List.of(GhostPaintingModule.ticket("city"),
                new GhostModuleData.Entry(KnockingGhostModule.ID,100),new GhostModuleData.Entry(GhostFireModule.ID,100)));
        var mural = GhostShapePlan.decode(GhostShapePlan.encode(hung),GhostPaintingModule.ID);
        check(mural.body().renderer().equals(GhostShape.PICTURE) && mural.mounts().get("root").size()==4,
                "固定画框的边缘及挂点不能被变更");
        System.out.println("Verified "+modules.size()+" modeled modules, ordered pairs and stationary rules");
    }

    private static void register(ResourceLocation key,GhostShape shape) {
        GhostModuleRegistry.register(new GhostModule() {
            @Override public ResourceLocation getId() { return key; }
            @Override public GhostForm form() { return GhostForm.DEFAULT.withShape(shape); }
        });
    }
}
