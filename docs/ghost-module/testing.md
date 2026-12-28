# 调试、测试与源码索引

[返回开发指南目录](../ghost-module-development.md)

## 调试、测试与常见问题

### 推荐开发顺序

1. 完成设计表，决定哪些是规则、媒介、技能、内部维护。
2. 写模块和真实能力实现，先使用已有世界接口。
3. 注册定义，增加双语语言键和图标。
4. 用开发命令安装/驾驭模块，确认目录和承载。
5. 验证自动触发、主动释放、失效条件、死机和保存恢复。
6. 最后接入专用物品外观、实体模型或新物理采集入口。

### 构建检查

项目根目录执行：

```powershell
.\gradlew.bat check --offline
```

`--offline` 要求依赖已缓存；新机器需要先准备依赖环境。

当前 `check` 包含编译、模块隔离检查和项目已有回归任务。`verifyModuleIsolation` 扫描 `implementation/**/*Module.java` 中的宿主访问与宿主适配包引用。扫描是基础约束，不是完整的静态分析；不要把错误依赖藏进 helper 来绕过它。

回归测试位于 `src/regression/java`，由 `FrameworkRegressionTest` 串联。新增测试类不会仅因放进目录就自动执行，需要接入该入口或独立 Gradle 任务。

当前仅保留有明确回归价值的框架与公共接口检查：承载关系、语义订阅、能力调用与媒介、裁决响应、压制权限和关系缓存、沉睡、诅咒、鬼域及附着物品的真实序列化。单个厉鬼的迁移步骤、固定数值和重复状态断言不再分别维护专项测试。统一任务为 `frameworkRegressionTest`，已接入 `check`；物品快照与着色器仍保留各自的独立任务。

### 至少验证这些行为

| 检查 | 预期 |
| --- | --- |
| 未发生触发事实 | 自动规则不执行 |
| 主动调用，媒介成立 | 进入同一能力实现 |
| 主动调用，媒介不成立 | 无效果、无不应支付的代价 |
| 目标死亡、跨世界、离开范围 | 安全失败 |
| 模块死机 | 自动规则停止，主动仍需检查媒介 |
| 模块被移除或承载冲突 | 不允许执行 |
| 延迟期间条件失效 | 延迟效果被拒绝 |
| 相同接口由不同假宿主实现 | 模块行为一致 |
| 两个实例同时使用 | 状态不串台 |
| 保存恢复、迁移宿主 | 实例属性和专属数据保留 |
| 多能力 ID 与语言键 | 不重复，所有实际声明的技能均可解析 |
| 第十一项能力 | 完整目录保留，可在总面板拖入任意槽位 |

编译通过不能替代真实客户端的鼠标、文字布局、声音和动画测试。

### 常见问题

**模块注册了，轮盘里没有？**

先检查玩家是否真的携带且可承载该实例、`getIntrinsicAbilities()` 是否为空、是否已在总面板配置到槽位、客户端模块数据是否同步。不能只看物品里有该模块就认为玩家已经驾驭。

**轮盘点了技能却失败？**

依次检查：模块归属与承载、媒介、`canExecute()`、输入目标、世界接口支持、真实返回值。尤其检查是否仍然把某个事件类型写成主动能力唯一可执行条件。

**没有事件参数会崩溃？**

轮盘 `event == null` 是正常情况。不要未经检查强转 `context.event()`；应提供主动目标解析路径，或者通过明确的媒介/参数要求返回失败。

**为什么规则没触发，却能主动放技能？**

这是预期设计。规则决定自动行为；主动调用直接执行同一个能力。媒介才是不能绕过的条件。

**为什么所有宿主都加了模块，却只有部分宿主能用某个技能？**

检查世界接口是否有对应实现，或物理来源是否提供了所需输入/媒介。修复适配层，不在模块里按宿主类型分支。

**为什么静态方块写 customData 报错？**

它当前不是可变专属数据宿主。按[实例状态说明](basics.md)选择关系状态或提供持久化能力，不能靠捕获异常吞掉存档失败。


## 现阶段边界与发布清单

### 当前边界

- 全部声明能力进入目录，不等于每个能力在没有媒介、作用对象时都能成功。
- 例如寿衣抵挡当前需要真实待处理的灵异袭击；轮盘没有实现“预存一次未来抵挡”的机制，不能仅修改显示就声称支持主动蓄盾。
- 当前鬼烛效果消费端还检查点燃和模块可用状态。新增“脱离点燃规则持续主动维持”的能力，需要同步定义持续期、代价及效果查询逻辑，不能仅调用一次 `emit()` 就认为已经完成。
- 题字仍依赖题字能力出口和可题字对象，注册到玩家模块列表不会自动获得该物理交互能力。
- 规则按语义事件共享裁决批次；主动能力按调用建立裁决批次，详见[灵异裁决与对抗](adjudication-combat.md)。
- `customData` 并非所有宿主都可读写，持续任务由规则的 `createTasks()` 工厂创建，运动任务要求 `GhostActor` 端口；模块不得引用原版 Goal 或具体宿主。

这些是当前实现需要明确面对的边界，不是建议在模块里绕过接口。后续扩展时应沿用“模块声明规则与效果，接口提供环境能力，宿主落实物理行为”的分工。

### 发布前清单

- [ ] 一个模块确实代表完整的一只厉鬼。
- [ ] 模块 ID、规则 ID、媒介 ID、能力 ID 稳定且无重复。
- [ ] 能力仅通过 `getIntrinsicAbilities()` 声明，无第二张主动技能表。
- [ ] 模块不获取、识别或保存宿主。
- [ ] 事件是事实，操作请求是参数。
- [ ] 规则声明 eventTypes，持续回调声明 abilityEventTypes，周期维护声明 ticksAbilities。
- [ ] 注册后的规则列表不随实例状态变化。
- [ ] 自动规则与主动输入共用技能实现，并分别验证目标路径。
- [ ] 每个媒介在所有调用渠道都有效。
- [ ] 实际效果失败时返回失败，代价时机符合设计。
- [ ] 内部维护、计时和数据更新没有伪装成轮盘技能。
- [ ] 持久状态放在正确存储范围，字段迁移不覆盖框架数据。
- [ ] 该宿主确实具备所需世界接口、事件采集和生命周期适配。
- [ ] 模块/能力译名齐全，图标资源存在。
- [ ] 承载与侵蚀声明符合设计。
- [ ] 编译、隔离检查、回归与必要的游戏内测试通过。

## 复苏与配平回归

| 场景 | 预期 |
|---|---|
| 基准完全压制持续 5999 tick，再推进一刻 | 第 6000 tick 才开始扣点，同刻重复派发只扣一次 |
| 负复苏回到 0 | 解除强制沉睡，手动开关保留。死机时正负值均冻结 |
| 旧计时与负值同时存在 | 载入时保留更深的休眠，保存后不再使用旧计时 |
| 18% 鬼眼，未分配强度 | 关域实际 162，二层实际 180，鬼域强度 54 |
| 普通 30%、日常 100% | 持续能力运行时保留 70% 用于能力，结束 60 tick 后恢复日常额度 |
| 施法强度 1000，目标综合实际强度 1200 | 拒绝强制变革，自愿穿画不受该门槛限制 |

`SuppressionSleepTest` 覆盖连续压制、跨零、冻结与迁移，`ModuleCompositionTest` 覆盖鬼眼叠加和变革门槛，`BalancePlanTest` 覆盖分配上限、浮点余量与恢复。游戏内可配合[命令速查](commands.md)、H 面板和 F4 验证。

### 鬼门承载鬼眼

在没有其他鬼域干扰的测试世界放置鬼门，保持门关闭。把 `<x> <y> <z>` 换成鬼门下半部的坐标，在空闲的鬼门上执行。

```mcfunction
/qisplan2 module block add <x> <y> <z> qisplan2:ghost_eye
/qisplan2 module block property <x> <y> <z> qisplan2:ghost_eye revival 12
/qisplan2 module block info <x> <y> <z> qisplan2:ghost_eye
```

观察下一个整秒是否开域、之后是否逐秒叠加至六层。开关门不应改变鬼眼的开域资格。把复苏调到 10 应收域，重新调到 12 后应恢复。保持手动沉睡或死机时不能自主开域。

### 持剑、驾驭和破体

1. 主手拿空白灵异剑，执行 `/qisplan2 module item add qisplan2:ghost_eye` 和 `/qisplan2 module item property qisplan2:ghost_eye revival 12`。确认可开域，切到副手仍能维持，放入背包后运行时域消失。
2. 给玩家添加鬼眼，设复苏 12。默认不自行开域，主动开关仍可用。设 `property qisplan2:ghost_eye sleeping false` 后应自行开域。把复苏升到 80，再降到 12，确认已解除的沉睡不会被重新写回。
3. 给玩家安装敲门鬼。打开 F4，观察苏醒窗口、任务起停、控制者和双方输入权重。对同一扇普通木门分别主动敲门和等待自主敲门，确认门上下半部保留、听声后只有一次延迟袭击。再检查鬼门共鸣。分别在复苏 85、92、96 时测试近门与远门，检查原地敲门、逆向输入争夺和完全接管。任务中断、换世界与重连后检查输入恢复。满复苏会触发死亡释放，请使用测试存档。
4. 在多模块方块上为敲门鬼提供远处的门。只有提出移动请求的主模块会离开，原方块和其他模块保留。堵住所有生成位置时，确认模块仍在方块内。

## 排查间歇卡顿

用 `/qisplan2 profile start 30` 开始采样。时长可选 5～120 秒，默认 30 秒，可用 `/qisplan2 profile stop` 提前结束。单人游戏若退出后主菜单仍卡，可在世界中开始采样，再退出到主菜单，等剩余时间结束。

从 `latest.log` 取 `[QisProfile] BEGIN` 到 `END` 之间的记录，按以下顺序排查。

1. 看 `SUMMARY` 的平均与最大 tick 耗时，再查 `gcTimeMs`。平均值可能掩盖偶发长帧。
2. 单人游戏同时检查 `CLIENT` 的帧间隔和绘制耗时，结合 `LONG_FRAME` 定位卡顿时的调用栈。独立服务器日志无法采集另一台设备的客户端帧。
3. 服务端 `SELF` 是采样栈顶，`INCLUSIVE` 包含下级调用，百分比有重叠，不能相加。采样有开销，命中率不等于精确 CPU 耗时。

## 源码阅读索引

以下路径均相对于 `src/main/java/com/qidate/qisplan2/`：

| 主题 | 优先阅读 |
| --- | --- |
| 模块与注册 | `ghost/module/GhostModule.java`、`GhostModuleRegistry.java` |
| 能力 API | `ghost/module/ability/GhostAbility.java`、`DefinedGhostAbility.java` |
| 调用与媒介 | `GhostAbilityContext.java`、`GhostAbilityDefinitions.java`、`GhostAbilityExecutor.java` |
| 规则与裁决 | `ghost/module/GhostEventSubscriptions.java`、`GhostModuleRuntime.java`、`GhostRuleRuntime.java`、`GhostRuleContext.java` |
| 声明多个技能 | `ghost/module/implementation/eye/GhostEyeModule.java` |
| 同一模块不同结果能力 | `ghost/module/implementation/divinationslip/GhostDivinationSlipModule.java` |
| 接触与静态来源 | `ghost/module/implementation/GhostGrassModule.java`、`GhostCarpetModule.java` |
| 替换式与抵挡 | `ghost/module/implementation/GhostShroudModule.java` |
| 接口与适配 | `ghost/module/environment/`、`ghost/module/host/` |
| 技能目录与网络 | `ghost/module/ability/GhostAbilityCatalog.java`、`network/GhostAbilityNetwork.java` |
| 轮盘 | `client/screen/AbilityWheelScreen.java`、`AbilityWheelLayout.java` |
| 宿主承载 | `ghost/bearing/`；另见本文关联的承载文档 |

- `RuleLifecycleTest` 验证多入口、持久状态隔离、死机阻断、强度竞争、时间片轮换及中断只清理一次。

`BlockDomainTest` 通过模拟门端口验证所有调用入口的前摇、单次敲击和身体占用释放。测试读取真实复苏值，覆盖两名听者、跨入口连用、199 与 200 tick 边界、预览不写入及完成时不重复结算。测试也验证读取 F4 任务快照不会重新探测行为。
