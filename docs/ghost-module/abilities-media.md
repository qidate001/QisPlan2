# 能力与媒介

[返回开发指南目录](../ghost-module-development.md)

## 当前能力定义与执行链

### 唯一能力列表

新模块覆盖 `getIntrinsicAbilities()`：

```java
@Override
public List<GhostAbility> getIntrinsicAbilities() {
    return List.of(new FirstAbility(), new SecondAbility());
}
```

当前 `getAbilities()` 默认返回该列表的不可变副本。开发新模块不应另外覆盖它来维护第二份技能目录。

以下旧机制已经移除，不要重新引入：

- `getActiveAbilities()` 与主动技能白名单。
- `manuallySelectable()` 过滤。
- `GhostActiveAction` 预设技能枚举。
- `WorldActionAbility` 与集中式动作分发。
- 每个模块自动附加的 `player_action`。

**默认能力是公开技能；私有能力仍保留定义，但不进入玩家技能目录。** 目录收集玩家已经驾驭、满足承载条件的模块。未配置时按实例保存顺序、能力声明顺序排列。H 面板第三页或 Alt＋G 可编辑所有圈的槽位，只有前十槽对应小键盘。新解锁技能按目录顺序追加，手动移除的技能可从左侧列表拖回。二级扇面按模块 ID 从完整目录选择其他技能。

寻路更新、冷却递减、鬼域资源维护、持续代价计时等内部工作，不要仅为复用执行器而注册成技能。

### 一个能力需要定义什么

| 方法 | 当前默认值 / 用法 |
| --- | --- |
| `getId()` | 必须实现；模块内唯一且长期稳定 |
| `translationKey()` | `ability.<namespace>.<path>`，路径中的 `/` 替换为 `.` |
| `iconTexture()` | 默认原版下界之星；建议显式声明完整 PNG 路径 |
| `media(context)` | 默认空；能力自己的硬性媒介 |
| `canExecute(context)` | 必须实现；只判断，不改变状态 |
| `behavior()` | 必须实现；返回正常推进、干扰表现及身体占用声明 |
| `targets(context)` | 必须实现；行为完成后选择抽象存在列表 |
| `result(context, target, intensity)` | 必须实现；仅向最终目标提交结果，不能重新查找原目标 |
| `domainBound()` | 默认 `false`，设为 `true` 时依附当前鬼域 |
| `resultIntensity(context)` | 默认取模块可用强度，依附鬼域时取在场鬼域强度，在分流前确定 |
| `getStimulation(context)` | 成功后默认增加 0.01 点，逐刻调用每次增加 0.0005 点；代价声明见[裁决与对抗](adjudication-combat.md) |

媒介组合方式：

```text
当前能力 media(context)
    → 所有媒介都通过
    → canExecute
    → 行为推进（可跨 tick，受阻时保持占用）
    → 获取目标
    → AbilityAffectEvent 按目标身份订阅并分配强度
    → 对最终目标执行结果
    → 完成、结算并释放占用
```

媒介只属于能力。共享条件可复用 `GhostMedium` 定义或模块内部工厂，但每个能力必须显式选择自己的媒介；框架不自动继承。打开、关闭和内部袭击应分别声明所需前提。

旧的顶级 `GhostModule.getMedia()` 与 `inheritsModuleMedia()` 已移除。简单能力可使用 `new DefinedGhostAbility(...).withMedia(List.of(...))`，自定义能力覆写 `media(context)`；`GhostMedium.of(id, condition)` 可简写命名媒介。

### 两种实现写法

复杂技能推荐普通类或匿名 `GhostAbility`，便于分别声明媒介、代价和成功结果。

简单技能可以使用 `DefinedGhostAbility`：

```java
new DefinedGhostAbility(
        ResourceLocation.fromNamespaceAndPath("qisplan2", "example/stack"),
        ResourceLocation.parse("minecraft:textures/item/glowstone_dust.png"),
        c -> c.getModuleContext().world().domain().exists()
                && c.getModuleContext().world().domain().layer() < 6,
        new GhostAbilityFlow<>(
                GhostAbilityBehavior.instant(),
                c -> List.of(GhostAbilityFlow.LOCAL),
                (c, target, intensity) -> c.getModuleContext().world().domain().setLayer(
                        c.getModuleContext().world().domain().layer() + 1),
                c -> c.getModuleContext().effectiveIntensity())
)
```

需要导入 `DefinedGhostAbility`、`GhostAbilityFlow`、`GhostAbilityBehavior`、`List` 和 `ResourceLocation`。这是用法片段，不是需要新增的全局注册项。

该 record 仅保存模块传入的条件和效果函数，没有预设技能、技能 ID 分发或宿主分支。它不继承模块媒介；需要自定义刺激或能力专属媒介时，改用普通 `GhostAbility`。

### 实际执行流程

```mermaid
flowchart TD
    A[物理世界发生事实] --> B[宿主适配层发布 GhostEvent]
    B --> C[GhostModuleRuntime / GhostRuleRuntime]
    C --> D[规则满足，提交能力或灵异影响]
    D --> E[裁决获准后的延迟能力]
    E --> F[GhostAbilityExecutor]
    G[G 轮盘选择模块 ID + 能力 ID] --> H[服务端校验归属与承载]
    H --> F
    F --> I[模块可用性、媒介、canExecute]
    I --> J[模块自身的能力实现]
    J --> K[世界与环境接口]
    K --> L[宿主适配层落实效果]
```

规则和轮盘最终调用的是同一个能力 ID、同一份实现。轮盘不会自动生成 `TouchEvent`、`DoorChangedEvent` 或“受到袭击”事实。

### 调用来源归框架管理

输入适配器和调度器创建调用上下文。`GhostAbilityContext.source()` 仅在执行器所在包可见，`verifyModuleIsolation` 会拒绝模块引用 `GhostAbilityContext.Source`。融合能力转发时保留原调用权限。模块按目标、事件和媒介执行，不能根据操作者身份更换效果。

- 敲门接收目标门位置，未指定时才找准星指向的门。喊名用 `GhostTargetParameters` 传递已经锁定的跟随目标，首次瞄准和跟随步骤共用同一套媒介。
- 每个能力只通过 `getStimulation(context)` 声明复苏代价和结算时机。主动点选、规则触发、行为发起和持续调用共享一套公式与连用计时。每刻维持的能力显式返回 `GhostAbilityStimulation.perTick()`。
- 由能力产生的私有事实使用 `respondTo(事实, 后续能力, 调度器)`。框架把自主事实交给原模块的规则会话，已获准的技能链则以延续权限准备后续能力。两者都保留灵异裁决。需要广播的公共世界事件仍使用 `dispatchEvent`。

### 状态限制的准确含义

`RULE`、`BEHAVIOR` 要求模块满足 `GhostModuleCombatState.available()`；承载失败、沉睡、死机等会使其不可用。

模块通过 `GhostModule.unlockPercent()` 声明能力和规则共用的最低复苏百分比，默认为 5%。例如上限为 200 时，复苏值到 10 即可解锁。融合后各组成读取主实例的同一份进度，分别检查声明方门槛。鬼眼 2% 解锁第一颗眼，12% 才能开域。

鬼寿衣、红白鬼烛、鬼石砖、鬼书、棺材钉和鬼瓷实现 `ImmediateGhostModule`，复苏值达到 0 即可使用。为保证零点时也能分配目标，这些模块的起步强度为 1，且不超过本质强度。不可变的静态方块没有复苏时钟，保留原本的可用状态。

主动和持续调用必须通过复苏门槛。休眠期所有能力均锁定。复苏值非负时，沉睡和裁决死机阻止规则，驭鬼者仍可使用已解锁的主动能力。媒介和压制继续单独判定。

在能力上覆写 `unlocked(GhostRevival revival)` 即可按表达式解锁。使用 `DefinedGhostAbility` 时可以链式调用 `.withUnlock(r -> r.value() >= 12)`。若上限会变化且希望使用百分比，可写 `.withUnlock(r -> r.atPercent(12))`。执行器会在行为推进、结果提交前复核。


这不意味着主动技能无条件成功：媒介、目标资格、能力条件、世界接口支持范围仍然有效。

### 通用鬼域快捷键

能力可通过 `domainShortcut()` 声明可选的 `GhostDomainShortcut` 输入语义；`DefinedGhostAbility` 的第五个构造参数可直接传入该声明，原四参数构造不绑定快捷键。该枚举仅用于选择能力，不定义技能效果，也不要求模块认识玩家宿主。

默认按键为化虹 R、目标换层 Page Up / Page Down、自身换层 ↑ / ↓、鬼域叠加和解除叠加小键盘 ＋ / －。可在按键设置中重绑。输入桥按模块保存顺序选择首个已驾驭、可承载、已开启鬼域且支持该操作的模块。

快捷键与轮盘发送相同的 `GhostAbilityUsePayload`，共用服务端归属检查、媒介和效果执行。界面打开、失焦、死亡或旁观时不触发快捷能力，轮盘中的能力仍保留。

### 私有能力与持续能力

`GhostAbility.isPublicSkill()` 默认返回 `true`。覆盖为 `false` 后，该能力仍能由规则、行为及可信的持续流程调用，但不会显示在技能目录、轮盘和快捷键中。服务端目录校验与 `GhostAbilityExecutor` 同时拒绝直接 `POSSESSION` 调用私有能力，不能只隐藏 UI。

```java
/** 只能由真实语义事件触发，不可单独作为技能。 */
@Override public boolean isPublicSkill() { return false; }
```

私有不等于没有媒介。敲门袭击必须收到 `DoorKnockHeardEvent`；钢琴袭击必须收到真正的音乐中断事件；喊名袭击必须是已听到喊名的当前目标完成回头。不得为私有能力保留自由瞄准的替代目标。

持续能力把运行状态保存到模块 `customData`。公开开始技能写入状态；模块显式声明 `ticksAbilities() == true` 后，`tickAbilities(context)` 才会推进已启动过程；通过 `abilityEventTypes()` 声明类型后，`onAbilityEvent(context, event)` 才接收对应事实。通过 `context.continueAbility(...)` 使用内部 `CONTINUATION` 来源，仍经过媒介、条件、刺激与主动影响裁决。生命周期不是自动规则，不应用来无条件开启能力，网络不能指定该来源。规则死机不会终止玩家已经主动启动且仍满足媒介的能力。

当前对应关系：

| 模块 | 公开技能 | 私有能力 |
| --- | --- | --- |
| 敲门鬼 | 敲门 | 听声后的袭击 |
| 鬼钢琴 | 播放／停止灵异音乐 | 中断袭击 |
| 鬼石砖 | 无 | 摧毁反击 |
| 喊人鬼 | 持续喊名／取消跟踪（空放也取消） | 来源进入目标视野后的袭击 |
| 红／白鬼烛 | 点燃／熄灭 | 持续吸引／屏蔽 |
| 鬼地毯、鬼草丛、鬼雾 | 保留接触袭击、侵蚀等主动能力 | 不因“袭击”名称批量私有化 |

钢琴在自主且未死机、未沉睡时默认播放，已驾驭来源默认不播放；显式播放／停止保存在 `musicPlaying`、`manualMusic`。声源通过统一适配器注册，传播中断继续发布原有语义事实。

喊名启动时固定目标初始水平朝向对应的后方偏移；来源只随目标位置平移，不随转头绕到另一侧。每 100 tick 喊名一次，转动预算逐次为 70°、140°、180°（封顶），每 tick 速度从 6° 逐次增加至 12°。实际转向朝来源位置计算，包含俯仰并避免越过。转动前后立即检查：来源进入前方 120° 视锥且无遮挡才触发私有袭击，不再使用累计 165° 阈值。空放喊名或取消跟踪技能会清空目标和牵引状态，取消不要求追踪媒介。无听力标签阻止强制转头，但目标主动看见来源仍可触发袭击。

鬼烛模块只请求燃烧状态和连续消耗，载体适配器决定代价：可损耗物品扣耐久，普通生命来源（含玩家）永久扣最大生命并显示原版着火状态，模块化厉鬼实体只显示火焰而不支付此项代价。基础速率沿用 0.05／tick（1／秒），附近厉鬼和屏蔽声音可加快消耗；最大生命不足支付且至少保留 1 点时自动熄灭。没有耐久的物品与方块仍使用模块存储燃料。停止燃烧立刻移除环境效果。

### 主动输入

当前轮盘发送 `GhostAbilityUsePayload(moduleId, abilityId)`。服务端重新校验玩家、归属、承载和目录，再构造 `POSSESSION` 上下文，事件为 `null`。能力上下文按能力声明过滤 `GhostInvocationParameters`。无参技能拿不到操作者，数字输入只保留数字。阅读、题字等需要明确交互对象的技能覆写 `needsRecipient()`，声明式能力使用 `.withRecipient()`。交互对象只能作为本次效果的目标，不能假定它是承载模块的宿主。

因此新能力要明确处理：

1. 自动规则的事实目标在哪里？
2. 主动调用怎样取得目标？
3. 输入对象为空、离开范围、跨世界或已死亡时如何失败？
4. 延迟执行时是否仍能通过媒介？

常用主动目标出口为 `world.aimedTarget(range)`、`world.aimedBlock(range)`；当前实现对范围有上限，不能假定任意大数有效。

更复杂的能力可以新增实现 `GhostAbilityParameters` 的参数 record，由可信输入适配器构造。不要把整份宿主对象塞进参数。当前轮盘没有通用多阶段选目标、文本输入或任意参数序列化界面；需要这类操作时必须扩展通用输入流程，不能假装声明了能力就已经支持。

### 外部调用能力的正确方式

以下片段属于宿主/输入适配层，**不放进模块定义**：

```java
var invocation = new GhostAbilityContext(
        host,
        ContactEchoModule.ID,
        ContactEchoModule.ATTACK,
        GhostAbilityContext.Source.POSSESSION,
        null,
        () -> {},
        new GhostTargetParameters(target)
);
boolean success = GhostAbilityExecutor.tryExecuteWithResult(invocation);
```

调用者必须先确认 `host` 携带已注册的模块；构造器会校验模块和能力 ID，不能把异常当作普通校验返回值。

不要直接调用 `ability.result(...)` 或手工推进 `ability.behavior()`，否则会绕过统一媒介、状态和刺激结算。

## 行为、目标和结果的硬性约束

所有模块能力都要实现三个接口；`DefinedGhostAbility` 与鬼域、诅咒的 `GhostComponentProgram.Ability` 都必须接收完整 `GhostAbilityFlow`。旧的只传效果回调构造器、`execute` 与 `executeWithResult` 已移除，没有自动包装旧效果的兜底。

- 没有前摇：显式返回 `GhostAbilityBehavior.instant()`。
- 没有匹配目标：显式返回 `List.of()`，本次不提交任何结果。
- 只修改自身开关、配置：显式返回 `List.of(GhostAbilityFlow.LOCAL)`；此标记不参与外部目标顶替。不得用它隐藏对世界对象的影响。
- 没有结果：显式提供 `(context, target, strength) -> false`。

`GhostEffectTarget` 是不透明的存在接口。使用其 `attack`、`affect`、`hurt`、`addCurse`、`travel` 等能力提交效果，不强转实体、方块或物品。物理目标如何执行由适配层负责；结果不得绕回 `world.aimedTarget(...)`、事件原目标或缓存原目标。

`GhostAbilityActions` 只调度未完成的会话。`occupiesBody()` 声明排他占用；`advance` 返回 `RUNNING` 时继续，`READY` 后才查询目标，`CANCELLED` 取消。外部通过会话 `Progress.interrupt(true/false)` 暂停或恢复；干扰期间不查询目标、不交结果、不重复收取结算代价。`interrupted` 只在进入干扰时调用，持续姿态用 `maintain`。`finish` 在成功、取消、失效和异常时都会调用。卸载、死亡、媒介失效或服务器停止会取消未完成行为。

目标路由以服务器范围与目标身份索引订阅，不遍历所有模块。一次范围能力的每个目标分别产生 `AbilityAffectEvent`；`redirect` 只能分配该目标尚未分配的强度。替代对象不在同次路由递归顶替，避免保护者互相循环。鬼瓷声明自己的保护规则和替代能力，框架没有鬼瓷类型分支。力量在结果实际抵达时扣除：剩余 30 对来袭 100 顶替 30，原目标保留 70；力量耗尽后由载体适配层移除模块并处理破碎。

鬼域、诅咒的程序能力同样传入三段定义，组件身份和生命周期由 `GhostComponentContext` 提供。纯计时、状态维护使用显式本地目标；实际影响外部存在的能力必须声明外部目标。不要另建一套延时任务来规避身体占用和清理。

### 鬼域依附能力

普通能力默认用 `effectiveIntensity()`。需要跟随在场鬼域的能力使用 `DefinedGhostAbility.boundToDomain()`，或在 `GhostAbility` 实现中让 `domainBound()` 返回 `true`。执行器检查鬼域是否存在，默认结果强度来自 `world().domain().activeStrength()`。

例如鬼画的 `capture` 使用当前鬼域强度。目标的[变革抗性](adjudication-combat.md#变革型影响)由框架判断，技能不需要知道目标是什么宿主。

### 本质强度、实际强度和技能预计强度

- `GhostModuleContext.intensity()` 读取实例保存的强度基数。多部分形态的本质合计见 `entry.essence()`。
- `effectiveIntensity()` 读取配平后可用于普通能力的强度。多部分形态先计入在场叠加和剩余部分，再按可用比例缩放。详见[强度算例](revival-balance.md)。

- `GhostAbility.strengthEstimate()` 默认无声明。需要抵抗普通完全压制的技能可以返回共享的 `GhostStrengthEstimate`，也可以使用 `DefinedGhostAbility.withStrengthEstimate(...)`。框架按主实例和组成各自的本质强度、实际强度及共享复苏进度缓存上一次公式结果。公式仅依赖这些输入，不引用宿主或世界。

通用鬼域技能通过模块的 `domainEstimate(shortcut)` 逐项指定。鬼眼为开关、叠加、解除叠加和点眼声明预计强度。以组成实际强度 `componentActual()` 为基数，只计算当前可开层数。鬼眼单眼基数 100 且没有配平支出时，复苏 12% 可开六层，预计强度为 2,916。复苏 99% 可开十层，预计强度为 1,948,617。该值只用于判定技能能否抵抗压力，普通技能、规则、行动、入睡与伤害结算仍按原本条件执行。F4 会同时显示模块数值和各技能的预计强度及压制许可。

### 压制与正在运行的行为

已声明预计强度的技能在已知普通压制强度不超过预计值时仍可发动和维持。超过预计值或遇到无解压制时，仍按下述规则处理。

完全压制及无解压制会暂停已经开始的能力行为，保留进度和身体占用；期间不查询目标、不提交结果、不重复支付启动代价。解除压制后重检状态和媒介再继续。压制与其他干扰分别记录，解除一种不会清除另一种。新能力仍须通过原有压制许可检查；驭鬼者主动渠道的体内压制豁免保持不变。模块移除、死亡、卸载等生命周期失效仍会取消行为，不能因压制而永久保留失效会话。鬼域、诅咒及刻字会话也接入同一暂停机制。
