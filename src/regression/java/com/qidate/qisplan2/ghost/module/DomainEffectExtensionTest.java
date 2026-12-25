package com.qidate.qisplan2.ghost.module;
import com.qidate.qisplan2.ghost.module.implementation.painting.GhostPaintingModuleDomain.PaperAsh;
import com.qidate.qisplan2.client.renderer.PaperAshField;
import net.minecraft.world.phys.Vec3;
import com.qidate.qisplan2.ghost.module.composition.GhostModuleComponents;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.ListTag;
import com.qidate.qisplan2.ghost.module.data.GhostModuleData;
import com.qidate.qisplan2.ghost.module.host.painting.PaintingWorlds;
import com.qidate.qisplan2.ghost.module.implementation.painting.GhostPaintingModule;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;

import com.qidate.qisplan2.command.WorldCommands;
import com.qidate.qisplan2.ghost.domain.shape.SphereDomainShape;
import com.qidate.qisplan2.ghost.domain.client.renderer.GhostDomainClientEffects;
import com.qidate.qisplan2.ghost.domain.client.renderer.ModuleGhostDomainRenderEffect;
import com.qidate.qisplan2.ghost.module.domain.*;
import com.qidate.qisplan2.ghost.module.implementation.umbrella.GhostUmbrellaModuleDomain.GhostRainEffect;
import net.minecraft.commands.Commands;
import net.minecraft.resources.ResourceLocation;
import java.util.*;

/** 验证未知的新效果通过开放接口接入，不依赖修改框架字段或已知效果枚举。 */
public final class DomainEffectExtensionTest {
    private record Pulse(float speed) implements GhostDomainEffect {}
    private record Sparks(int count) implements GhostDomainEffect {}
    private DomainEffectExtensionTest() {}
    /** 失败时使构建终止。 */
    private static void check(boolean value,String message) { if(!value) throw new AssertionError(message); }
    /** 使用无渲染适配器验证组合、参数分发和模块身份，同时检查删除后的命令树。 */
    private static void paintingWorlds(){
        var book=new PaintingWorlds();
        var legacy=book.save(new CompoundTag(),null);
        legacy.remove("localizedPresets");
        for(var raw:legacy.getList("worlds",net.minecraft.nbt.Tag.TAG_COMPOUND)){
            var entry=(CompoundTag)raw;
            entry.putString("name",entry.getString("key").equals("core")?"鬼画核心":"人间都市");
        }
        var migrated=PaintingWorlds.load(legacy,null);
        check(migrated.rows().equals(com.qidate.qisplan2.entity.painting.GhostPaintingVariants.DEFAULTS),
                "旧默认画名与客户端预设一致");
        for(var row:migrated.rows())
            check(GhostDirectory.Row.label(row.name()).equals(net.minecraft.network.chat.Component.translatable("painting.qisplan2."+row.key())),
                    "预设画名随客户端语言变化");
        check(migrated.rename("city","人间都市") && migrated.rename("core","painting.qisplan2.city"),"预设允许改名");
        for(var row:PaintingWorlds.load(migrated.save(new CompoundTag(),null),null).rows())
            check(GhostDirectory.Row.label(row.name()).getString().equals(row.key().equals("city")?"人间都市":"painting.qisplan2.city"),
                    "自定义名称即使与旧默认名或语言键相同也保持原文");
        var pos=new BlockPos(1600,65,1600);
        book.publish(new PaintingWorlds.World("w_0","旧画",0,pos));
        var exit=new PaintingWorlds.Exit(UUID.randomUUID(),pos,Direction.WEST);
        book.mark("w_0",exit);
        check(book.rename("w_0","新画") && !book.rename("city","\n"),"只接受有效名称");
        var loaded=PaintingWorlds.load(book.save(new CompoundTag(),null),null);
        check(loaded.rows().size()==3 && loaded.find("w_0").name().equals("新画")
                && loaded.exit("w_0").equals(exit),"重命名和存档不得破坏画中出口");
        loaded.forget(exit.id());
        check(loaded.exit("w_0")==null && loaded.find("w_0")!=null,"收走画框保留画中世界");
        var painting=new GhostPaintingModule(server->List.of());
        var existence=painting.form().existence();
        var root=new GhostModuleData.Entry(painting.getId(),50);
        var copy=GhostPaintingModule.ticket("city",37.25);
        check(copy.revival()==37.25 && GhostPaintingModule.boundWorld(copy).equals("city")
                && GhostPaintingModule.boundWorld(root).equals("core"),"衍生画继承复苏度并独立绑定目标");
        var actions=painting.actions(copy);
        check(actions.size()==4 && actions.contains(painting.getId().withSuffix("/travel"))
                && actions.contains(painting.getId().withSuffix("/produce"))
                && painting.actions(root).size()==5 && painting.actions(root).containsAll(actions),"穿行与制作均不区分进出");
        check(root.id().equals(copy.id()) && existence.replaces(copy,root)
                && !existence.replaces(root,copy) && !existence.replaces(copy,copy),"同一厉鬼按存在区分源头与衍生");
        check(existence.powerFor(copy)==1000 && Double.isInfinite(existence.powerFor(root)),"实例独立计算力量");
        check(painting.domainDefinition(copy).isEmpty() && painting.domainDefinition(root).isPresent()
                && painting.getAbilities(copy).size()<painting.getAbilities(root).size(),"衍生鬼画无鬼域能力");
        var capture=painting.getId().withSuffix("/capture");
        for (var ability : painting.getIntrinsicAbilities(root))
            check(ability.domainBound() == ability.getId().equals(capture), "仅现实入画依附鬼域");
        check(painting.needsInput(capture) && painting.confirm(capture)
                && painting.actions(root).contains(capture) && !painting.actions(copy).contains(capture),
                "轮盘入画须跳转到源头目录确认");
        check(painting.needsInput(painting.getId().withSuffix("/rename"))
                && !painting.needsInput(painting.getId().withSuffix("/domain")),"只有需要填参的技能跳转目录");
        GhostPaintingModule.registerMigration();
        var old=new GhostModuleData.Entry(painting.getId().withSuffix("_copy"),12,23,true,true,new CompoundTag());
        check(old.id().equals(root.id()) && old.customData().getString("PaintingWorld").equals("city")
                && old.revival()==23 && old.sleeping() && old.deadlocked(),"旧画迁移不得提升权限或重置状态");
        // 旧版融合画把世界编号保存在组成业务段，迁移后也只能看到衍生技能。
        var data=new CompoundTag();
        var ids=new ListTag();
        String previous=painting.getId().withSuffix("_copy").toString();
        ids.add(StringTag.valueOf(previous));
        data.put(GhostModuleComponents.KEY,ids);
        var parts=new CompoundTag();
        var record=new CompoundTag();
        record.put("customData",GhostPaintingModule.ticket("w_7").customData());
        parts.put(previous,record);
        data.put(GhostModuleComponents.DATA,parts);
        var fused=new GhostModuleData.Entry(ResourceLocation.parse("qisplan2_test:fused"),60,0,data);
        var view=GhostModuleComponents.project(fused,painting.getId());
        check(view!=null && view.customData().getString(GhostPaintingModule.WORLD).equals("w_7")
                && painting.domainDefinition(view).isEmpty(),"旧版融合鬼画保留绑定编号与权限");
    }

    /** 固定时刻跨过正负格界和纵向层界，同一张纸的世界坐标必须完全不动。 */
    private static void paperMotion(boolean lite){
        int radius=lite?10:15;
        var original=new HashMap<Long,Vec3>();
        var shifted=new HashMap<Long,Vec3>();
        var later=new HashMap<Long,Vec3>();
        double time=1199.99;
        PaperAshField.sample(-.1,64.9,.1,time,radius,lite,(id,x,y,z,t)->original.put(id,new Vec3(x,y,z)));
        PaperAshField.sample(1.1,66.2,-.8,time,radius,lite,(id,x,y,z,t)->shifted.put(id,new Vec3(x,y,z)));
        PaperAshField.sample(-.1,64.9,.1,time+.02,radius,lite,(id,x,y,z,t)->later.put(id,new Vec3(x,y,z)));
        int checked=0;
        for(var point:original.entrySet()){
            var pos=point.getValue();
            if(pos.distanceToSqr(-.1,64.9,.1)>(radius-3)*(radius-3))continue;
            check(pos.equals(shifted.get(point.getKey())),"移动相机改变了纸灰位置");
            var next=later.get(point.getKey());
            check(next!=null && next.y<pos.y && next.distanceTo(pos)<.02,"跨时刻纸灰跳变");
            checked++;
        }
        // 同一采样球在间隔 1.6 格时分别有 443 / 4544 片，目标是减半。
        double baseline=lite?443:4544;
        check(checked>baseline*.43 && checked<baseline*.57,"纸灰密度偏离目标："+checked);
        System.out.println("Paper motion passed: lite="+lite+" stable flakes="+checked);
    }

    public static void run() {
        paperMotion(false);
        paperMotion(true);
        paintingWorlds();
        com.qidate.qisplan2.ghost.module.host.painting.PaintingCaptureTest.run();
        var red=new GhostDomainAtmosphere(1,0,0);
        var cyan=new GhostDomainAtmosphere(.25F,1,.65F);
        var white=new GhostDomainAtmosphere(1,1,1);
        var black=new GhostDomainAtmosphere(.12F,.12F,.12F);
        var gold=GhostDomainPalette.mix(List.of(red,cyan));
        check(gold.red()>.99 && gold.green()>.45 && gold.green()<.85 && gold.blue()<.01,"互补附近的色相应产生金色，不得乘出黑色");
        check(gold.equals(GhostDomainPalette.mix(List.of(cyan,red))),"混色必须与融合顺序无关");
        check(gold.equals(GhostDomainPalette.mix(List.of(red,cyan,white))),"纯白不得争夺色相");
        var dark=GhostDomainPalette.mix(List.of(red,cyan,black));
        check(Math.abs(dark.red()-gold.red()*.12)<1e-6 && Math.abs(dark.green()-gold.green()*.12)<1e-6,"近黑只压暗明度");
        var first=ResourceLocation.parse("qisplan2_test:effect_one");
        var second=ResourceLocation.parse("qisplan2_test:effect_two");
        var shader=ResourceLocation.parse("qisplan2:ghost_mist");
        var source=new ArrayList<GhostDomainEffect>(List.of(new Pulse(2),new Sparks(7)));
        var definition=new GhostDomainDefinition(16,false,SphereDomainShape::new,true,false,0,true,true,source);
        source.clear();
        check(definition.effects().size()==2,"声明必须复制效果列表，不能受外部修改影响");
        try { definition.effects().clear(); throw new AssertionError("效果列表必须不可变"); }
        catch(UnsupportedOperationException expected) {}
        GhostModuleRegistry.register(new GhostModule() {
            public ResourceLocation getId(){return first;}
            public Optional<GhostDomainDefinition> domainDefinition(){return Optional.of(definition);}
        });
        GhostModuleRegistry.register(new GhostModule() {
            public ResourceLocation getId(){return second;}
            public Optional<GhostDomainDefinition> domainDefinition(){return Optional.of(new GhostDomainDefinition(
                    8,false,SphereDomainShape::new,true,false,0,true,true,List.of(new Pulse(4))));}
        });
        var calls=new ArrayList<String>();
        // 内置声明也必须有绑定；此测试不创建任何窗口或真实 Shader。
        GhostDomainClientEffects.register(GhostDomainShaderEffect.class,(module,effect)->{});
        GhostDomainClientEffects.register(GhostDomainAtmosphere.class,(module,effect)->{});
        GhostDomainClientEffects.register(DimensionVisual.class,(module,effect)->{});
        GhostDomainClientEffects.register(GhostDomainVisualEffect.class,(module,effect)->{});
        GhostDomainClientEffects.register(PaperAsh.class,(module,effect)->{});
        GhostDomainClientEffects.register(GhostRainEffect.class,(module,effect)->{});
        GhostDomainClientEffects.register(Pulse.class,(module,effect)->calls.add(module+":pulse:"+effect.speed()));
        GhostDomainClientEffects.register(Sparks.class,(module,effect)->calls.add(module+":sparks:"+effect.count()));
        GhostDomainClientEffects.installModules();
        check(calls.size()==3 && calls.contains(first+":pulse:2.0") && calls.contains(first+":sparks:7")
                && calls.contains(second+":pulse:4.0"),"新效果必须携带独立参数并分发给正确模块，不能变成全局开关");
        try {
            GhostDomainClientEffects.register(Pulse.class,(module,effect)->{});
            throw new AssertionError("重复绑定必须拒绝，不能覆盖已有实现");
        } catch(IllegalStateException expected) {}
        var render=new ModuleGhostDomainRenderEffect(first,shader,"GhostMist");
        check(render.domainType().equals(first) && render.shaderId().equals(shader),"复用着色器资源不能改变鬼域模块身份");
        var root=Commands.literal("qisplan2");
        WorldCommands.register(root);
        var node=root.build();
        check(node.getChild("debug_domain")==null,"Debug鬼域命令必须彻底移除");
        check(node.getChild("debug_isolation")!=null && node.getChild("kill")!=null,"删除Debug鬼域不能影响其他命令");
        System.out.println("Open domain effect adapters, parameters and debug command removal checks passed");
    }
}
