package com.qidate.qisplan2.ghost.module.implementation.fire;

import com.qidate.qisplan2.ghost.module.form.GhostAssets;
import com.qidate.qisplan2.ghost.module.form.GhostShape;
import com.qidate.qisplan2.ghost.module.form.GhostShape.Socket;
import static com.qidate.qisplan2.ghost.module.form.GhostShape.SURFACE;
import static com.qidate.qisplan2.ghost.module.form.GhostShape.ENERGY;
import com.qidate.qisplan2.ghost.module.GhostModule;
import com.qidate.qisplan2.ghost.module.GhostRule;
import com.qidate.qisplan2.ghost.module.data.GhostModuleInitialData;
import com.qidate.qisplan2.ghost.module.domain.GhostDomainDefinition;
import com.qidate.qisplan2.ghost.module.environment.GhostWanderTask;
import com.qidate.qisplan2.ghost.module.form.GhostForm;
import net.minecraft.resources.ResourceLocation;
import java.util.List;
import java.util.Optional;

/** 完整鬼火：规则、能力与形态只依赖世界端口，不识别自己的宿主类型。 */
public final class GhostFireModule implements GhostModule {
    @Override public int panelColor() { return 0x49efbe; }

    public static final ResourceLocation ID = ResourceLocation.parse("qisplan2:ghost_fire");
    private static final ResourceLocation ICON = ResourceLocation.parse("minecraft:textures/item/soul_lantern.png");
    /** 注册身份不代表实例身份。 */
    @Override public ResourceLocation getId() {return ID;}
    /** 新鬼火的初始强度为 800，对应三级。 */
    public static final double INITIAL_INTENSITY = 800;
    @Override public GhostModuleInitialData getInitialData(){return new GhostModuleInitialData(INITIAL_INTENSITY,0);}
    // 独立时是一簇全亮火舌。只偏好材质性质，具体传播范围完全由接收区域约束。
    private static final ResourceLocation SPRITE = GhostAssets.texture(GhostAssets.asset(ID,"flame"));
    private static final GhostForm FORM = GhostForm.DEFAULT.withVisual(new GhostForm.Visual(ICON,true,List.of()))
            .withShape(new GhostShape(new GhostShape.Body(GhostShape.FLAME,SPRITE,50,0x49efbe,List.of(
                    new Socket(SURFACE,"root",0,14,3,.95f),
                    new Socket(SURFACE,"root",-2,10,3,.7f), new Socket(SURFACE,"root",2,10,3,.7f)
            ),java.util.Map.of()),"",null,List.of(
                    new GhostShape.Part(ENERGY,GhostShape.FLAME,SPRITE,null,0x49efbe,32,false,true,java.util.Map.of(
                            GhostShape.WICK,100, GhostShape.CHAMBER,90, GhostShape.FLESH,80,
                            GhostShape.RIM,70, GhostShape.SURFACE,60)))));
    @Override public GhostForm form(){return FORM;}
    /** 未受控时通过通用行为端口游荡；鬼域常态压制由鬼域声明负责。 */
    @Override public List<GhostRule> getRules() {
        return List.of(GhostRule.autonomous(
            ResourceLocation.parse("qisplan2:ghost_fire/activity"),context->{
                var actor=context.world().actor();return actor==null?List.of():List.of(new GhostWanderTask(actor,.7));
            })
        );
    }
    /** 鬼域不单独注册，与本模块一同存在和融合。 */
    @Override public Optional<GhostDomainDefinition> domainDefinition(){return Optional.of(GhostFireModuleDomain.DEFINITION);}
}
