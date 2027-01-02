package com.qidate.qisplan2.ghost.module;

import com.google.gson.JsonParser;
import com.qidate.qisplan2.ghost.module.form.GhostMaterial;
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
            var material = material(body.asset(),legacy);
            for (var bone : material.offsets().keySet())
                check(baked.getBone(bone).isPresent(),file+" 挂点偏移缺少骨骼 "+bone);
            for (var bone : material.bones().keySet())
                check(baked.getBone(bone).filter(b -> !b.getCubes().isEmpty()).isPresent(),file+" 无可换材质骨骼 "+bone);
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
        com.qidate.qisplan2.block.GhostShellPropertyTest.run();
        for (var shell : com.qidate.qisplan2.item.GhostPreset.values()) {
            var entries=shell.initial();
            if (!entries.isEmpty()) {
                check(entries.size()==1 && entries.getFirst().id().equals(shell.id()),"物理预设和初始模块不一致 "+shell);
                check(com.qidate.qisplan2.item.GhostPreset.legacy(shell.id().toString())==shell,"旧注册名定位失败");
            }
        }
        var modeled = GhostModuleRegistry.getAll().stream().filter(module -> {
            // 纯几何模型可以引用原版材质，不能只从贴图目录推断是否有模型。
            String path = "/modules/"+module.getId().getPath()+"/";
            return java.util.stream.Stream.of("models","geo","textures")
                    .anyMatch(kind -> GhostShapeTest.class.getResource("/assets/qisplan2/"+kind+path)!=null);
        }).toList();
        check(modeled.size()>=25,"模型资源目录未完整加载");
        checkModeledForms(modeled);
        checkTree();
        checkMaterials();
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

        // 用实际烘焙骨架校验琴盖、键盘和琴身，避免资源更名后挂件悄悄消失。
        var piano = GhostPianoModule.ID;
        var instrument = plan(piano,0,false).body();
        check(instrument.renderer().equals(GhostShape.RIGID),"钢琴应使用共享基岩模型");
        bake(instrument,false);
        var finish = material(instrument.asset(),false);
        check(Math.abs(finish.rigidScale()*34.4f-32)<.0001f,"钢琴应等比占满双格");
        check(finish.bones().containsKey("cabinet") && !finish.bones().containsKey("white_keys")
                && !finish.bones().containsKey("black_keys"),"琴键保留原材质");
        var burningKeys = plan(piano,12,true,fire).mounts();
        check(burningKeys.size()==1 && burningKeys.getOrDefault("white_keys",List.of()).size()==3,"火焰应沿键盘展开");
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
        // 两个互相兼容的容器共用骨名。必须终止于两个节点，能量按子节点自己的容量结算。
        var connector=ResourceLocation.parse("test:joint");
        var holder=ResourceLocation.parse("test:holder");
        var insert=ResourceLocation.parse("test:insert");
        var joint=new GhostShape.Socket(connector,"outside",0,1,0,1);
        for (var key : List.of(holder,insert)) {
            var region=key.equals(holder)?GhostShape.Region.local(GhostShape.RIM,outer)
                    :new GhostShape.Region(GhostShape.CHAMBER,1,List.of(inner,inner2));
            register(key,new GhostShape(GhostShape.Body.rigid(key,List.of(joint)).withRegions(region),"",null,
                    List.of(new GhostShape.Part(connector,GhostShape.RIGID,key,null,-1,1,false,true).asStructure(1,0))));
        }
        var tree=plan(holder,0,false,insert,fire);
        var nested=tree.mounts().get("outside").getFirst().child();
        check(tree.mounts().get("outside").size()==1 && nested.body().asset().equals(insert)
                && nested.mounts().size()==1 && nested.mounts().get("inside").size()==1,"循环挂载或嵌套区域外溢");
        System.out.println("Ghost shape, generic sockets, animation selection and visual snapshot checks passed");
    }

    private static GhostMaterial material(ResourceLocation key,boolean legacy) {
        String file=(legacy?"/resourcepacks/qisplan2_old_assets":"")+"/assets/qisplan2/ghost_materials/"+key.getPath()+".json";
        try (var stream=GhostShapeTest.class.getResourceAsStream(file)) {
            check(stream!=null,"缺少材质配置 "+file);
            return GhostMaterial.parse(key,JsonParser.parseReader(new InputStreamReader(stream,StandardCharsets.UTF_8))
                    .getAsJsonObject());
        } catch (java.io.IOException e) { throw new AssertionError(file,e); }
    }

    /** 真实模块只出现在用例中。树的每一层只通过语义及局部坐标对接。 */
    private static void checkTree() {
        var knock=KnockingGhostModule.ID;
        var fire=GhostFireModule.ID;
        var porcelain=GhostPorcelainModule.ID;
        var umbrella=GhostUmbrellaModule.ID;
        for (var candle : List.of(RedGhostCandleModule.ID,WhiteGhostCandleModule.ID)) {
            var held=plan(knock,99,false,fire,candle);
            check(held.equals(plan(fire,99,false,candle,knock)),"结构依赖输入顺序");
            check(held.mounts().size()==1 && held.materials().isEmpty(),"火焰溢出到躯干");
            var child=held.mounts().get("LeftWrist").getFirst().child();
            check(child.body().asset().equals(GhostAssets.asset(candle,"icon"))
                    && child.mounts().get("root").size()==1
                    && child.mounts().get("root").getFirst().part().role().equals(GhostShape.ENERGY),"烛芯未接收能量");
            var base=plan(candle,99,false,porcelain,GhostStoneBricksModule.ID,fire);
            var statue=base.mounts().get("root").getFirst().child();
            check(statue.body().asset().equals(GhostAssets.asset(porcelain,"body"))
                    && statue.mounts().get("sky_arm").getFirst().child().equals(child),"底座、瓷像、手持物递归挂载");
        }
        var held=plan(umbrella,99,true,porcelain,fire);
        check(held.equals(plan(porcelain,99,true,umbrella,fire))
                && held.body().asset().equals(GhostAssets.asset(porcelain,"body"))
                && held.mounts().get("sky_arm").getFirst().child().mounts().size()==16
                && held.materials().isEmpty(),"可握持的伞必须成为子节点并保留伞沿");
    }

    private static void checkMaterials() {
        var knock=KnockingGhostModule.ID;
        var porcelain=GhostPorcelainModule.ID;
        var stone=GhostStoneBricksModule.ID;
        var skin=GhostAssets.asset(knock,"body");
        var glaze=GhostAssets.asset(porcelain,"body");
        var brick=GhostAssets.asset(stone,"body");
        var definitions=Map.of(skin,material(skin,false),glaze,material(glaze,false),brick,material(brick,false));
        var porcelainSkin=definitions.get(glaze).texture();
        var stoneSkin=definitions.get(brick).texture();
        var pair=plan(knock,99,false,porcelain);
        var surfaces=GhostMaterial.resolve(definitions,pair);
        check(porcelainSkin.equals(surfaces.get("Head")) && porcelainSkin.equals(surfaces.get("Body"))
                && !surfaces.containsKey("EyeLeft") && !surfaces.containsKey("Clasps"),"仅替换声明的骨骼");
        check(GhostMaterial.resolve(definitions,plan(knock,99,false)).isEmpty(),"材质串到另一棵树");
        var actor=new GhostModuleData.Entry(knock,100);
        var a=new GhostModuleData.Entry(porcelain,100,10,new CompoundTag());
        var b=new GhostModuleData.Entry(stone,50,60,new CompoundTag());
        var states=GhostShapePlan.snapshot(List.of(actor,a,b));
        var first=GhostShapePlan.decode(GhostShapePlan.encode(states));
        check(first.materials().equals(List.of(brick,glaze))
                && stoneSkin.equals(GhostMaterial.resolve(definitions,first).get("Head")),"实际强度优先于本质强度");
        var second=GhostShapePlan.snapshot(List.of(actor,new GhostModuleData.Entry(porcelain,100,11,new CompoundTag()),b));
        check(states.equals(second),"未改变名次时不应刷新材质");
        var winner=GhostShapePlan.resolve(GhostShapePlan.snapshot(List.of(actor,b,
                new GhostModuleData.Entry(porcelain,100,60,new CompoundTag()))));
        check(porcelainSkin.equals(GhostMaterial.resolve(definitions,winner).get("Head")),"强度反超后未更新材质");
        var fused=plan(knock,99,false,stone,porcelain);
        check(fused.materials().equals(List.of(glaze,brick)),"没有使用各融合组成的独立强度");
        var tied=GhostShapePlan.resolve(GhostShapePlan.snapshot(List.of(actor,
                new GhostModuleData.Entry(stone,100,10,new CompoundTag()),a)));
        check(tied.materials().equals(List.of(glaze,brick)),"同强度必须稳定决胜");
    }

    private static void model(ResourceLocation asset) {
        String file = "/assets/"+asset.getNamespace()+"/models/"+asset.getPath()+".json";
        check(GhostShapeTest.class.getResource(file)!=null,"模型缺失 "+file);
    }

    /** 所有带资源的声明都走一次真实快照。挂载收益可让优先级接近的主体胜出，挂点必须独占。 */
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
                int highest = Math.max(shape.body().priority(),other.form().shape().body().priority());
                check(pair.body().priority()==highest || (pair.body().priority()+6>=highest
                                && pair.mounts().values().stream().flatMap(List::stream)
                                .anyMatch(m -> m.child()!=null && m.child().body().priority()==highest)),
                        "主结构选择 "+id+" "+other.getId());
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
        check(table.mounts().containsKey("cabinet") && table.mounts().get("cabinet").getFirst().socket().accepts().equals(GhostShape.REST),"承托挂点");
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
