# 主模块与平铺融合

一个融合结果是一只完整厉鬼，只有主模块是实例。被吸收的模块成为它的组成声明，不是子实例，更不是可以继续嵌套的树。

```text
主模块 A：合计基数、复苏、死机、沉睡、力量余额与 customData
├─ 主声明 A
├─ 组成声明 B
└─ 组成声明 C
```

B 已融合 C 后，再把 B 融入 A，得到 A 的组成清单 `[B, C]`。不保存 B→C 关系，不保存 B/C 的实例 UUID、独立生命周期或可拆回快照。

## 保存与迁移

`GhostModuleComponents` 在主模块 `customData` 的框架保留键 `qisplan2:components` 中保存定义 ID 字符串列表。另用 `qisplan2:component_data` 按定义 ID 平铺保存各自的强度、业务数据和鬼域参数。类型去重，主定义不会再次进入清单；最多允许 32 种附加组成。

融合时只执行一次 `主实例基数 += 被吸收实例的保存基数`，然后移除被吸收的顶层实例。重复吸收同种组成会增加本次强度，但不会重复注册规则、技能或任务。写入失败会回滚主数据。

旧 `qisplan2:children` 树在 `GhostModuleData.Entry` 构造边界自动迁移：展平定义并清除旧树。旧主实例强度保持原值，不重新累计历史 contribution；主复苏、死机、沉睡、力量及鬼域配置是唯一权威。旧树中仍存在的组成强度和业务数据按定义保留。只有 ID 的旧存档无法复原丢失的数值，缺失组成使用声明默认值。

组成没有独立原实例，因此移除了 `detach` 命令。旧 UUID 路径技能槽需在面板重新选择新定义入口；新入口按定义 ID 稳定寻址，不会因融合顺序改变。

## 规则、能力与数据

规则、能力、形态、鬼域与诅咒声明继续按类型组合，不需要组合配方。语义事件仍使用订阅索引，不向无关声明广播。

`GhostCompositionView` 只是框架选择某份声明的执行视图：

- 无序列化器、无独立 NBT、无实例 UUID，不允许嵌套视图。
- 各组成单独读写强度和业务数据，复苏、死机、沉睡由主实例管理；有效强度、复苏上限、力量余额与源头性质也按主定义计算。
- 同一主实例的组成共享裁决来源与压制许可，不再单独推进通用状态。
- 主模块耗尽或移除后，所有声明停止工作；旧视图无法重建来源。
- 规则阶段仍可按规则 ID、目标 ID 保存在主数据中，这些是同一只厉鬼的行为进度，不是另一个厉鬼实例。

主声明保留自身能力，`InheritedGhostAbility` 把组成声明中的能力接入同一目录：

```text
技能入口 → 组成能力声明 → 媒介 → 行为（共享身体）→ 目标 → 结果 → 主模块结算
```

能力公开属性不变，私有能力不会因融合变成公共技能。模块只使用 `world()`、`environment()`、`targetState()` 等端口，不能辨别宿主或主动读取组合结构。新增模块业务字段应使用稳定且不冲突的键名；不同组成的同名字段相互隔离。

## 鬼域与形态

整个融合结果共享一个鬼域空间。各声明的能力、曝光周期与视觉继续参与，空间开关共用，组成各自按强度计算等级。各能力可以拥有不同的持续关系句柄以正确撤销效果，但句柄不是厉鬼实例身份。

不能直接相加的声明按以下策略处理：

- 共享空间的几何、分层与默认配置：取最多可覆盖层数的鬼域声明；组成自己的接触、看见、规则和能力按各自有效层运行。
- 面板画布与同键通用按钮：最多可覆盖层数的鬼域优先，其他技能目录合并。
- 颜色及大气效果：继续使用大气声明合成和批量渲染，不恢复逐组件后处理。
- 诅咒由能力创建，已有诅咒仍有自身持续运行状态；融合本身不会自动施加所有诅咒。

## 形态组合

`GhostForm.withShape` 为模块声明默认外观。`GhostShapePlan` 将当前模块及平铺组成投影为一套主体与骨骼部件。能力执行与视觉匹配彼此独立，缺少插槽不会阻止技能执行。模块不得查询对方的 ID、宿主或客户端渲染器。

1. `Body` 声明资源、渲染器、优先级、可用插槽和动作。默认黑色人形优先级 0，独立火焰 50，衣物承载人形 55，小件 60，专用皮肤人形 75，画框 79，静态基岩模型与大型烘焙结构 80，动作骨架 100。优先级相同时保留先遇到的主体，每个主声明先于自己的组成，组成按 ID 排序。`stateKey` 为真时可以提供替代主体 `activeBody`。
2. `Socket` 声明接受的语义、骨骼名、位置和尺寸。Geo 坐标使用骨骼静止时的模型像素，Blockbench 导出坐标的 X 轴取反。原版人形按部位局部坐标定位。自定义语义使用独立的资源 ID。
3. `Part` 声明自己提供的语义、表现适配器、常态和激活资源、颜色及数量。按匹配顺序消耗空闲插槽，每个插槽只接收一个部件，最终按骨架声明顺序绘制。`onlyWhenMounted` 避免本体重复生成自身。无可用位置的额外部件暂不显示。
4. `perAwake` 跟随复苏部分数，尚未解锁时保留一个初始外观。`selection` 可以用自身的选择值、已复苏数量、激活状态和共享层数指定前 32 个部件的开闭。鬼眼和面板共用逐眼开闭算法。独立鬼火和骨骼上的火舌均为全亮广告牌，不写入世界光照。
5. 实体只同步有专用外观的声明 ID、复苏部分数、开关、选择位图以及可选的变体资源标识。客户端使用本地资源生成表现，部件变化不会重建同一骨架的动画控制器。渲染不写回模块数据。

### 模块资源路径

资源根目录是 `src/main/resources/assets/qisplan2/`。先按 Minecraft 或 GeckoLib 的加载入口区分资源类型，再按 `modules/<模块 ID 的路径部分>/<用途>` 归档。每个模块的同一外观在不同目录使用相同的相对路径。物品、方块和实体共用这一套资源。没有专属外观的模块沿用 `textures/modules/_shared/humanoid.png`。

| 用途 | 示例 |
| --- | --- |
| 基岩几何、贴图和动画 | `geo/modules/knocking_ghost/body.geo.json`、`textures/modules/knocking_ghost/body.png`、`animations/modules/knocking_ghost/body.animation.json` |
| 形态开合 | `geo/modules/ghost_umbrella/open.geo.json` 和 `closed.geo.json`，对应 `textures/modules/ghost_umbrella/` 下的同名 PNG |
| 共用静态形态 | `geo/modules/ghost_porcelain/body.geo.json` 和 `textures/modules/ghost_porcelain/body.png` |
| 原版 JSON 模型与部件 | `models/modules/ghost_door/bottom_left.json`、`models/modules/ghost_eye/open.json`、`models/modules/coffin_nail/embedded.json` |
| 图标、穿戴、界面 | `textures/modules/ghost_shroud/icon.png`、`worn.png`、`textures/modules/ghost_book/screen.png` |
| 预设画面与画框 | `textures/modules/ghost_painting/gallery/<世界编号>_horizontal.png` 和 `_vertical.png`，画框用 `frame_horizontal` 与 `frame_vertical` |
| 音效、粒子和着色器 | `sounds/modules/knocking_ghost/knock.ogg`、`textures/modules/ghost_fire/flame.png`、`shaders/include/modules/ghost_fire/fire.glsl`、`shaders/core/modules/ghost_painting/core.json` |

声明模型时用 `GhostAssets.asset(ID, "body")` 或 `GhostAssets.asset(ID, "open")`。`GhostAssets.geometry`、`texture` 和 `animation` 按这个标识推导文件位置，保留模块命名空间。修改路径不改变物品注册名、声音事件、鬼画世界编号或存档数据。

- `models/item/<注册名>.json`、`blockstates/<注册名>.json`、`particles/<注册名>.json` 和 `sounds.json` 保留规定的入口。物品入口引用模块模型，红白鬼烛的 `overrides` 必须留在物品入口，父模型的覆盖规则不会被继承。
- 放进模型的精灵贴图要在 `assets/minecraft/atlases/blocks.json` 声明，粒子和状态图标分别在 `particles.json` 和 `mob_effects.json` 声明。直接采样的 Geo 贴图、界面和大幅画面无需加入图集。
- 旧材质包在 `resourcepacks/qisplan2_old_assets/assets/qisplan2/` 下覆盖同一路径。第三方材质包需要同步改名。执行 `gradlew check` 会核对两套资源的模型依赖、图集、音效和骨骼挂点。

注册新的特效时，在客户端初始化阶段用 `GhostShapeRendering.register` 提供绘制实现。适配器可使用自己的 RenderType 和已注册着色器，公共模块只引用资源 ID。物品部件尺寸为模型倍率，火焰尺寸为像素。

### 性质与传播

`Body.withRegions` 在主体上划分材质区域。每个 `Region` 包含开放的性质 ID、一组接收点和区域容量。`Part.affinities` 声明部件对各性质的偏好。框架先确定主体，再从接收该部件语义的区域中挑选分数最高的一处。同分采用声明顺序。区域容量由所有进入的部件共用，点位还受各自的独占限制。只有没有匹配区域时才尝试主体的普通插槽。高优先级区域装满后，多出的效果不会转入其他区域或跨到握持部件上。

鬼火偏好灯芯 100、内腔 90、血肉 80、边沿 70、普通表面 60。敲门鬼的皮肤覆盖头身和四肢，鬼伞张开时边沿有 16 个点，收起时只有伞尖可接收，瓷像只在高举的手上提供一个点。未来容器可以用 `Region.local(CHAMBER, ...)` 声明腔内位置，火焰无需知道容器名称。传播只影响外观，不改变鬼域、强度和袭击范围。

### 内置结构和部件

模块只描述自身能提供和接收的部件。挂点名称表示用途，材质区域决定传播范围。同一形态可以同时接受多种部件。

| 结构 | 接收位置与传播边界 |
| --- | --- |
| 敲门鬼、喊人鬼、不可视之鬼、夜游鬼、鬼雾 | 双手握持、躯干穿戴、铭牌和穿刺位。血肉区域沿各自骨骼分布 |
| 鬼烛、炉灶、签筒 | 烛芯或腔体只接收一处能量。两种鬼烛各自按 `lit` 切换本体和握持外观 |
| 鬼钢琴、鬼门、鬼画、鬼地毯 | 传播限于键盘、门沿、木框或织物外缘。多片主体只结算一套挂点 |
| 鬼石砖、鬼草丛、墓碑 | 石砖与碑顶局部传播，草丛沿叶簇分散。平面可以承托立体部件 |
| 鬼伞、鬼瓷 | 伞沿或伞尖接收能量，瓷像保留局部表面和穿刺位 |
| 剑、鬼书、棺材钉、门牌 | 分别沿刀锋、书脊、钉头、铭牌边缘布点 |

`GRIP` 接收可握持的小件，`PIERCE` 接收嵌入物，`TORSO` 以肩线定位衣物，`PANEL` 挂平面饰物，`REST` 以底面承托立体部件。`SURFACE` 与 `ENERGY` 分别处理表面附件和能量。没有匹配挂点时保留主体，未展示的组成仍可执行自身规则。没有专属模型的开门鬼、关门鬼、不可触之鬼沿用基础人形。

`Body.baked` 用 `Piece` 描述原版 JSON 模型。坐标单位为像素，原始中心是 `(8,8,8)`，先绕 Y 轴旋转，再把中心移动到相对脚底的位置。`GhostShapes` 提供常用坐标和手持声明。主体、激活外观和附件都会注册为独立烘焙资源。`withVariant` 可将一个自身字段映射到资源标识。独立鬼画按所绑定的世界选择竖画，挂墙画保留横竖方向。动态画面仍由服务端按可见实体编号确认。

静态区块已经绘制的钢琴、鬼门、门牌、墓碑和炉灶通过 `GhostBlockShapeLayer` 叠加附件。固定外壳决定坐标基准，多格结构只在主格绘制，门扇开合时重新定位。普通静态方块没有独立的模块数据，仍由区块绘制。

`gradlew ghostShapeTest` 在独立进程启动内置注册表，按模型、骨架和材质目录核对声明，检查所有有序二元组合、挂点独占、动态变体及静物规则。该任务随 `check` 执行。

### 跨宿主模型

`Body.rigid` 和 `Body.geo` 共用模型与贴图命名规则。鬼伞用共享的 `domainOpen` 切换开合模型。`Part.grip` 让带握位的骨架能拿起相应模型，握点高度由部件提供。手持、掉落、背包和展示框的变换写在物品 `display` 中。鬼瓷方块适配器只处理朝向和刻字。独立厉鬼使用相同的形态，动作骨架在独立实体上播放动画，物品及方块展示它的静止姿态。

新形态物品用 `GhostShapeItems.bind` 连接默认空壳，模型 JSON 继承 `builtin/entity`。模块耗尽后空壳不会重新生成业务数据。手持组件只更新复苏等灵异状态时保留抬手高度，换槽、改变物品种类、数量、耐久或普通组件仍交给原版处理。两套资源包通过 GeckoLib 烘焙并逐一校验挂点。

### 三模块试验

用敲门鬼模块预设蛋生成实体，确认附近最近的通用厉鬼是该实体，依次执行：

```text
/qisplan2 module entity composition @e[type=qisplan2:modular_ghost,sort=nearest,limit=1] qisplan2:knocking_ghost fuse qisplan2:ghost_eye
/qisplan2 module entity composition @e[type=qisplan2:modular_ghost,sort=nearest,limit=1] qisplan2:knocking_ghost fuse qisplan2:ghost_fire
/qisplan2 module entity property @e[type=qisplan2:modular_ghost,sort=nearest,limit=1] qisplan2:knocking_ghost revival 12
```

检查额头、躯干、手臂的六只眼和头部、前胸、后背、手脚的火焰是否跟随敲门动作。再用独立鬼火、喊人鬼和空白通用蛋分别验证广告牌、喊名动作与默认人形。已有挂墙鬼画保留自身画框和画面渲染。

主手拿鬼伞时执行以下命令，开关鬼域对照伞尖和伞沿。另一只手和快捷栏切换也要检查。再用鬼伞预设蛋生成独立实体，用最后一条命令对比独立形态。

```mcfunction
/qisplan2 module item composition qisplan2:ghost_umbrella fuse qisplan2:ghost_fire
/qisplan2 module item property qisplan2:ghost_umbrella revival 12
/qisplan2 module entity composition @e[type=qisplan2:modular_ghost,sort=nearest,limit=1] qisplan2:ghost_umbrella fuse qisplan2:ghost_fire
```

## 命令与验证

```mcfunction
/qisplan2 module player composition qisplan2:ghost_eye fuse qisplan2:ghost_umbrella
/qisplan2 module player composition qisplan2:ghost_eye info
/qisplan2 module player composition @a[tag=test] qisplan2:ghost_eye fuse qisplan2:ghost_fire
/qisplan2 module block composition ~ ~-1 ~ qisplan2:ghost_stove fuse qisplan2:ghost_eye
/qisplan2 module block composition ~ ~-1 ~ qisplan2:ghost_stove info
```

物品、玩家、实体和方块共用融合入口。主模块必须已承载。宿主已有待吸收模块时，命令沿用该实例的强度和业务数据并移除该实例。缺少该模块时，管理命令直接按注册定义的初始值融合，无需额外部位。重复执行仍会累加强度。多部分方块自动定位数据存储点，静态方块只支持查询。

`composition … info` 显示组成 ID 和各自的强度基数。修改某个组成时，在 `property` 前指定主模块，后面指定组成。补全只列出该主模块已经融合的组成。

```mcfunction
/qisplan2 module player composition qisplan2:ghost_eye property qisplan2:ghost_fire intensity 2000
/qisplan2 module player composition qisplan2:ghost_eye property qisplan2:ghost_fire custom get
```

组成只允许修改 `intensity` 和独有的 `custom` 数据。复苏、手动沉睡和死机走[主模块属性](commands.md#修改属性)。同质部分的数量由 [GhostParts](forms-processes.md#同质部分与融合组成) 计算，十只眼睛不会在组成补全中出现十次。

`ModuleCompositionTest` 验证平铺融合、重复类型去重、失败回滚、旧树迁移、统一复苏/死机/力量、共享裁决身份、能力与鬼域面板接入。


## 鬼域主次与分层融合

`GhostModuleComposition.dominantDomain` 比较可覆盖层数。鬼眼按可叠加上限十层参与选择，其他声明按当前等级参与，最多计十层。并列时优先分层声明，再按定义 ID 排序。共享空间采用主导声明的几何、配置和控制画布，展开强度按主导组成计算。主实例仍管理融合总强度、复苏和死机。

共享空间可分层时，分层声明覆盖所有已展开的层，其他组成按自身等级限制生效范围。例如实际强度 900 的鬼火只影响第一至第三层，提升到 1000 强度后可影响第四层。鬼雾和鬼火默认本质强度均为 800，满复苏时达到三级，进入第四层后曝光、压制、火幕、染色和目标火焰均失效。现实层按第一层处理。非分层空间没有这项限制。

服务端使用同一上限过滤目标，常态压制继续由 `GhostSuppressionAura` 维护；鬼火与鬼眼共用此实现，只有声明的启用等级不同。客户端通过 `GhostAreaEffectRef(module,maxLayer)` 接收层范围，预计算十层的效果与混色切片，按摄像机所在层选择，不把展开层数误当作观察者层数。粒子同时检查受影响目标与观察者层数。

主导声明改变时，保存的 `domainGeometry` 标记让空间按新声明重建范围并读取其当前叠加数。网络鬼域协议已升级到 4，客户端与服务端必须匹配。
