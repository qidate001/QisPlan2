package com.qidate.qisplan2.ghost.module.implementation.painting;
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
import java.util.*;
import net.minecraft.resources.ResourceLocation;

/** 同一个定义产生源头和衍生形态。世界编号属于实例，名称属于世界目录。 */
public final class GhostPaintingModule implements GhostModule, GhostDirectory {
    public static final ResourceLocation ID=ResourceLocation.parse("qisplan2:ghost_painting");
    public static final String WORLD="PaintingWorld";
    private static final double DERIVATIVE_INTENSITY=10;
    private final GhostForm form;

    public GhostPaintingModule(Function<MinecraftServer,List<Row>> choices){
        form=GhostForm.DEFAULT.withExistence(GhostForm.DEFAULT.existence().withDerivatives(
                new GhostExistence.Derivatives(WORLD,DERIVATIVE_INTENSITY,1000,choices)));
    }

    /** 旧物品模板没有保存世界编号，沿用其原本指向的人间都市。 */
    public static void registerMigration(){
        GhostModuleRegistry.migrateFrom(ID.withSuffix("_copy"),ID,data->{
            if(data.getString(WORLD).isBlank())data.putString(WORLD, "city");
        });
    }
    public static GhostModuleData.Entry ticket(String key){
        var data=new CompoundTag();
        data.putString(WORLD,key);
        return new GhostModuleData.Entry(ID,DERIVATIVE_INTENSITY,0,data);
    }
    private boolean source(GhostModuleData.Entry entry){return form.existence().isSource(entry);}
    private static ResourceLocation action(String name){return ID.withSuffix("/"+name);}
    @Override public ResourceLocation getId(){return ID;}
    @Override public GhostDirectory directory(){return this;}
    @Override public GhostModuleInitialData getInitialData(){return new GhostModuleInitialData(50,0);}
    @Override public GhostForm form(){return form;}
    @Override public Optional<GhostDomainDefinition> domainDefinition(){
        return Optional.of(GhostPaintingModuleDomain.DEFINITION);
    }
    @Override public Optional<GhostDomainDefinition> domainDefinition(GhostModuleData.Entry entry){
        return source(entry)?domainDefinition():Optional.empty();
    }
    @Override public GhostDomainPanel domainPanel(){
        return new GhostDomainPanel(List.of(),List.of(),List.of(),GhostDomainPresets.common(ID,action("domain")));
    }
    /** 老画与没有指定数据的衍生实例默认归属人间都市。 */
    private String bound(GhostModuleContext context){
        if(source(context.getData()))return "core";
        var key=context.getData().customDataKeys(WORLD).getString(WORLD);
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
        return (source(entry)?List.of("enter","leave","rename","entrance","exit","collect","capture","domain")
                :List.of("enter","leave","rename","entrance","exit","collect")).stream().map(GhostPaintingModule::action).toList();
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
    @Override public List<GhostAbility> getIntrinsicAbilities(){return getAbilities(null);}
    @Override public List<GhostAbility> getAbilities(GhostModuleData.Entry entry){
        List<GhostAbility> result=new ArrayList<>();
        for(var id:actions(entry))result.add(new Operation(id));
        result.add(new Operation(action("pass")));
        if(source(entry))result.addAll(GhostDomainPresets.commonAbilities(ID));
        return List.copyOf(result);
    }

    /** 面板与轮盘共用执行器。直接释放默认选择绑定世界，拿取不检查归属。 */
    private final class Operation implements GhostAbility {
        private final ResourceLocation id;
        Operation(ResourceLocation id){this.id=id;}
        public ResourceLocation getId(){return id;}
        public boolean isPublicSkill(){return !id.equals(action("pass"));}
        public GhostAbilityBehavior<GhostAbilityContext> behavior(){return GhostAbilityBehavior.instant();}
        public List<GhostEffectTarget> targets(GhostAbilityContext c){return List.of(GhostAbilityFlow.LOCAL);}
        public boolean canExecute(GhostAbilityContext c){
            return isPublicSkill() || c.event() instanceof GhostUseEvent;
        }
        public List<GhostMedium> media(GhostAbilityContext ignored){
            return List.of(GhostMedium.of(id,c->{
                var ctx=c.getModuleContext();
                if(id.equals(action("domain")))return source(ctx.getData()) && ctx.world().canToggleDomain();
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
            if(id.equals(action("domain")))return source(ctx.getData()) && ctx.world().toggleDomain();
            if(service==null)return false;
            if(id.equals(action("collect")))return service.collect();
            if(id.equals(action("capture")) && source(ctx.getData()) && c.parameters() instanceof Input){
                var result=service.capture(input.text());
                return result==PaintingAccess.Capture.SUCCESS || input.fail("screen.qisplan2.domain.capture."+result.name().toLowerCase(Locale.ROOT));
            }
            if(c.event() instanceof GhostUseEvent use && !isPublicSkill())return service.useFrame(use.user(),bound(ctx));
            if(!source(ctx.getData()) && (!key.equals(bound(ctx)) || key.equals("core")))return false;
            if(id.equals(action("rename")))return service.rename(key,input.text());
            if(id.equals(action("entrance")) || id.equals(action("exit")))return service.produce(key,id.equals(action("exit")));
            return service.travel(key,id.equals(action("leave")));
        }
    }
}
