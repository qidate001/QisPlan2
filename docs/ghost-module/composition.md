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
