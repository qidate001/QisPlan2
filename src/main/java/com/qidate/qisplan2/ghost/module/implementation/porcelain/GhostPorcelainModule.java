package com.qidate.qisplan2.ghost.module.implementation.porcelain;

import com.qidate.qisplan2.ghost.module.form.GhostPhysicalForm;
import com.qidate.qisplan2.ghost.module.ability.flow.*;

import com.qidate.qisplan2.ghost.module.*;
import com.qidate.qisplan2.ghost.module.ability.*;
import com.qidate.qisplan2.ghost.module.data.GhostModuleInitialData;
import com.qidate.qisplan2.ghost.module.event.*;
import com.qidate.qisplan2.ghost.module.form.*;
import com.qidate.qisplan2.ghost.module.process.*;
import net.minecraft.resources.ResourceLocation;
import java.util.*;
import com.qidate.qisplan2.ghost.module.ability.flow.GhostEffectTarget;

/** 完整鬼瓷：认证一名目标并介入其灵异过程。定义不读取实体、物品或方块宿主。 */
public final class GhostPorcelainModule implements ImmediateGhostModule {
    @Override public int panelColor() { return 0x80dbc9; }

    public static final ResourceLocation ID=ResourceLocation.parse("qisplan2:ghost_porcelain");
    public static final ResourceLocation CERTIFY=ResourceLocation.parse("qisplan2:ghost_porcelain/certify");
    private static final ResourceLocation SUBSTITUTE=ResourceLocation.parse("qisplan2:ghost_porcelain/substitute");
    private static final String TARGET="certifiedTarget";
    private static final List<GhostProcessInterceptor> INTERCEPTORS=List.of(new Protection());

    /** 鬼瓷默认是有限力量的独立式厉鬼；储量与强度是不同的数值。 */
    // 瓷质表面只允许局部附着，不会沿整个雕像传播。
    private static final GhostForm FORM = GhostForm.DEFAULT
            .withPhysical(GhostPhysicalForm.structure(GhostPhysicalForm.Structure.STATUE).withLivingTarget()).withExistence(GhostExistence.SOURCE.finite(1000))
            .withRepresentation(GhostForm.TEXT).withShape(new GhostShape(GhostShape.Body.rigid(
                    GhostAssets.asset(ID,"body"),List.of(
                            // 以掌心定位，手指和衣袖随原模型保留；底座负责整件瓷像的承托。
                            new GhostShape.Socket(GhostShape.GRIP,"sky_arm",-5.45f,28.6f,-2.2f,.66f),
                            new GhostShape.Socket(GhostShape.GRIP,"pleading_arm",5,16,-5.3f,.55f),
                            new GhostShape.Socket(GhostShape.PANEL,"torso",0,13,-3,.4f),
                            new GhostShape.Socket(GhostShape.SURFACE,"screaming_mask",0,24,-2.4f,.52f),
                            new GhostShape.Socket(GhostShape.SURFACE,"hem",0,4,-4,.65f),
                            new GhostShape.Socket(GhostShape.SURFACE,"torso",0,16,-2.8f,.75f),
                            new GhostShape.Socket(GhostShape.PIERCE,"torso",0,12,-2.7f,.5f)))
                    .withRegions(GhostShape.Region.local(GhostShape.SURFACE,
                            new GhostShape.Socket(GhostShape.ENERGY,"sky_arm",-5,32,0,8))),
                    "",null,List.of(new GhostShape.Part(GhostShape.REST,GhostShape.RIGID,
                            GhostAssets.asset(ID,"body"),null,0xffffff,1,false,true).asStructure(0,0))));
    @Override public GhostForm form(){return FORM;}
    @Override public ResourceLocation getId(){return ID;}
    @Override public GhostModuleInitialData getInitialData(){return new GhostModuleInitialData(30,0);}

    /** 认证属于对外能力，交互规则与主动调用使用同一入口。 */
    @Override public List<GhostAbility> getIntrinsicAbilities(){
        return List.of(new DefinedGhostAbility(CERTIFY,ResourceLocation.parse("minecraft:textures/block/red_glazed_terracotta.png"),
            c->recipient(c)!=null,new GhostAbilityFlow<>(GhostAbilityBehavior.instant(), c -> GhostAbilityTargets.one(recipient(c)), (c, resolvedTarget, resolvedIntensity) -> {
                var target=resolvedTarget;var context=c.getModuleContext();var data=context.getCustomData();
                data.putUUID(TARGET,(UUID)target.identity());data.putString("certifiedName",target.displayName());
                data.remove("protectionBudget");data.remove("inscription");
                return context.setCustomData(data);
            }, context -> context.getModuleContext().effectiveIntensity())).withRecipient(), new GhostAbility(){
            /** 本能力无持续前摇，显式声明瞬时行为。 */
            @Override public GhostAbilityBehavior<GhostAbilityContext> behavior(){return GhostAbilityBehavior.instant();}

            /** 当前能力的作用范围由此阶段声明。 */
            @Override public List<GhostEffectTarget> targets(GhostAbilityContext context){return List.of(GhostAbilityFlow.LOCAL);}

                public ResourceLocation getId() {return SUBSTITUTE;}
                public boolean isPublicSkill() {return false;}
                public double powerCost(GhostAbilityContext context) {return 0;}
                public boolean canExecute(GhostAbilityContext c) {return c.event() instanceof AbilityAffectEvent event
                        && event.remaining()>0 && c.getModuleContext().remainingPower()>0;}

                /** 这里只改变目标分配，真正承受和扣款由结果抵达后的宿主端口处理。 */
                @Override public boolean result(GhostAbilityContext c, GhostEffectTarget resolvedTarget, double resolvedIntensity) {
                    var event = (AbilityAffectEvent) c.event();
                    var context = c.getModuleContext();
                    event.redirect(context.world().powerRecipient(true), Math.min(event.remaining(),context.remainingPower()));

                    return true;
                }
            }
        );
    }
    /** 使用事实只提供交互对象；无明确目标时认证使用者。 */
    private static GhostEffectTarget recipient(GhostAbilityContext context){
        return context.getModuleContext().world().interactionTarget(context);
    }

    @Override public List<GhostRule> getRules(){
        return List.of(new GhostRule(){
            public ResourceLocation getId(){return ResourceLocation.parse("qisplan2:ghost_porcelain/use");}
            public Set<Class<? extends GhostEvent>> eventTypes(){return Set.of(GhostUseEvent.class);}
            public boolean canTrigger(GhostRuleContext context,GhostEvent event){return event instanceof GhostUseEvent;}
            public void onTrigger(GhostRuleContext context,GhostEvent event){context.tryExecuteAbility(CERTIFY,event);}
        },new GhostRule(){
            public ResourceLocation getId(){return ResourceLocation.parse("qisplan2:ghost_porcelain/protection");}
            public Set<Class<? extends GhostEvent>> eventTypes(){return Set.of(AbilityAffectEvent.class);}
            public boolean canTrigger(GhostRuleContext c,GhostEvent event){
                var data=c.getModuleContext().getCustomData();
                return event instanceof AbilityAffectEvent affect&&data.hasUUID(TARGET)&&data.getUUID(TARGET).equals(affect.target().identity());
            }
            public void onTrigger(GhostRuleContext c,GhostEvent event){c.tryExecuteAbility(SUBSTITUTE,event);}
        });
    }

    @Override public List<GhostProcessInterceptor> processInterceptors(){return INTERCEPTORS;}

    /** 每种过程有自己的预算；持续影响按一秒窗口消费，权限查询不会重复扣款。 */
    private static final class Protection implements GhostProcessInterceptor {
        /** 索引查到认证关系后只发布语义，如何顶替由模块规则与能力决定。 */
        public void affect(GhostModuleContext context,AbilityAffectEvent event){context.dispatchEvent(event);}
        public Set<GhostProcess.Stage> stages(){return EnumSet.allOf(GhostProcess.Stage.class);}
        public UUID target(GhostModuleContext context){var data=context.getCustomData();return data.hasUUID(TARGET)?data.getUUID(TARGET):null;}
        public void intercept(GhostModuleContext context,GhostProcess process){
            double amount=process.remaining();
            boolean ongoing=process.stage()==GhostProcess.Stage.CURSE_RUNNING || process.stage()==GhostProcess.Stage.SUPPRESSION || process.stage()==GhostProcess.Stage.DOMAIN
                || process.stage()==GhostProcess.Stage.REVIVAL;
            var data=context.getCustomData();
            var original=data.copy();
            var budgets=data.getCompound("protectionBudget");
            String key=process.stage().name();
            var budget=budgets.getCompound(key);long window=context.world().gameTime()/20;
            double paid=ongoing && budget.contains("window") && budget.getLong("window")==window?budget.getDouble("paid"):0;
            double additional=Math.max(0,amount-paid);
            double spent=Math.min(additional,context.remainingPower());
            if(GhostForm.TEXT.equals(process.form()) && !process.text().isEmpty()){
                // 文字形态会在保护者上留下同样的痕迹；不把字形变化写死进刻字框架。
                String distorted=process.text().replace("齐","齊");
                process.text(distorted);data.putString("inscription",distorted);
            }
            if(!data.equals(original))context.setCustomData(data);
            if(spent==0){process.absorb(Math.min(amount,paid));return;}
            GhostEffectTarget originalTarget=new GhostEffectTarget(){
                public Object identity(){return process.target();}
                public boolean available(){return true;}
            };
            var affect=new AbilityAffectEvent(originalTarget,spent);
            affect(context,affect);
            double received=0;
            for(var share:affect.shares())if(!share.target().identity().equals(originalTarget.identity())
                    && share.target().available() && share.target().receive(share.intensity()))received+=share.intensity();
            // 只记实际承受的份额；能力失败或源头失效不能留下虚假的已付预算。
            if(ongoing && received>0 && context.exists()){
                var current=context.getCustomData();var currentBudgets=current.getCompound("protectionBudget");
                var currentBudget=currentBudgets.getCompound(key);currentBudget.putLong("window",window);
                currentBudget.putDouble("paid",paid+received);currentBudgets.put(key,currentBudget);current.put("protectionBudget",currentBudgets);
                context.setCustomData(current);
            }
            process.absorb(Math.min(amount,paid+received));
        }
    }
}
