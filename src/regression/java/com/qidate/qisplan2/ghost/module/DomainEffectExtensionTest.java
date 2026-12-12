package com.qidate.qisplan2.ghost.module;

import com.qidate.qisplan2.command.WorldCommands;
import com.qidate.qisplan2.ghost.domain.shape.SphereDomainShape;
import com.qidate.qisplan2.ghost.domain.client.renderer.GhostDomainClientEffects;
import com.qidate.qisplan2.ghost.domain.client.renderer.ModuleGhostDomainRenderEffect;
import com.qidate.qisplan2.ghost.module.domain.*;
import com.qidate.qisplan2.ghost.module.implementation.umbrella.GhostRainEffect;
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
    public static void run() {
        var red=new GhostDomainAtmosphere(1,0,0,0,0,0,0,0,0);
        var cyan=new GhostDomainAtmosphere(.25F,1,.65F,0,0,0,0,0,0);
        var white=new GhostDomainAtmosphere(1,1,1,0,0,0,0,0,0);
        var black=new GhostDomainAtmosphere(.12F,.12F,.12F,0,0,0,0,0,0);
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
        var definition=new GhostDomainDefinition(16,1,false,SphereDomainShape::new,true,false,0,true,true,source);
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
                    8,1,false,SphereDomainShape::new,true,false,0,true,true,List.of(new Pulse(4))));}
        });
        var calls=new ArrayList<String>();
        // 内置声明也必须有绑定；此测试不创建任何窗口或真实 Shader。
        GhostDomainClientEffects.register(GhostDomainShaderEffect.class,(module,effect)->{});
        GhostDomainClientEffects.register(GhostDomainAtmosphere.class,(module,effect)->{});
        GhostDomainClientEffects.register(GhostDomainFlames.class,(module,effect)->{});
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
