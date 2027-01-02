# 宿主适配与共享身体效果

[返回开发指南目录](../ghost-module-development.md)

## 让不同宿主携带模块

注册定义并不等于世界里已经出现了这只鬼。还需要安装实例或配置默认实例。

### 玩家与调试命令

参阅[命令速查](commands.md)选择宿主和目标。`info` 省略模块时显示全部，指定模块时只列该模块及其对抗关系。多目标时补全取并集。注册示例模块后可以这样验证。

```mcfunction
/qisplan2 module player add qisplan2:contact_echo
/qisplan2 module player info @s qisplan2:contact_echo
/qisplan2 module player remove qisplan2:contact_echo
```

### 身体、寄居与容器

`GhostModuleHost.hostKind()` 描述宿主与模块的关系。`control()` 返回此刻实际施加身体输入的主模块与控制权重。改变主导者不会改变宿主归属。

| 关系 | 物理实例 | 身体行动 |
| --- | --- | --- |
| `BODY` | `ModularGhostItem`、`ModularGhostBlock` 的主格、`ModularGhostEntity` | 实际强度最高的根实例主导，同强度时先装入者优先，空身体没有主导者 |
| `PLAYER` | 玩家 | 默认玩家主导，90% 起可以争夺输入，95% 起实际操作时完全接管，动作结束归还玩家 |
| `CONTAINER` | 灵异白板剑、普通物品、静态方块等 | 保留承载和能力，不能把容器或携带者当作自己的身体换形 |

主导比较使用 `GhostHostProperties.actualStrength`，融合组成的贡献计入所属根实例。组成按根实例共享身体行动权。沉睡、死机、压制和技能解锁仍单独检查。其他模块仍可监听事件、开域和执行无需身体动作的规则。形态树负责显示主体，主导者改变时无需切换模型或重建实体。

普通攻击不能损伤厉鬼实体。物品身体免受普通耐久损伤、火焰和爆炸，掉落时延长存活时间。方块身体免疫生存挖掘、爆炸和普通生物破坏。创造操作、调试命令和灵异效果仍有各自的处理路径。玩家生命和白板剑耐久保留原有机制。

### 换形与挂墙

模块通过 `GhostActor` 等端口发出行动意图，适配层决定如何执行。主导者要求方块或掉落物移动时，框架尝试在附近生成一个携带全部实例的实体。手持物品不会驱动持有者的身体。

`GhostBodies.convert(source, target, destination, facing)` 只在服务端主线程接收真实的模块化身体。物品可来自主副手或地面，方块从主格读取。先验证空间、世界边界、支撑和副格，目标生成成功并核对原始数据后才移除来源。实体的外来附着物单独掉落。转换会清理原来运行中的鬼域，新的身体按自己的暴露条件继续同步。

`GhostBodyStack` 保存去掉模块的物品组件，收回时写回当前实例，包括显式空列表。无原物品时按主导者寻找同名预设，缺少方块外壳时使用通用单格方块。转换保留模块列表、融合数据、复苏、死机、沉睡、专属数据和随身物品组件。新实体有新的实体编号与 UUID，导航和正在执行的动作不会迁移。

所有厉鬼实体共用 `ModularGhostEntity`。`GhostWallMount` 描述挂墙方向、画幅和碰撞范围，外壳处理出口登记与移除。旧 `qisplan2:ghost_painting` 注册名映射到通用实体，旧挂画存档由 `LegacyGhostHosts` 读取。正常挂墙通过物品交互完成，调试命令转成实体时生成自由形态。

[身体命令与示例](commands.md#身体换形)。运行 `gradlew.bat runGameTestServer -PbodyTests --offline` 可在 `build/body-gametest` 验证六向换形、双格回退、移动意图、控制台命令和挂画读档。

### 动态物品与方块

动态宿主共用以下注册名。鬼地毯、鬼石砖等静态方块继续使用各自的注册和 `StaticBlockModuleHost`。

| 对象 | 注册名 | 数据位置 |
| --- | --- | --- |
| 物品 | `qisplan2:modular_ghost_item` | `qisplan2:ghost_shell` 保存外壳键，`qisplan2:ghost_modules` 保存当前实例 |
| 方块 | `qisplan2:modular_ghost_block` | `shell` 和朝向、主副格、开关等方块状态 |
| 方块实体 | `qisplan2:modular_ghost_block` | 主格的 `QisPlan2GhostModules` 保存当前实例 |

`GhostPreset` 是从模块形态声明生成的只读目录。创造栏、身体转换、方块状态和模型加载使用同一批预设。取走或装入模块不会改变外壳的槽位、碰撞或占地。旧注册名只供兼容读取。

```java
var preset = GhostPreset.require(ResourceLocation.parse("qisplan2:ghost_door"));
var door = preset.stack();              // 由模块提供初始内容
var emptyDoor = preset.stack(List.of()); // 保留门的物理结构
var sword = new ItemStack(ModItems.GHOST_BLANK_SWORD.get());
GhostItemData.addModule(sword, ContactEchoModule.ID, 10);
```

在创造栏选择预设即可取得完整初始数据。直接 `/give @s qisplan2:modular_ghost_item` 得到空白物品。只写 `ghost_shell` 不会装入模块或自动补齐工具属性。单格结构可以用 `/setblock ~ ~ ~ qisplan2:modular_ghost_block[shell=ghost_stove]` 创建，多格结构应通过放置物品建立主副格。

#### 扩展边界

- 在模块的 `form()` 中[声明物理形态](forms-processes.md#自动生成物理预设)，再按常规注册模块。使用现有结构和交互时，不需要编辑 `GhostPreset`、通用宿主、方块状态属性或创造栏清单。
- 按模块 ID 提供语言键和模型资源。可放置外壳在 `blockstates/modules/<模块路径>/body.json` 定义状态映射和挂点变换，见[外壳模型配置](composition.md#外壳模型配置)。
- `ItemShell` 提供工具属性、穿戴和挂画等物理交互。`BlockShell` 提供空间、碰撞、放置、邻居更新与交互。共享策略不保存某个世界坐标的状态，`bind` 为每个主格单独创建回调。
- 物理交互返回 `PASS` 时，宿主继续派发通用使用事件。鬼灶通过订阅 `GhostUseEvent` 打开工作台。门的铰链外壳负责开合与红石，向规则发布 `DoorChangedEvent`。模块通过 `GhostPhysicalFacts` 获取环境事实。
- 物品放置、主格掉落和中键复制传递当前模块列表，显式空列表仍为空。方块只在初次创建或旧数据缺少模块字段时应用默认内容。
- 固定门路由通过 `BlockShell.DoorLink` 暴露编号和目标。穿戴材质由 `ItemShell.wornTexture()` 声明。特殊主体由 `GhostShapeRendering.registerBody` 注册，绘制时只接收形态计划和 `BodyPose`，无需取得实体对象。
- 允许在定义注册、创造栏预设、专属外壳、业务服务和旧档迁移处识别具体内容。通用身体、主导权仲裁、换形、目标查询和共享渲染层不应新增按模块编号选择行为的分支。

#### 模块可见数据

`GhostModuleContext.getData()`、`getCustomData()` 与 `GhostActor.customData()` 只提供当前实例的可见数据。组成列表、子模块记录、旧树、合并标志、鬼域几何提供者以及玩家私有记录由框架保管。写回时会保留最新私有值，即使模块提交了同名键也不会覆盖。管理命令与存档仍读取完整数据。继承技能只对外提供组成编号，不返回可取得父宿主的组成视图。

模块通过 `soundIntent` 声明静音、自动或显式播放。是否允许自动播放由声音管理器判断，模块无需接收玩家或其他载体的控制标志。

`GhostActor` 只查询动作所需的事实，例如光照、碰撞、敲门历史和候选目标。`findTarget`、`livingTargets` 和 `nearbyPlayers` 先排除来源，再向模块提供候选。主动交互的使用者、受击者、读者等仍是明确的业务对象，可能恰好也是玩家本人。不得通过这些对象反查承载关系。这是代码依赖边界，无法防御刻意利用原版世界 API 或反射绕过接口的第三方 Java 代码。

#### 旧数据

`LegacyGhostHosts` 在读取常规物品栈、区块调色板和结构方块状态时识别旧名。保留物品组件差量及删除标记，钢琴右格和墓碑上格转成统一副格。旧外壳 `ghost_blank_sword` 会转回独立物品 `qisplan2:ghost_blank_sword`，保留已装入的模块。没有批量改写旧存档。旧版第三方数据、直接解码的自定义内容与历史私有字段不保证完整恢复。棺材钉镐子及其两份配方已经移除，棺材钉预设仍可使用和刻字。

给现有物品安装模块可用：

```text
/qisplan2 module item add qisplan2:contact_echo
/qisplan2 module item info
/qisplan2 module item remove qisplan2:contact_echo
```

给物品添加实例与采集物理事实是两件事。普通右键物品入口发出的是 `GhostUseEvent`，不会自动变成接触规则；示例需要现有接触采集入口或为该物品补齐对应事实采集。

### 可变方块宿主的自主开域

`ModularGhostBlockEntity` 可以自主开域。数据所在的方块实体在服务端派发 `ModuleTickEvent`，由 `GhostAutomaticDomainRule` 每 20 tick 检查一次。方块交互规则可以提前返回，但不能跳过整个宿主的周期事件。

例如关着的鬼门承载鬼眼时，鬼眼达到 12% 复苏、未沉睡或死机、规则获准且环境暴露，在没有对抗时会在下一次检查开出一层，此后每秒叠加一层，直到当前上限六层。多方块结构只由实际存储模块的部分驱动，鬼门由下半部驱动。玩家驾驭后默认沉睡，仍能手动开域。手持物品上的清醒模块也可自主开域，不能借用携带者的身体寻路。

### 静态方块宿主

`StaticBlockModuleHost` 适合模块配置固定、无需逐方块保存实例状态的方块：

```java
new StaticBlockModuleHost(ContactEchoModule.ID, 10);
```

宿主适配或方块接触采集代码在服务端确认接触后分发：

```java
GhostModuleRuntime.dispatch(host, TouchEvent.sample(target, beginning));
```

`host / target / beginning` 由采集层取得。`beginning` 必须来自真实的进入/离开检测，不能每 tick 一律传 `true`，否则“开始接触”规则会每 tick 重复触发。

静态宿主没有实体形体，也不一定保存自身世界坐标。能力不能为了工作而强制向它索取实体来源。本例使用可信接触事件里的目标，并把实际袭击交给世界接口。

### 模块决定实体外观

独立厉鬼统一使用 `qisplan2:modular_ghost`。通过 `GhostForm.withShape` 声明[外观、插槽与部件](composition.md#形态组合)，运行时增删或融合模块无需替换实体。未声明专用外观时使用黑色人形。挂墙鬼画通过安装姿态固定外形。

创造栏通过通用蛋的 `ENTITY_DATA` 安装初始模块。旧敲门鬼、喊人鬼实体 ID 通过注册别名读取，保留存档中的模块列表。两个旧物品 ID 作为兼容入口保留，生成通用实体，在创造栏不重复显示。新生成实体使用通用基础属性。

`ModularGhostEntity` 同步外观快照并按当前骨架注册控制器。GeckoLib 模型共用 `animation.ghost.idle`、`move`、`hurt`、`attack`（均加 `animation.ghost.` 前缀），额外动作由模型声明单次、保持或循环。世界适配器只发动作请求，未声明的动作不播放，也不影响技能执行。原版生物和玩家的附着展示仍走 `GhostForm.Appearance`。

### 宿主朝向接口

模块通过 `world().facePosition(Vec3)` 面向世界坐标，或通过 `world().faceDirection(Vec3)` 面向世界方向向量，不自行判断宿主类型。零向量、非有限数值或缺少有效世界时返回 false。

适配层解释具体操作：实体设置身体、头部和俯仰朝向，玩家同时同步视角；物品忽略操作，不转动携带者；方块有 `FACING` 时支持六方向，有 `HORIZONTAL_FACING` 时只使用水平分量，否则不操作。该接口只转向，不移动位置。喊名与敲门的世界操作已经在适配层调用它，其他能力可按需要直接调用。

## 完整模块与宿主的职责边界

`*Module.java` 是一只厉鬼的唯一声明入口：规则、能力（含媒介）、形态、鬼域、诅咒、行为工厂和身体效果都从这里声明。复杂逻辑可以拆成同目录的辅助类；不能再到宿主包增加 `CallingGhostEntityBinding` 一类的第二份厉鬼定义，也不能维护按具体厉鬼 ID 分支的行为枚举。

### 身体效果与共享属性

`bodyEffects(context)` 返回 `GhostBodyEffects`，声明移动速度加值和短时药水效果。夜游鬼的明暗速度、失明和夜视已经使用这个入口；不再存在玩家版和厉鬼实体版两套公式。

`GhostHostProperties` 根据宿主实际组成和已承载模块计算侵蚀、普通伤害减免、生命上限加成及有效强度。可变模块统一按复苏进度发挥，不可变静态方块保留本质强度。`GhostHostBodyHandler` 只把身体自身承载的通用生命上限和减伤应用到该身体。`GhostLivingHosts` 区分 `INTRINSIC` 与 `CARRIED_ITEM`；手持或穿戴物品仍是独立宿主，其侵蚀和通用属性不会转移给携带者。装备通过媒介提供的显式能力效果（例如寿衣抵挡）仍照常执行；没有生命属性的载体不会被强行添加生命值。界面同样读取这个计算入口。

### 安装、生命周期与数据

玩家是 `PlayerGhostModuleHost`，通过宿主的 `possess(entry)` 接受完整实例，通过 `release(id)` 释放模块。原 `PossessionHandler` 已移除。`PlayerGhostData` 仅负责玩家附件持久化及旧界面/快照 DTO 的转换，不定义厉鬼玩法。

受控关系由 `controlsIntrinsicModules()` 声明，并非检查宿主是不是玩家。复苏达到上限由 `GhostModuleRuntime` 统一判断，再调用 `onControlLost(module)`；宿主落实其物理释放结果。模块不自行决定玩家死亡、实体删除或物品掉落。

`GhostModuleDataModifier.setSleeping` 只写手动开关。死亡释放直接导入原实例状态，不再根据复苏比例附加沉睡。`GhostModuleOperations` 管理复苏缓冲。缓冲存于 `customData.revivalReserve`（0..100 百分比），`GhostModuleContext.addRevival` 统一抵扣。旧 `qisplan2:player.shallowStun` 随模块数据读取迁移，不丢失其他独有字段，也不意味着新增一种死机状态。


## 多部分方块宿主的数据定位

多格宿主由方块实现 GhostBlockDataLocator，使用 ghostDataPosition 声明真实数据位置；无效结构返回 null。鬼门、鬼瓷和墓碑的上半部指向匹配的下半部，钢琴的右格指向左格。模块无需识别上下半部。

调用方统一使用 GhostBlockHosts.dataPosition、blockEntity 或 find 查询实际位置、方块实体或模块宿主。入口支持间接定位，拒绝循环、无效结构和未加载区块，不主动加载区块。交互、命令、驾驭与刻字均应走此入口；只有数据部分保存与运行模块。

## 调试休眠和复苏

管理员可用 `/qisplan2 module player property qisplan2:ghost_eye revival -5` 让自己的鬼眼休眠约 5 秒。改成 12 可测试六颗眼和开域，改成 99 可测试第十颗眼。命令直接写入点数，超过上限会封顶，受控实例达到上限可能触发失控。

空手右键沉睡或死机的独立厉鬼、方块可直接驾驭。手持同状态的灵异物品时可右键驾驭。直接驾驭仍检查承载部位、容量、来源和距离，保留原复苏值，接手时关闭原鬼域并设为沉睡。达到 80% 后按[复苏阶段](revival-balance.md#驾驭规则和身体控制)恢复自主规则。
