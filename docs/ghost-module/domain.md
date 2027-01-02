# 鬼域声明、能力与叠加

[返回开发指南目录](../ghost-module-development.md)

### 鬼域：模块声明、世界能力与客户端表现

鬼域是模块身体的一部分。分层、覆盖竞争、隔绝、追踪和生命周期属于框架；伤害、袭击等世界效果属于模块能力；雨柱、后处理、雨声属于客户端表现。三者不能混在一个控制器中。

`domainDefinition()` 返回 `Optional.empty()` 表示没有鬼域；返回 `GhostDomainDefinition` 则由统一宿主适配器维护。模块无需注册另一种鬼域，也不需要自己创建 `GhostDomain`。生命周期由 `GhostModuleRuntime` 与宿主适配器负责，模块无需调用手动维护接口。

运行时定位使用“实际宿主＋模块 ID”。物品按物品栈身份区分，不能用携带者 UUID 代替宿主身份；关闭玩家的鬼域不能关闭其手中物品上的同名鬼域。`domainOpen / domainRadius / domainLayer` 保存在模块 `customData`，运行时 `GhostDomain` 由这些数据重建。旧驭鬼数据类型仅保留兼容视图与旧存档迁移用途。

当前适配范围：暴露在世界中的实体、玩家、物品和方块都可展开鬼域；化虹、指向目标升降层与持续重启的输入实现目前仍面向玩家。其他宿主调用这些出口会返回失败，模块不能为此判断宿主类型；扩展支持时应修改适配器与底层操作。

#### 完整的最小模块

下面是可以放入 `ghost/module/implementation/ExampleMistModule.java` 的完整示例。它使用现成的雾气后处理，只公开一个开关能力，不自动造成伤害：

```java
package com.qidate.qisplan2.ghost.module.implementation;

import com.qidate.qisplan2.ghost.domain.shape.SphereDomainShape;
import com.qidate.qisplan2.ghost.module.GhostModule;
import com.qidate.qisplan2.ghost.module.ability.DefinedGhostAbility;
import com.qidate.qisplan2.ghost.module.ability.GhostAbility;
import com.qidate.qisplan2.ghost.module.ability.flow.GhostAbilityFlow;
import com.qidate.qisplan2.ghost.module.ability.flow.GhostAbilityBehavior;
import com.qidate.qisplan2.ghost.module.data.GhostModuleInitialData;
import com.qidate.qisplan2.ghost.module.domain.GhostDomainDefinition;
import com.qidate.qisplan2.ghost.module.domain.GhostDomainAtmosphere;
import com.qidate.qisplan2.ghost.module.implementation.mist.GhostMistModuleDomain.DomainMist;
import java.util.List;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;

/** 示例厉鬼：声明鬼域身体与开关能力，不认识自己的宿主。 */
public final class ExampleMistModule implements GhostModule {
    public static final ResourceLocation ID = ResourceLocation.parse("qisplan2:example_mist");
    private static final ResourceLocation TOGGLE = ResourceLocation.parse("qisplan2:example_mist/toggle");

    /** 模块身份与着色器资源身份可以不同。 */
    @Override public ResourceLocation getId() { return ID; }

    /** 新实例的初始强度和复苏。 */
    @Override public GhostModuleInitialData getInitialData() {
        return new GhostModuleInitialData(30, 0);
    }

    /** 使用框架球形几何和接触语义，组合颜色与体积雾。 */
    @Override public Optional<GhostDomainDefinition> domainDefinition() {
        return Optional.of(new GhostDomainDefinition(
                32, false, SphereDomainShape::new,
                true, false, 0, true, true,
                List.of(new GhostDomainAtmosphere(.78F,.80F,.80F),
                        new DomainMist(.045F,1,12,false))
        ));
    }

    /** 同一能力可以由轮盘、快捷键或其他可信输入渠道调用。 */
    @Override public List<GhostAbility> getIntrinsicAbilities() {
        return List.of(new DefinedGhostAbility(
                TOGGLE,
                ResourceLocation.parse("minecraft:textures/item/ender_pearl.png"),
                context -> context.getModuleContext().world().canToggleDomain(),
                new GhostAbilityFlow<>(GhostAbilityBehavior.instant(),
                        context -> List.of(GhostAbilityFlow.LOCAL),
                        (context, target, strength) -> context.getModuleContext().world().toggleDomain())
        ));
    }
}
```

完成集成还需要以下步骤：

1. 在 `GhostModuleRegistry.bootstrap()` 中添加 `register(new ExampleMistModule())`，并按需要导入类。仅注册模块，不再注册鬼域类型。
2. 在 `zh_cn.json` 和 `en_us.json` 中分别添加 `module.qisplan2.example_mist` 与 `ability.qisplan2.example_mist.toggle` 的译文。
3. 通过现有模块命令或宿主的默认模块组件安装该模块。右键开关可在形态中声明 `GhostInteraction.use("umbrella", GhostInteraction.Operation.DOMAIN)`。动作调用统一鬼域开关，伞面通过 `domainOpen` 跟随实际状态。
4. 本例直接复用 `DomainMist` 的两档着色器片段，所以无需新增资源或客户端注册。它只复用视觉，不继承鬼雾伤害能力。运行 `gradlew.bat check --offline`，然后在游戏中验证开关、跨维度、移除模块、隔绝与压制后的清理。

`GhostDomainDefinition` 的参数按顺序为：

| 参数 | 含义与实现责任 |
| --- | --- |
| `radius` | 新实例默认范围；运行时范围保存在模块数据 |
| `layered` | 通过 `.withLayering(true)` 声明可叠加，默认关闭 |
| `automatic` | 是否注册自主开域规则。由沉睡、复苏、压制和环境暴露决定能否触发 |
| `shape` | 独立几何实例工厂，例如 `SphereDomainShape::new`，不要共享可变形状 |
| `touch` | 有效覆盖是否构成身体接触 |
| `sight` | 有效覆盖是否构成来源看见目标 |
| `exposureInterval` | 周期曝光间隔，以 tick 计；0 表示不产生周期曝光 |
| `entityVision` | 是否使用框架实体视觉 |
| `teleport` | 是否允许框架化虹 |
| `effects` | 不可变的独立效果声明列表；可以为空，也可组合多个不同效果 |

分层和传送的实现继续使用 `world().domain()`。模块可以声明调层能力，但不要复制框架的覆盖优先级或实体追踪算法。

#### 状态、语义和伤害

开关、范围、叠加数使用模块 `customData` 中的 `domainOpen / domainRadius / domainLayer`，旧存档保留模块原强度，旧 `domainStrength` 缓存不再参与计算。自主开域规则每秒检查一次，调用开关或叠加技能。只有主导鬼域执行这条规则，每次增加一层。所有载体共用 `GhostAutomaticDomainRule`。清醒的鬼眼达到 12% 后，在主手、副手或已加载的模块化方块上都能自主开域。玩家驾驭后默认沉睡，可手动开域，随后按[身体控制阶段](revival-balance.md#驾驭规则和身体控制)逐渐失控。不可变静态方块不保存鬼域开关。物品按实际物品栈身份区分，不能借用携带者的同名模块。模块移除、载体失效、收起物品或外部完全压制会收回运行时域，持久字段保留；主动开启的能力不因规则死机而失效。

只对追踪器确认的最终有效覆盖集合采集事实，已经被其他鬼域或隔绝规则排除的目标不会收到事件：

- `TouchEvent`：本体与鬼域共用接触采样，一个宿主对一个目标每 tick 最多累计一次。离开后再次进入重新产生 `BEGIN`，不补算离开的时间。
- `TargetSeenEvent(target)`：来源看见目标，与 `SourceSeenEvent(observer)` 方向相反。有实体观察者时，中间层还向目标宿主派发 `SourceSeenEvent(observer)`。
- `GhostDomainExposureEvent`：周期曝光事实，携带域 ID、来源、目标和域强度。静态来源的实体字段可为空，使用 `world.containsInDomain(event.domainId(), event.target())` 校验归属，不要仅凭事件类型实施效果。

鬼雾声明每 20 tick 采样，并由自己的能力调用 `world.hurt(target, ModDamageTypes.GHOST_MIST, 0.1F)`。`hurt` 是原版数值伤害，不提交灵异袭击影响；`world.attack` 才进入灵异袭击裁决。普通伤害仍受原版伤害和死亡事件处理。当前公开的鬼雾侵蚀技能复用相同的普通伤害能力。

### 强度、等级和空间层数

- **强度**决定等级，并参与鬼域对抗。`GhostComponentDomains.base` 取主导组成的单体实际强度乘以主实例配平后的可用比例。`GhostDomainGrowth.stackedStrength(base, n)` 按 `base × 3^(n−1)` 计算展开强度，非分层鬼域固定取 `n = 1`。不能用已叠加的模块总强度再次展开。
- **等级**用于能力门槛和六级以内的鬼域对抗。`GhostDomainGrowth.gradeFor(strength)` 取满足 `强度 ≤ 100 × 3^(等级−1)` 的最小正整数。100、300 和 900 分别是前三级的上限。等级随强度实时变化，不单独保存，交界处的局部强度分摊不改变等级。
- **层数**描述实际展开的空间。只有声明 `.withLayering(true)` 的鬼域可以叠加，目前为鬼眼。首次展开一层，每次叠加多一层，上限十层。解除叠加每次撤一层，最低一层。主动关闭后清空叠加，临时受压收回时保留状态。

| 模块 | 单体基数 | 满复苏且无配平支出的一层等级 | 空间层数 |
| --- | ---: | ---: | --- |
| 鬼眼 | 100 | 1 | 1～10 |
| 鬼雾、鬼火 | 800 | 3 | 1 |
| 源头鬼画、鬼伞 | 30000 | 7 | 1 |

调低鬼眼基础强度到 10 后，三层鬼眼只有 90 强度，仍是一级。模块用 `world().domain().grade()` 判断能力门槛，用 `layer()` 判断空间是否存在对应层。飞行默认二级解锁，鬼眼五级解锁常态压制，六级解锁重启。融合组成的生效层上限见[模块融合](composition.md)。

### F4 对抗明细

右栏优先列出自己展开的鬼域，再补充当前位置的其他对抗，同一对鬼域只显示一次。短编号区分同种鬼域。按 `Shift + F4` 翻页。

- 半径按原始、实际、核心排列，单位为格。实际半径是多方压缩后的几何半径，交界中被侵入的部分还会单独裁剪。核心显示 `—` 时没有额外保留的核心。
- 对抗结果以标题中的鬼域为本域。强弱比始终用较强一方除以较弱一方。源头覆盖和结算后相交分别用 `+` 和 `−` 表示是和否。收缩后已经分离的域也会列出造成收缩的对手。
- 正在查看 F4 的双方可见最近一次破域记录，保留 100 tick，不写入存档。

### 空间对抗

`GhostDomainConflict.Node` 只接收空间、来源和强度等求解所需数据。`GhostDomainManager.conflict()` 缓存结果，输入变化后从原始半径重新计算。新实例默认允许进入、禁止离开，可通过 `.withDefaults(...)` 声明自己的权限和自动化。

- 无交集、同源或位于不同隔绝空间时互不压制。
- 强度相等时双方保留半径，部分交界均分影响。完全包裹时，较小内域保留独立领地。
- 双方均在六级以内时，按展开强度派生的等级差对抗。空间层数不参与判断。
  - 同级时双方来源可自由进出，普通目标仍按进出设置判定。强方侵入交界，弱方保留未重叠区域及源头核心。核心半径取双方有效半径中较小值的一半，多个同级对手同时侵入时取最小核心。
  - 相差一级时，弱方半径为 `原始半径 × min(1/3, 弱方强度 / 强方强度)`。只要弱方源头处在强域内，就为受压后的内域保留领地。
  - 相差两级及以上且强方覆盖弱方源头时，弱域破碎。只相交而未覆盖源头时仍按比例缩小。
- 任一方达到七级时只看强度。强弱比小于 3 时保留半径并允许双方来源进出，达到 3 时按弱强比例缩小，达到 9 且覆盖源头时破域。
- 破域会关闭手动鬼域并重置叠加，自动鬼域等待条件允许再展开。强域先结算，已破碎的域无法压制第三方。

开域时按同一套空间规则预判。声明了开域预计强度的分层鬼域，从请求层数开始寻找能维持的最低层，直接创建一次。鬼眼一层可用强度 100 时，面对 800 或 900 强度直接开二层，面对 8100 强度直接开四层。撤层会导致破域时拒绝该次撤层。无法维持任何层时开域失败。

`Result.owns` 决定实际领地，`weight` 决定当地有效强度。内域从外域中挖出领地，外域不能在内域中发出接触或曝光。边界检测用真实球体/圆柱交点，内部挖空边缘不当成外域禁出边界。能力效果经影响执行器应用局部倍率，模块持久强度不变；延迟裁决捕获产生事实时的倍率。

客户端使用同一求解器，网络同步原始范围。标准渲染效果共享 `DomainConflictGeometry`、`DomainConflictCuts`、`DomainConflictCount`、`DomainConflictIndex`；`domain_conflict.glsl` 沿视线按球体/圆柱交点分段积分实际归属与强度，外域不会在内域段渲染，内域外的外域段仍可见。专属效果参数前缀继续由模块效果声明负责，公共流水线不列举厉鬼类型。新增自定义后处理应复用该空间契约，不能仅按相机当前所在鬼域做全屏覆盖。


### 同源鬼域的对抗豁免

同源按实际物理来源标识判断，不按模块 ID、厉鬼种类或阵营判断。同一来源展开的多个鬼域跳过彼此的范围压制、源头破域、领地扣除及等强交界强度分摊，各自保留效果；与外来源的鬼域仍各自正常对抗。同一实体及其携带物品沿用实体来源 UUID，没有实体身份的静态宿主由适配层提供共用来源标识。模块只声明自己的鬼域，不读取这些宿主信息。

来源 UUID 已包含在鬼域同步数据中；服务端和客户端共同传入空间求解器。GPU 几何数据第二列的 y 分量保存核心半径占比，w 分量保存本帧来源分组，保证渲染强度与服务端的同源豁免一致，不使用可能碰撞的 UUID 哈希。

## 鬼域内部的规则与能力

`GhostDomainDefinition.withProgram(GhostComponentProgram<GhostDomainAbilityContext>)` 声明鬼域自己的规则与能力（各能力包含媒介），仍由完整厉鬼模块返回定义。上下文提供有效覆盖目标、等级、有效强度、事件及 `GhostWorldAccess`，不暴露宿主。

运行时按有效覆盖发送 `ModuleTickEvent`，按 `exposureInterval` 发送 `GhostDomainExposureEvent`。组件规则遵守来源模块的规则权限，死机、沉睡或高度压制会停用规则；常态压制作为持续能力由鬼域自身生命周期维护。

快速声明压制可使用 `withSuppression(new GhostSuppressionAura(minimumGrade, multiplier))`。鬼眼从 5 级开始、鬼雾与鬼火始终以 1 倍有效鬼域强度压制覆盖内目标。框架复用有效覆盖集合维护来源关系，退出、空间裁剪、等级变化和鬼域关闭都会撤销对应关系。自己身体不被自己的鬼域压制。

更多组件与生命周期约定见 [诅咒与持续能力](curse.md)。


### 鬼域组件规则的阶段

`withProgram(...)` 使用与诅咒相同的多入口状态机程序。`GhostDomainAbilityContext` 提供规则状态端口，
不暴露来源宿主。有效覆盖的语义与 Tick 可以推进同一条规则的不同阶段。
当前状态保存在所属模块 `customData.domainRuleStates[目标UUID][规则ID]`，
不同覆盖目标、不同模块实例互不影响，状态随模块数据保存。
这是按目标持续的行为进度，开关鬼域不会自动清空；若玩法要求重新进入时重置，由规则明确实现。
已有有效覆盖、规则压制判定仍位于适配层，阶段状态不能绕过它们。

## 鬼域组件与形态

推荐在 xxxModuleDomain.java 定义 GhostDomainDefinition，主模块只返回它。当前鬼眼、鬼雾、鬼伞已采用此结构。form() 提供统一形态，效果存入 form().visual().effects()；旧 effects() 读取门面保留。链式 withProgram/withSuppression 等会保留形态。不要把鬼域等级、分层、隔绝等框架几何写成视觉开关。

### 鬼眼与可用层数

`unlockedDomainLayers(revival)` 返回 0 时禁止开域。鬼眼在 2%、4%、6%、8%、10%、12%、14%、16%、18% 各解锁一颗眼，99% 解锁第十颗。第六颗眼解锁时才可开域。正常手动开域从一层开始，若敌方覆盖源头，会在当前上限内寻找最低可展开层。复苏回落后，超出的层数收回，低于开域门槛时关域。

鬼眼单眼基数 100、复苏 12% 且无配平支出时，一至六层分别为 12、36、108、324、972、2916。融合本质强度 800 的鬼火后，鬼火实际压制强度为 96，只覆盖第一层。复苏进度改变时，已展开的鬼域也会更新强度和等级。
