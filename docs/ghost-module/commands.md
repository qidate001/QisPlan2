# 厉鬼模块命令速查

[返回开发指南](../ghost-module-development.md) · [模块融合](composition.md) · [复苏与强度](revival-balance.md)

这些命令需要 2 级权限。先用 `/qisplan2 module list` 查找注册 ID，再用 `info` 核对目标实际承载的模块。下文的 `<参数>` 必填，`[参数]` 可省略，输入时去掉括号。

## 身体换形

`/qisplan2 body <来源> info` 查看关系、模块数、当前控制模块和控制权重。`/qisplan2 body <来源> to <目标>` 转换整具身体。来源支持 `item <玩家>` 的主手、`block <方块坐标>` 的主格或副格、`entity <单个实体>` 的厉鬼实体或掉落物。玩家本身和容器仅可查询。可由控制台或命令方块执行。

```mcfunction
/qisplan2 body item @s info
/qisplan2 body item @s to entity ~2 ~ ~
/qisplan2 body entity @e[type=qisplan2:modular_ghost,sort=nearest,limit=1] to block ~3 ~ ~ north
/qisplan2 body block ~3 ~ ~ to item
```

- `to item [坐标]` 生成掉落物，默认在原地。
- `to entity [坐标] [朝向]` 生成自由实体，未提供坐标时在附近寻找空位。
- `to block <坐标> [朝向]` 需要足够的空气方块和有效支撑。
- 朝向可填 `north`、`south`、`east`、`west`，默认 `north`。指定坐标时使用命令源所在维度。转换只允许不同媒介之间进行。

## 先选宿主，再选操作

```text
/qisplan2 module <宿主> add         [目标] <模块> [衍生参数] [sleeping true|false]
/qisplan2 module <宿主> remove      [目标] <模块>
/qisplan2 module <宿主> info        [目标] [模块]
/qisplan2 module <宿主> property    [目标] <模块> <属性操作>
/qisplan2 module <宿主> composition [目标] <主模块> info
/qisplan2 module <宿主> composition [目标] <主模块> fuse <组成>
/qisplan2 module <宿主> composition [目标] <主模块> property <组成> <属性操作>
```

目标的位置固定在操作名之后。表中 `player`、`item` 的目标可省略，`entity`、`block` 必须指定。

| 宿主 | 目标 | 示例 |
|---|---|---|
| `player` | 玩家名或玩家选择器，省略时取执行者 | `/qisplan2 module player info @a[tag=test]` |
| `item` | 一名玩家的主手灵异物品，省略时取自己的主手 | `/qisplan2 module item info @p` |
| `entity` | 必填实体选择器。普通操作针对模块化厉鬼实体，`composition` 只接受单个目标 | `/qisplan2 module entity info @e[type=qisplan2:modular_ghost,limit=1]` |
| `block` | 必填已加载位置的三个坐标。多方块结构自动定位数据端 | `/qisplan2 module block info ~ ~-1 ~` |

控制台和命令方块执行 `player`、`item` 时须明确指定玩家。多人选择器按目标分别执行，每个宿主仍需满足承载和写入条件。`remove`、`info`、`property` 按目标已有模块补全，`composition … property` 只补全所选主模块已融合的组成。

## 指定初始沉睡

`add` 省略开关时，玩家驾驭默认沉睡，物品、方块和独立实体默认清醒。`sleeping` 放在模块 ID 或衍生参数之后，刷怪蛋沿用原模板。已经存在的模块用 `property` 调整。复苏达到上限的 80% 后，服务端会强制解除手动沉睡。负复苏时，即使设置为清醒也无法行动。

```mcfunction
/qisplan2 module player add @s qisplan2:ghost_eye sleeping false
/qisplan2 module item add qisplan2:ghost_eye sleeping true
/qisplan2 module block add ~ ~-1 ~ qisplan2:ghost_eye sleeping false
/qisplan2 module player add @s qisplan2:ghost_painting city sleeping true
```

## 修改属性

| 属性操作 | 主模块 | 已融合的组成 | 作用 |
|---|:---:|:---:|---|
| `intensity <非负数>` | ✓ | ✓ | 修改保存的强度基数 |
| `revival <点数>` | ✓ | — | 负值强制休眠，正值受模块上限约束 |
| `sleeping true/false` | ✓ | — | 控制手动沉睡，关闭开关仍受负复苏限制 |
| `deadlocked true/false` | ✓ | — | 控制死机，死机期间冻结复苏 |
| `custom get [路径]` | ✓ | ✓ | 查询全部可编辑数据或指定 NBT 路径 |
| `custom set <路径> <值>` | ✓ | ✓ | 写入一个 NBT 值 |
| `custom remove <路径>` | ✓ | ✓ | 删除匹配项 |
| `custom merge <复合标签>` | ✓ | ✓ | 合并 SNBT 数据，保留其他字段 |
| `custom replace <复合标签>` | ✓ | ✓ | 整体替换可编辑数据，未提供的字段会丢失 |

先用 `custom get` 核对路径。主模块数据可能包含融合清单、战斗状态和鬼域配置，改单项时优先用 `set` 或 `merge`。组成只能写自己的业务数据，不能通过 `custom` 改写共享字段。

## 示例

### 测试鬼眼

对已经驾驭鬼眼的玩家，先设为负复苏，再调到六只眼解锁的 12 点。默认上限为 100，修改其他模块时请按它自己的上限换算。

```mcfunction
/qisplan2 module player property @s qisplan2:ghost_eye revival -5
/qisplan2 module player property @s qisplan2:ghost_eye revival 12
/qisplan2 module player info @s qisplan2:ghost_eye
```

### 单独调整融合的鬼火

主模块须已承载。`fuse` 会吸收目标身上已有的同名模块，缺少时按注册初值加入。重复融合会累加强度，只改数值请用 `property`。

```mcfunction
/qisplan2 module player composition qisplan2:ghost_eye fuse qisplan2:ghost_fire
/qisplan2 module player composition qisplan2:ghost_eye property qisplan2:ghost_fire intensity 2000
/qisplan2 module player composition qisplan2:ghost_eye property qisplan2:ghost_fire custom get
/qisplan2 module player composition qisplan2:ghost_eye info
```

### 指定鬼画的存在形态

下面两条命令分别演示衍生和源头，按需选一条。`city` 是人间都市的稳定编号，显示语言或画名改变后仍可使用。

```mcfunction
/qisplan2 module player add @p qisplan2:ghost_painting city
/qisplan2 module player add @p qisplan2:ghost_painting source
```

## 播放双行题名

`/qisplan2 title <玩家> <小标题> <主标题>` 可由玩家、控制台或命令方块执行，权限等级为 2。玩家名和玩家选择器均可使用。小标题最长 32，主标题最长 64，按 UTF-16 代码单元计。小标题包含空格时用英文双引号包住，主标题可直接写到行尾。

```text
/qisplan2 title @s 鬼画 人间都市
/qisplan2 title @a "第一章 序幕" 夜幕降临
/qisplan2 title @a clear
```

题名沿用鬼画入场的音效与约 4.6 秒的动画，不触发传送。新题名替换旧题名。`clear` 仅清除本模组题名。原有入画题名仍按客户端语言显示。其他服务端功能可通过 `PacketDistributor.sendToPlayer(player, new TitleCardPayload(label, name))` 调用，文本长度须遵守同样的上限。
