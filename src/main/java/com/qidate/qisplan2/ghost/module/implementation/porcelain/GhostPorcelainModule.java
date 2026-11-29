package com.qidate.qisplan2.ghost.module.implementation.porcelain;

import com.qidate.qisplan2.ghost.module.*;
import com.qidate.qisplan2.ghost.module.ability.*;
import com.qidate.qisplan2.ghost.module.data.GhostModuleInitialData;
import com.qidate.qisplan2.ghost.module.event.*;
import com.qidate.qisplan2.ghost.module.form.*;
import com.qidate.qisplan2.ghost.module.process.*;
import net.minecraft.resources.ResourceLocation;
import java.util.*;
import net.minecraft.world.entity.LivingEntity;

/** 完整鬼瓷：认证一名目标并介入其灵异过程。定义不读取实体、物品或方块宿主。 */
public final class GhostPorcelainModule implements GhostModule {
    public static final ResourceLocation ID=ResourceLocation.parse("qisplan2:ghost_porcelain");
    public static final ResourceLocation CERTIFY=ResourceLocation.parse("qisplan2:ghost_porcelain/certify");
    private static final String TARGET="certifiedTarget";
    private static final List<GhostProcessInterceptor> INTERCEPTORS=List.of(new Protection());
    /** 鬼瓷默认是有限力量的独立式厉鬼；储量与强度是不同的数值。 */
    @Override public GhostForm form(){return GhostForm.DEFAULT.withExistence(GhostExistence.SOURCE.finite(1000)).withRepresentation(GhostForm.TEXT);}
    @Override public ResourceLocation getId(){return ID;}
    @Override public GhostModuleInitialData getInitialData(){return new GhostModuleInitialData(30,0);}
    @Override public double getNaturalRevivalRate(){return 0;}
    /** 认证属于对外能力，交互规则与主动调用使用同一入口。 */
    @Override public List<GhostAbility> getIntrinsicAbilities(){
        return List.of(new DefinedGhostAbility(CERTIFY,ResourceLocation.parse("minecraft:textures/block/red_glazed_terracotta.png"),
            c->recipient(c)!=null,c->{
                var target=recipient(c);var context=c.getModuleContext();var data=context.getCustomData();
                data.putUUID(TARGET,target.getUUID());data.putString("certifiedName",target.getName().getString());
                data.remove("protectionBudget");data.remove("inscription");
                return context.setCustomData(data);
            }));
    }
    /** 使用事实只提供交互对象；无明确目标时认证使用者。 */
    private static LivingEntity recipient(GhostAbilityContext context){
        if(context.event() instanceof GhostUseEvent use)return use.target()!=null?use.target():use.user();
        if(context.parameters() instanceof GhostInvocationParameters input)return input.recipient();
        return null;
    }
    @Override public List<GhostRule> getRules(){
        return List.of(new GhostRule(){
            public ResourceLocation getId(){return ResourceLocation.parse("qisplan2:ghost_porcelain/use");}
            public Set<Class<? extends GhostEvent>> eventTypes(){return Set.of(GhostUseEvent.class);}
            public boolean canTrigger(GhostRuleContext context,GhostEvent event){return event instanceof GhostUseEvent;}
            public void onTrigger(GhostRuleContext context,GhostEvent event){context.tryExecuteAbility(CERTIFY,event);}
        });
    }
    @Override public List<GhostProcessInterceptor> processInterceptors(){return INTERCEPTORS;}
    /** 每种过程有自己的预算；持续影响按一秒窗口消费，权限查询不会重复扣款。 */
    private static final class Protection implements GhostProcessInterceptor {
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
            if(ongoing){budget.putLong("window",window);budget.putDouble("paid",paid+spent);budgets.put(key,budget);data.put("protectionBudget",budgets);}
            if(!data.equals(original))context.setCustomData(data);
            if(spent==0 || context.spendPower(spent))process.absorb(Math.min(amount,paid+spent));
        }
    }
}
