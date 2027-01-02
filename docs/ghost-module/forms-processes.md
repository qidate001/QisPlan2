# 形态、存在与过程介入

[返回开发指南目录](../ghost-module-development.md)

## 统一组织

一个 Module 是一只完整厉鬼。推荐把完整定义拆为同目录的 xxxModule.java、xxxModuleCurse.java、xxxModuleDomain.java；同一模块有多个诅咒时可加语义后缀，如 GhostDivinationSlipModuleRevivalCurse。也允许合并到一个文件，不另设独立注册表。

模块、诅咒与鬼域都有规则、能力（含媒介）与 form()。组件类实现不同接口，因为鬼域还有空间几何，诅咒还有独立实例寿命；三者共享形态模型。

## GhostForm 的形态声明

- visual：图标、可察觉性、鬼域效果列表。效果仍由注册的客户端适配器执行，模块不导入客户端类。
- appearances：锚点、闭合模型、激活模型、状态键。宿主将 forehead 等通用锚点映射到自己的骨骼；embedded 表示独立附着外观，不等于身体驾驭。
- representation：表现形态 ID，例如 qisplan2:text。它表示灵异过程的表现形式，**不是能力释放媒介 GhostMedium**。
- existence：独立/替换承载、侵蚀、是否源头、非源头的初始力量。
- parts：同质部分的数量、苏醒条件及是否参与鬼域叠加，默认 `GhostParts.SINGLE`。

- `shape` 声明默认主体模型、激活模型、部件、挂点、材质和传播区域。缺省时使用通用黑色人形。
- `physical` 声明结构、持用方式、耐久和穿戴材质。
- `interactions` 声明可执行动作、输入条件及动作结果。使用 `withInteractions` 设置。

### 模块如何声明身体

鬼钢琴的 `GhostPhysicalForm.structure(GhostPhysicalForm.Structure.KEYBOARD)` 选用横向双格结构。鬼瓷的 `structure(Structure.STATUE)` 选用竖向雕像，认证动作另用 `ON_LIVING` 声明点选目标。适配器负责把结构落实成碰撞、占格及原版交互。服装、刀剑和烛芯等持用参数也在各自的模块内声明。`defaultBodyEntry()` 提供创建预设时的初始内容，例如鬼画默认生成通往人间都市的衍生画幅。

### 形态互动

手持使用、点击实体、点击方块共用 `GhostFormInteractions`。先保留原有驾驭、拔出等操作，再根据发起物与命中对象的声明收集可用动作。仅有一项直接执行，多项弹出选择菜单，Esc 取消。例如持棺材钉对已解锁刻字的鬼墓碑右键可以选刻字或钉入。选项按服务端会话序号提交，15 秒后失效，换手、换目标、距离过远或重复提交也会被拒绝。形态命令 `form get` 可查看定义的动作。

```java
GhostForm.DEFAULT.withInteractions(
    GhostInteraction.ability("insert", GhostInteraction.Trigger.ON_HOST, EMBED)
)
```

| 入口 | 使用条件 |
|---|---|
| `USE` | 使用手中物品或操作被点击的身体 |
| `ON_LIVING` | 发起物对一个生物使用 |
| `ON_HOST` | 发起物对可接触的模块宿主使用 |
| `WITH_STYLUS` | 被操作的身体要求主手有刻写工具 |

`ability` 通过统一执行器调用技能，支持私有技能。`DOMAIN` 使用根实例的鬼域开关。`IGNITION` 只改变选中模块的点燃状态。`PHYSICAL` 由当前外壳落实机械动作。`signal` 发出动作产生的业务事实，例如鬼签抽签。规则可以订阅抽签或门已开合等事实。禁止把原始右键包装为规则事件。借用模型不会获得提供者的技能。动作名需提供 `action.qisplan2.<name>` 语言键。

附着的种类、存储和压制范围见[独立附着来源与持续压制](adjudication-combat.md#独立附着来源与持续压制)。

### 自动生成物理预设

例如已有模型 `SHAPE` 需要一具可以按横向双格放置的身体，模块直接声明所需结构。

```java
private static final GhostForm FORM = GhostForm.DEFAULT
        .withShape(SHAPE)
        .withPhysical(GhostPhysicalForm.structure(GhostPhysicalForm.Structure.KEYBOARD));

@Override public GhostForm form() { return FORM; }
```

| 形态声明 | 注册效果 |
|---|---|
| 省略 `withPhysical` | 仅使用已有形态表现，不额外生成物品或方块预设 |
| `withPhysical(GhostPhysicalForm.PLAIN)` | 普通物品预设，进入厉鬼创造栏 |
| `withPhysical(GhostPhysicalForm.structure(...))` | 生成物品和可放置外壳，自动加入方块 `shell` 属性 |
| 在物理声明上调用 `separateListing()` | 生成预设，留给专属目录列出变体，例如鬼画画册 |

在 `GhostModuleRegistry.bootstrap()` 中按常规注册模块。框架在初始化宿主前按模块 ID 收集声明，同一目录负责默认物品、创造栏、物品模型谓词和方块状态。原版方块构造后状态集合固定，新增物理形态须重启，资源包重载只更新展示资源。沿用现有结构或持用方式只需声明参数。全新的碰撞、放置或交互机制需要提供对应适配器。

`GhostPreset.require(id)` 要求存在物理预设，`forBody(id)` 允许没有物理形态的实体回退到通用空壳。已有外壳继续用 `ghost_piano` 等短名称保存。扩展命名空间和带特殊字符的路径由框架编码为合法状态值，模型和语言键仍按原始模块 ID 查找。

[形态命令](commands.md#形态编辑)把实例覆盖存入框架私有字段 `qisplan2:form`。渲染快照使用所选模型的部件、变体和挂点，材质竞争仍取原实例的实际强度。换壳只替换物理组件，不调用预设初始内容工厂。原模块继续提供规则、技能、点选目标、复苏、力量和存在方式。模块读写业务数据时框架隔离并保留形态字段。

鬼眼在身体内在承载时投影额头外观，domainOpen 切换睁闭模型。仅持有带鬼眼模块的物品不会让携带者额头长眼睛。原版人形跟随头部骨骼；非人形/Geo 模型当前提供保守的头部位置回退，可由宿主扩展更精确的骨骼定位。

## 同质部分与融合组成

鬼眼的十只眼睛属于同一个定义，在 `GhostEyeModule.form()` 返回的形态中声明 `.withParts(new GhostParts(10, GhostEyeModule::eyes, true))`。第二个参数根据复苏进度计算苏醒数量，第三个参数允许实际在场的鬼域层数占用这些部分。每只眼睛共用模块的存档、规则和复苏值。

鬼眼融合鬼火时，鬼火属于另一份定义，可以拥有自己的强度基数和业务数据。只有鬼眼的单体强度参与眼睛叠加。详见[鬼眼算例](revival-balance.md#鬼眼怎样叠加强度)与[平铺融合](composition.md)。

## 有限力量

GhostExistence.SOURCE 表示源头，力量不写入数值无穷大。finite(1000) 表示非源头，实例剩余力量保存于 customData.spiritualPower，旧存档无该字段时按初值解释。当前鬼石砖、鬼草丛、红白鬼烛、鬼瓷为非源头。

**宿主可变性优先。** 不可变静态方块仍使用不可变定义，不创建逐坐标力量数据。模块转入可变宿主后才扣除力量。模块代码通过 remainingPower()/spendPower() 使用预算，不能据此判断自己是玩家还是物品。

普通能力成功后默认扣 1；ModuleTickEvent 延续调用默认扣 0.05，即每秒 1。能力可覆写 powerCost(context)。失败不扣除，预算不足不执行；耗尽通过宿主移除模块。复苏刺激与力量消耗是独立机制。

普通 add/import 不融合。显式驾驭接受同种非源头时才调用 GhostPower.assimilate：500 + 300 = 800，只合并力量，保留原实例强度、复苏和独有状态。源头不参与融合。

## 过程介入与语义事件

GhostProcess 是正在执行的过程上下文，不是语义事件。模块通过 processInterceptors() 声明参与的 Stage、目标 UUID 与拦截回调。运行时用服务器、目标与阶段索引查询，不向世界中全部模块广播。

当前接入袭击、压制、诅咒施加、已有诅咒运行、刻字、鬼域作用/边界和诅咒复苏增幅。回调只能削减 remaining，并可改变文字结果。原有灵异裁决、媒介与压制许可继续生效，不应把拦截器作为绕过这些检查的手动调用入口。

订阅由已有宿主生命周期续期；改认证时旧目标立即因目标复核失效，移除、卸载或停止刷新后不继续保护。关闭世界会清理索引。回调有重入保护，避免保护查询再次调用自身。

## 鬼瓷

模块只认证一个 UUID，新认证覆盖旧认证。瓷像空手右键认证使用者；物品右键生物认证目标，普通使用认证自己。认证、剩余力量与镜像铭文保存在模块中，物品放置和拆下保持完整快照。

保护按实际抵挡量消耗。持续压制、鬼域及诅咒运行按一秒窗口计算，同一阶段重复查询不重复扣款，压力升高只补扣增量。无解压制是布尔限制，暂按每秒 1 点保护代价处理。力量不足时只抵挡可支付部分，耗尽后模块消失。

文字拦截时框架允许改变文字。鬼瓷自己的声明将“齐”改为“齊”，并把文字写入自身铭文；此处只是该模块的文字变形示例，不是完整繁简字库。刻写受阻时暂停推进，保护耗尽后继续。已有诅咒在保护成立期间沉寂，保留原寿命与数据。

## 宿主文字呈现

GhostTextSurface 提供文字、空间锚点和 Layout。GhostTextBlockRenderer 统一绘制；墓碑在注册时传入原有特殊排版，瓷像使用默认居中排版。模块只声明 TEXT，不导入墓碑方块、客户端字体或渲染器。

创建有空间来源的文字诅咒时，由 CurseType.createAt 构造来源快照；通用 GhostInscriptionSystem 不知道具体诅咒来源类。CurseSource.matchesAnchor 用于替换旧铭文时清理该来源的旧诅咒。

## 同一厉鬼的源头与衍生实例

固定有限厉鬼仍用 `finite(1000)`。同时拥有源头和衍生形态的厉鬼只注册一个 ID，在形态的存在声明上调用
`withDerivatives(new GhostExistence.Derivatives(WORLD, 10, 1000, choices))`。
这里的参数依次为实例绑定字段、衍生初始强度、初始力量和可驾驭编号的查询函数。

以 `GhostPaintingModule` 为例，源头和衍生都使用 `qisplan2:ghost_painting`。
源头没有 `PaintingWorld` 字段。衍生把稳定的世界编号写入这个字段，改名不影响绑定。
即便编号是 `core`，持有的仍是通行凭证。通行凭证不进入可驾驭的编号目录。

- 通过 `form().existence().isSource(entry)` 判断实例，通过 `GhostPower.remaining(entry)` 读取剩余力量。
- `getAbilities(entry)`、`domainDefinition(entry)` 和 `GhostDirectory.actions(entry)` 按实例提供可用内容。无参声明用于加载完整定义与视觉资源。
- 驾驭时，源头可覆盖同 ID 的衍生，衍生之间不会叠加力量。旧编号通过 `GhostModuleRegistry.migrateFrom` 在读档时转换，避免重复注册。

### 鬼画的绑定与穿行

源头可以管理所有画中世界并展开鬼域。衍生鬼画继承分裂时的复苏度，只能管理绑定世界，仍可收取其他画框。`现实入画` 是源头的[鬼域依附能力](abilities-media.md#鬼域依附能力)。

“穿行鬼画”按使用者所在分区判断方向，交互画框则按画框所在分区判断。在 A 世界的 A 画通往外面，其他地方的 A 画通往 A。多个画框可以指向同一世界，回程优先定位原画框，画框已被收走时使用原坐标。预设名称使用 `painting.qisplan2.core` 和 `painting.qisplan2.city` 等语言键，自定义名称按玩家输入显示。
