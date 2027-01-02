package com.qidate.qisplan2.ghost.module.implementation.painting;
import com.qidate.qisplan2.ghost.module.form.GhostPhysicalForm;
import com.qidate.qisplan2.ghost.module.environment.PaintingAccess;
import net.minecraft.nbt.CompoundTag;
import com.qidate.qisplan2.ghost.module.form.GhostExistence;
import net.minecraft.server.MinecraftServer;
import java.util.function.Function;

import com.qidate.qisplan2.ghost.module.*;
import com.qidate.qisplan2.ghost.module.ability.*;
import com.qidate.qisplan2.ghost.module.ability.flow.*;
import com.qidate.qisplan2.ghost.module.data.*;
import com.qidate.qisplan2.ghost.module.domain.*;
import com.qidate.qisplan2.ghost.module.event.*;
import com.qidate.qisplan2.ghost.module.form.GhostForm;
import com.qidate.qisplan2.ghost.module.form.GhostShape;
import com.qidate.qisplan2.ghost.module.form.GhostShapes;
import com.qidate.qisplan2.ghost.module.form.GhostAssets;
import java.util.*;
import net.minecraft.resources.ResourceLocation;

/** 同一个定义产生源头和衍生形态。世界编号属于实例，名称属于世界目录。 */
public final class GhostPaintingModule implements GhostModule, GhostDirectory {
    @Override public int panelColor() { return 0xe0d8c9; }

    public static final ResourceLocation ID=ResourceLocation.parse("qisplan2:ghost_painting");
    public static final String WORLD="PaintingWorld";
    private static final double DERIVATIVE_INTENSITY=10;
    private final GhostForm form;

    /** 以宽 24、高 32 像素的竖框声明挂点。画面按自身世界变化，能量停留在木框上。 */
    private static final GhostShape SHAPE = new GhostShape(new GhostShape.Body(
            GhostShape.PICTURE,canvas(null),79,0xffffff,List.of(
                    GhostShapes.face(0,30,-1.5f), GhostShapes.face(-10,16,-1.5f),
                    GhostShapes.face(10,16,-1.5f), GhostShapes.at(GhostShape.PIERCE,0,2,-1,.5f)),
            Map.of()).withRegions(GhostShape.Region.cover(GhostShape.RIM,
                    GhostShapes.energy(-10,31,-1,7), GhostShapes.energy(10,31,-1,7),
                    GhostShapes.energy(-10,4,-1,7), GhostShapes.energy(10,4,-1,7))),
            "",null,List.of(GhostShapes.accessory(GhostShape.PANEL,GhostAssets.asset(ID,"icon"),null)))
            .withVariant(WORLD,GhostPaintingModule::canvas);

    private static ResourceLocation canvas(String key) {
        String world = key == null ? "core" : key.matches("[a-z0-9_-]{1,48}") ? key : "city";
        return ID.withPath(world + "_vertical");
    }

    public GhostPaintingModule(Function<MinecraftServer,List<Row>> choices){
        form=GhostForm.DEFAULT
            .withPhysical(GhostPhysicalForm.handheld(GhostPhysicalForm.Handling.CANVAS, 0).separateListing())
                .withShape(SHAPE).withExistence(GhostForm.DEFAULT.existence().withDerivatives(
                new GhostExistence.Derivatives(WORLD,DERIVATIVE_INTENSITY,1000,choices)));
    }

    /** 旧物品模板没有保存世界编号，沿用其原本指向的人间都市。 */
    public static void registerMigration(){
        GhostModuleRegistry.migrateFrom(ID.withSuffix("_copy"),ID,data->{
            if(data.getString(WORLD).isBlank())data.putString(WORLD, "city");
        });
    }
    /** 默认可取得的画幅通往人间都市，源头仍按模块初值创建。 */
    @Override public GhostModuleData.Entry defaultBodyEntry() { return ticket("city"); }

    public static GhostModuleData.Entry ticket(String key){return ticket(key,0);}
    public static GhostModuleData.Entry ticket(String key,double revival){
        var data=new CompoundTag();
        data.putString(WORLD,key);
        return new GhostModuleData.Entry(ID,DERIVATIVE_INTENSITY,revival,data);
    }
    private boolean source(GhostModuleData.Entry entry){return form.existence().isSource(entry);}
    private static ResourceLocation action(String name){return ID.withSuffix("/"+name);}
    @Override public ResourceLocation getId(){return ID;}
    @Override public GhostDirectory directory(){return this;}
    public static final double INITIAL_INTENSITY = 30000;
    @Override public GhostModuleInitialData getInitialData(){return new GhostModuleInitialData(INITIAL_INTENSITY,0);}
    @Override public GhostForm form(){return form;}
    @Override public Optional<GhostDomainDefinition> domainDefinition(){
        return Optional.of(GhostPaintingModuleDomain.DEFINITION);
    }
    @Override public Optional<GhostDomainDefinition> domainDefinition(GhostModuleData.Entry entry){
        return source(entry)?domainDefinition():Optional.empty();
    }
    /** 老画与没有指定数据的衍生实例默认归属人间都市。 */
    private String bound(GhostModuleContext context){
        return boundWorld(context.getData());
    }
    public static String boundWorld(GhostModuleData.Entry entry){
        if(!entry.hasCustomKey(WORLD))return "core";
        var key=entry.customDataKeys(WORLD).getString(WORLD);
        return key.isEmpty() ? "city" : key;
    }
    @Override public List<Row> rows(GhostModuleContext context){
        var access=context.world().paintings();
        if(access==null)return List.of();
        var all=access.worlds();
        if(source(context.getData()))return all;
        String key=bound(context);
        return all.stream().filter(row->!row.key().equals("core") && row.key().equals(key)).toList();
    }
    @Override public boolean needsInput(ResourceLocation id){return confirm(id)||id.equals(action("rename"));}
    @Override public boolean confirm(ResourceLocation id){return id.equals(action("capture"));}
    @Override public List<ResourceLocation> actions(GhostModuleData.Entry entry){
        return (source(entry)?List.of("travel","rename","produce","collect","capture")
                :List.of("travel","rename","produce","collect")).stream().map(GhostPaintingModule::action).toList();
    }

    /** 画面被使用时，只有具有通行媒介的实例会执行穿越。 */
    @Override public List<GhostRule> getRules(){
        return List.of(new GhostRule(){
            public ResourceLocation getId(){return action("passage");}
            public Set<Class<? extends GhostEvent>> eventTypes(){return Set.of(GhostUseEvent.class);}
            public boolean canTrigger(GhostRuleContext c,GhostEvent event){return event instanceof GhostUseEvent;}
            public void onTrigger(GhostRuleContext c,GhostEvent event){c.tryExecuteAbility(action("pass"),event);}
        });
    }
    @Override public List<GhostAbility> getIntrinsicAbilities(){return getIntrinsicAbilities(null);}
    @Override public List<GhostAbility> getIntrinsicAbilities(GhostModuleData.Entry entry){
        List<GhostAbility> result=new ArrayList<>();
        for(var id:actions(entry))result.add(new Operation(id));
        result.add(new Operation(action("pass")));
        return List.copyOf(result);
    }

    /** 面板与轮盘共用执行器。直接释放默认选择绑定世界，拿取不检查归属。 */
    private final class Operation implements GhostAbility {
        private final ResourceLocation id;
        Operation(ResourceLocation id){this.id=id;}
        public ResourceLocation getId(){return id;}
        public boolean domainBound(){return id.equals(action("capture"));}
        public boolean isPublicSkill(){return !id.equals(action("pass"));}
        public GhostAbilityBehavior<GhostAbilityContext> behavior(){return GhostAbilityBehavior.instant();}
        public List<GhostEffectTarget> targets(GhostAbilityContext c){return List.of(GhostAbilityFlow.LOCAL);}
        public boolean canExecute(GhostAbilityContext c){
            return isPublicSkill() || c.event() instanceof GhostUseEvent;
        }
        public List<GhostMedium> media(GhostAbilityContext ignored){
            return List.of(GhostMedium.of(id,c->{
                var ctx=c.getModuleContext();
                if(ctx.world().paintings()==null)return false;
                if(id.equals(action("capture"))){
                    if(!source(ctx.getData()) || !(c.parameters() instanceof Input input))return false;
                    return ctx.world().domain().exists() || input.fail("screen.qisplan2.domain.capture.closed");
                }
                if(id.equals(action("collect")) || id.equals(action("pass")))return true;
                String key=c.parameters() instanceof Input input?input.key():bound(ctx);
                return rows(ctx).stream().anyMatch(row->row.key().equals(key));
            }));
        }
        public boolean result(GhostAbilityContext c,GhostEffectTarget target,double intensity){
            var ctx=c.getModuleContext();
            var service=ctx.world().paintings();
            var input=c.parameters() instanceof Input data?data:new Input(bound(ctx),"");
            String key=input.key();
            if(service==null)return false;
            if(id.equals(action("collect")))return service.collect(intensity);
            // 融合时取主实例的复苏比例，衍生画只在生成时继承一次。
            double revival=ctx.progress().fraction()*getMaxRevival();
            if(id.equals(action("capture")) && source(ctx.getData()) && c.parameters() instanceof Input){
                var result=service.capture(input.text(),revival,intensity);
                return result==PaintingAccess.Capture.SUCCESS || input.fail("screen.qisplan2.domain.capture."+result.name().toLowerCase(Locale.ROOT));
            }
            if(c.event() instanceof GhostUseEvent use && !isPublicSkill())return service.useFrame(use.user(),bound(ctx),revival);
            if(!source(ctx.getData()) && (!key.equals(bound(ctx)) || key.equals("core")))return false;
            if(id.equals(action("rename")))return service.rename(key,input.text());
            if(id.equals(action("produce")))return service.produce(key,revival);
            return id.equals(action("travel")) && service.travel(key,revival);
        }
    }
}
