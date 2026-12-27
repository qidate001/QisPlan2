# 厉鬼模块开发指南

一只完整厉鬼由模块声明形态、规则和能力。模块通过接口读取事件、访问环境、提交影响。玩家、实体、物品和方块的具体操作由宿主适配层完成。

## 按任务查找

| 想做什么 | 从这里开始 |
|---|---|
| 创建第一只厉鬼 | [模块基础](ghost-module/basics.md) → [完整示例](ghost-module/example.md) → [ContactEchoModule.java](examples/ContactEchoModule.java) |
| 给宿主加模块、改复苏或调整融合的鬼火 | [命令速查](ghost-module/commands.md) |
| 看懂 F4 强度、鬼眼叠加和 H 面板配平 | [复苏、强度与灵异平衡](ghost-module/revival-balance.md) |
| 排查技能没解锁、被压制或目标无法入画 | [能力与媒介](ghost-module/abilities-media.md) → [裁决与对抗](ghost-module/adjudication-combat.md) |
| 验证修改 | [调试、回归测试与源码索引](ghost-module/testing.md) |

## 定义与实例

| 文档 | 主要内容 |
|---|---|
| [模块基础](ghost-module/basics.md) | 注册、语言、图标、技能轮盘、实例字段与存档 |
| [形态、存在与过程介入](ghost-module/forms-processes.md) | 鬼眼的同质部分、鬼画的源头与衍生、有限力量、鬼瓷 |
| [主模块与平铺融合](ghost-module/composition.md) | 组成数据、共享状态、能力继承、主导鬼域和分层 |
| [宿主灵异承载](ghost-bearing.md) | 身体部位、占位、侵蚀与安装检查 |
| [宿主适配与共享状态](ghost-module/hosts-state.md) | 实体、物品、方块、驾驭和释放 |
| [世界接口与声音](ghost-module/world-services.md) | 世界端口、声音传播、方块蔓延与宿主边界 |

## 触发、执行与对抗

| 文档 | 主要内容 |
|---|---|
| [规则与事件订阅](ghost-module/rules.md) | 语义事实、派发、状态机和触犯观察 |
| [自主行为](ghost-module/autonomous-behavior.md) | 行为工厂、动作接口、资源冲突与调度 |
| [能力与媒介](ghost-module/abilities-media.md) | 解锁门槛、调用渠道、预计强度和鬼域依附 |
| [复苏、强度与灵异平衡](ghost-module/revival-balance.md) | 状态表、叠加算例、配平编辑、普通与日常压制 |
| [灵异裁决与对抗](ghost-module/adjudication-combat.md) | 抵挡、战斗压制、休眠、附着与变革型影响 |
| [诅咒与持续能力](ghost-module/curse.md) | 组件程序、独立状态、常态压制与生命周期 |

## 鬼域

| 文档 | 主要内容 |
|---|---|
| [声明与能力](ghost-module/domain.md) | 几何、等级与层数、空间归属、对抗与同源豁免 |
| [面板与自动化](ghost-module/domain-panel.md) | 通用按钮、自定义控件、进出权限与自动化 |
| [渲染与效果](ghost-module/domain-rendering.md) | 效果适配器、着色器参数、空间裁剪、纸灰与画质 |
