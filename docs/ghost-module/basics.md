# 模块基础

[返回开发指南目录](../ghost-module-development.md)

## 模块到底是什么

**一个 `GhostModule` 代表一只完整的厉鬼。** 同一只厉鬼可以有多个规则、多个媒介和多个独立能力。不要给同一只鬼的每个技能分别创建一个模块。

例如鬼签是一个模块，活签、死签、鬼签是三个能力；开门鬼和关门鬼则是两个模块。

| 概念 | 职责 | 示例 |
| --- | --- | --- |
| 模块定义 `GhostModule` | 描述整只厉鬼、初始属性、规则、技能、承载形式 | 鬼寿衣、鬼签 |
| 实例 `GhostModuleData.Entry` | 保存强度基数、复苏、手动沉睡、死机与专属数据 | 玩家身上的这一只鬼签 |
| 规则 `GhostRule` | 决定何时自动发起能力或影响 | 接触开始、声音中断、受到袭击 |
| 媒介 `GhostMedium` | 无论哪个渠道调用，都必须满足的条件 | 正在接触、暴露在世界、覆盖表面 |
| 能力 `GhostAbility` | 一项具体技能的条件、元数据和世界效果 | 发动袭击、开关鬼域 |
| 语义事件 `GhostEvent` | 描述已经发生、经过采集确认的事实 | `TouchEvent` |
| 调用参数 `GhostAbilityParameters` | 描述一次操作所需的输入 | 指定目标、指定门 |
| 宿主与适配层 | 存数据、采集事实、实现世界操作 | 玩家、实体、物品、方块 |

### 最重要的边界

模块不判断自己由谁承载，也不取得宿主后再向下转型。

模块可以使用：

```java
context.getModuleContext().world();
context.getModuleContext().environment();
context.getModuleContext().targetState();
```

模块中不要使用：

```java
context.host();                         // 不取得宿主对象
// instanceof PlayerGhostModuleHost    // 不判断宿主类型
// new GhostItemModuleHost(...)        // 不创建宿主适配器
// GhostModuleHosts.living(...)        // 不绕路取回宿主实体
```

事件或参数中的目标实体是世界作用对象。允许处理目标，不等于允许查询模块自身的宿主。不要把 `GhostInvocationParameters.recipient()` 当作“获取宿主”的后门。

`Source.RULE / BEHAVIOR / POSSESSION` 表示调用来源，可以用于解释复苏代价；它不是宿主类型，不应被用来推断“这个宿主一定是玩家”。

模块定义在注册表中复用。`static final` 常量、不可变能力列表可以保存在定义里；某个实例的目标、冷却和成长值不能放进定义对象或全局静态字段。

## 最小定义与通用属性

编译上只要求实现 `getId()`，但新模块应明确声明初始数据、复苏策略和展示资源，避免无意继承默认值。一个可注册的最小定义如下；规则和能力在各自文档扩展。

```java
public final class ExampleModule implements GhostModule {
    public static final ResourceLocation ID=ResourceLocation.parse("qisplan2:example");
    @Override public ResourceLocation getId() { return ID; }
    @Override public GhostModuleInitialData getInitialData() {
        return new GhostModuleInitialData(50,0);
    }
    @Override public double getNaturalRevivalRate() { return 1; }
    @Override public double getMaxRevival() { return 100; }
}
```

| 声明 | 作用与默认值 |
|---|---|
| `getId()` | 唯一注册身份；必须实现 |
| `getInitialData()` | 新实例强度、复苏；默认 `(1, 0)`，不重置旧实例 |
| `getNaturalRevivalRate()` | 每秒自然复苏，默认上限的 0.02% |
| `getMaxRevival()` | 复苏上限，默认 100 |
| `form()` | 默认独立式；替换式声明占据部位 |
| `displayName()` | 默认读取 `module.<namespace>.<path>` |
| `iconTexture()` / `suppressionIconTexture()` | 模块图标，返回 null 使用占位图 |
| `getRules()` | 注册时固定的规则定义，默认空列表 |
| `getIntrinsicAbilities()` | 能力声明（各能力包含自己的媒介），详见对应专题 |

定义对象全局共享，不能在字段里存某个宿主的当前强度或冷却；强度基数、复苏、手动沉睡、死机属于实例数据。持续对抗关系由共享框架维护。一个模块可以没有规则或没有公开能力，但不能把其组成拆成多个独立注册的“半只鬼”。

## 注册、语言与图标

### 注册模块一次

在 `GhostModuleRegistry.bootstrap()` 增加：

```java
register(new ContactEchoModule());
```

并添加导入：

```java
import com.qidate.qisplan2.ghost.module.implementation.example.ContactEchoModule;
```

重复注册相同模块 ID 会抛异常。注册表保存定义，不能为每个玩家注册一次。

### 添加中英文语言键

合并到 `src/main/resources/assets/qisplan2/lang/zh_cn.json`：

```json
{
  "module.qisplan2.contact_echo": "触响鬼",
  "ability.qisplan2.contact_echo.contact_attack": "触响袭击"
}
```

合并到 `en_us.json`：

```json
{
  "module.qisplan2.contact_echo": "Contact Echo Ghost",
  "ability.qisplan2.contact_echo.contact_attack": "Contact Echo Strike"
}
```

以上是要加入的键，不要覆盖整个语言文件。模块名称用 `module.*`，技能名称用 `ability.*`，二者是不同层次。

技能 ID `qisplan2:contact_echo/contact_attack` 默认推导出 `ability.qisplan2.contact_echo.contact_attack`。不要把资源 ID 对象直接当作 `Component.translatable` 的格式参数；需要显示 ID 时转换成字符串。

### 自定义图标

本例使用原版纹理，无需新增资源。自定义图标例如：

```java
ResourceLocation.parse("qisplan2:textures/gui/ability/contact_echo.png");
```

对应文件：

```text
src/main/resources/assets/qisplan2/textures/gui/ability/contact_echo.png
```

这是完整纹理路径，不是物品注册 ID，也不是模型 ID。技能图标应返回非空资源位置；模块卡片的 `GhostModule.iconTexture()` 允许为空，不代表技能图标也可以为空。

### 自动进入能力目录与轮盘

玩家实际驾驭并成功承载该模块后，`GhostAbilityCatalog` 自动收集 `isPublicSkill() == true` 的能力。无需修改 `ClientKeyHandler`、`GhostAbilityNetwork` 或新增专用技能包。

按住 G 打开轮盘，沿环移动选中技能，松键或左键释放。装饰圈以内为取消区，也可以用右键或 Esc 取消。圈外按方向选择，越过外沿仍有效。中央显示完整技能名和所属模块。

布局超过十槽时，打开即显示螺旋。第一槽在正上方，逆时针一格是末槽，打开时前后圈在右下方渐隐衔接。转动鼠标时交界随之旋转，槽位沿螺旋逐渐放大或缩小。沿主圈顺时针或逆时针连续转动即可跨圈，滚轮也可在固定方向换技能。在同一主槽停留约 100 毫秒后，向外移动进入贴着当前槽的二级扇面，可选同一模块的其他公开技能。外圈最多同时展示九项，更多技能可在外圈滚动查看。

配置页左侧按厉鬼分组显示全部能力，右侧每圈显示十槽。使用箭头或滚轮换圈，按住拖动时也可在右侧滚动跨圈交换。新技能拖入扇区替换原技能，已装备技能拖入另一槽位交换位置；右键清空槽位，或将轮盘技能拖到中心移除。编辑自动保存，也可恢复默认或手动重试保存。

布局以模块 ID 与能力 ID 保存到客户端游戏目录的 `config/qisplan2-ability-wheel.json`，按玩家 UUID 区分。丢失能力时保留原槽为空，重新获得后恢复，不挪动其他技能；该文件不赋予能力，服务端仍校验归属、承载与媒介。

轮盘前十个槽位另有快捷键，默认小键盘 1～9、0，可在按键设置中独立修改；读取玩家保存的槽位布局，空槽或已私有化能力不发送请求。配置页保留每个槽位。实战轮盘保留前十槽的快捷键位置，从第二圈起按配置顺序跳过空槽和暂时未解锁的技能。

### 形态、存在与承载

形态是与规则、能力并列的必备声明。默认实现也是有效声明，不要求每只鬼复制空列表。

```java
@Override
public GhostForm form() {
    return GhostForm.DEFAULT.withExistence(
        GhostExistence.SOURCE
            .withBearing(GhostModuleForm.replacing(SpiritualPart.SKIN))
            .withCorrosion(GhostCorrosion.builder()
                .add(SpiritualPart.SKIN, 60).build()));
}
```

承载部位和侵蚀均位于 form().existence()；不再覆写旧的顶级 corrosion()。占位与侵蚀仍是不同概念。非源头通过 existence.finite(1000) 声明；强度与剩余力量分别保存。

不可变宿主仍不可变，不创建力量计数器；转入可变宿主后才保存和扣除有限力量。详见[形态与过程介入](forms-processes.md)。


## 实例状态与存档

### 通用属性和专属属性分开

实例条目保存：

```text
id / intensity / revival / manualSleeping / deadlocked / customData
```

实例基数、复苏、手动沉睡和死机各有独立字段。框架在 `qisplan2:combat` 下记录连续压制进度和短时袭击状态，业务数据应避开该键。

`getInitialData()` 只提供新建实例初始值。修改定义初始强度不会自动重置已有存档。

### 正确读写 customData

只读单个字段时优先用 `entry.customFlag(key)`、`customInt(key)`、`customString(key)` 或 `customNumber(parent, key)`。只需要部分子树时用 `customDataKeys(...)`。避免每 tick 为判断一个开关复制整份 NBT，尤其是含大量组成或规则状态的实例。

确实要修改数据时，在支持写入的宿主上读取副本，修改后再写回。

```java
var module = context.getModuleContext();
var data = module.getCustomData();
int count = Math.max(0, data.getInt("successfulUses"));
data.putInt("successfulUses", count == Integer.MAX_VALUE ? count : count + 1);
module.setCustomData(data);
```

不要只 `putInt` 而不写回，也不要新建空 NBT 后覆盖整个 `customData`，否则会丢失其他框架状态。

保存目标 UUID 而不是长期持有实体对象；重新加载或执行前通过世界接口重新解析和校验。字段改版时用自己的版本字段和明确迁移规则，保留不认识的字段。

### 不可变宿主的真实限制

当前 `GhostModuleContext.getCustomData()` 和 `setCustomData()` 要求宿主实现 `GhostModuleCustomDataModifier`，不具备接口会抛异常。`setIntensity / setRevival` 同理要求 `GhostModuleDataModifier`。

`StaticBlockModuleHost` 当前不提供这些写接口，且不允许复苏刺激。不要在模块中通过 `instanceof` 判断静态宿主来规避问题，应选择合适的数据能力或扩展接口。

- 每个宿主必须独立保存的状态：为相应宿主提供持久化容器/接口。
- 与目标关联的累计接触、袭击时间：考虑 `module.targetState().read(target)` / `write(target, state)`，参考鬼地毯和鬼草丛。
- 是否每块方块独立计时、是否同类静态来源共享关系状态，取决于适配器的存储范围，必须在设计中明确。

本教程的完整模块不读写 `customData`，因此没有这项额外持久能力要求。

### 强度与复苏单位

| 读取位置 | 含义 |
|---|---|
| `entry.intensity()` | 保存的基数。融合时包括各组成基数，多部分形态只计一份单体 |
| `entry.essence()` | 按已苏醒部分合计的本质强度 |
| `GhostHostProperties.actualStrength(...)` | 按复苏和在场叠加计算的实际强度，尚未扣除配平 |
| `context.effectiveIntensity()` | 扣除配平后的可用强度，普通能力默认使用这个数值 |
| `entry.revival()` | 原始复苏点数。`getMaxRevival()` 默认 100，必须为有限正数 |

模块用 `unitStrength(essence, revival)` 定义单体换算曲线。负复苏强制休眠，手动沉睡单独保存，死机冻结复苏。融合组成共用主实例的复苏进度和缓冲。详见[复苏与灵异平衡](revival-balance.md)。

规则提交影响与技能真正袭击时应采用一致的强度口径。本例两处都用 `effectiveIntensity()`。

## 完整厉鬼的组成

```text
厉鬼模块
├─ 规则（行为／状态机）、能力（各自包含媒介）
├─ 鬼域（可选）
│  └─ 自己的规则、能力（含媒介）与效果
└─ 诅咒（可选）
   └─ 自己的规则、能力（含媒介）与运行状态
```

鬼域和诅咒的定义仍归完整模块所有，不增加第二套注册系统。
