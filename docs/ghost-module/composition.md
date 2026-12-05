# 父子模块与能力组合（第一阶段）

一个模块仍是一只完整厉鬼。父子关系属于**实例数据**，不会生成新的模块注册项，也不会在框架中列举厉鬼配方。

本阶段打通两条路径：父模块公开技能目录可以引用子模块的公开能力；父模块展开鬼域后，可以把有效覆盖提供给子能力声明的范围效果。现有样例是鬼雨伞的鬼雨附着到父鬼域。鬼火尚未实现，不能把当前能力组合误认为已经新增鬼火。

## 实例与数据

`GhostModuleChildren` 使用框架保留键 `qisplan2:children` 保存子实例列表。每项包含稳定 UUID 与完整 `GhostModuleData.Entry`，包括强度、复苏、沉睡、死机、自定义数据、有限力量和更深的子树。旧存档没有此键即没有子模块。模块通过 `GhostModuleContext.setCustomData` 修改业务字段时，框架保留最新子树，避免能力旧快照覆盖子实例。

`GhostChildModuleHost` 是内部实例视图，写入最终落到真实宿主的根数据。模块继续使用 `world()`、`environment()`、`targetState()`，不能检查自己是不是子视图，更不能由此反解物理宿主。物理身体占用、位置、朝向与存活状态统一使用实际宿主；子实例数据、能力刺激与力量消耗独立。

子模块不进入真实宿主顶层模块列表，不重复占用部位，也不额外叠加顶层身体属性。当前最多 8 层子路径、32 个树节点。不同子实例允许使用同一模块定义，能力寻址采用实例路径，不使用列表索引。

## 继承能力，不继承规则

注册阶段仍调用模块自身 `getAbilities()`；实例调用渠道使用 `GhostAbilityDefinitions.abilities(host, module)`。`InheritedGhostAbility` 保留原能力名称、图标、输入和公开/私有属性。执行器解析其路径后，使用子上下文进入原能力完整流水线：

```text
父技能入口 → 子实例 → 媒介检查 → 原行为 → 目标 → 结果 → 子实例结算
```

私有能力不会因为继承而变成轮盘技能。父模块和祖先的压制、子模块自身压制都能限制调用；运行中的占身体行为仍会暂停并保持占用。拆分、移除或耗尽使旧子视图失效，不会重新创建已移除实例。

子视图 `allowsRules()` 为 false；包括直接调用规则运行时在内，都不能启动它的规则。已启动能力的 `tickAbilities`、已订阅 `onAbilityEvent` 属于能力延续，仍会维护；不因此启动子 Goal 或自主开域。范围曝光专门交给下面的组合桥，避免又通过事件延续重复结算。声音来源使用子实例 UUID，手动开启的声音仍可运行，自主播放默认关闭。

## 声明可附着的范围能力

能力按需覆写 `areaBinding()`，没有声明就不会被自动铺到父鬼域。

```java
@Override
public GhostAreaBinding areaBinding() {
    return new GhostAreaBinding(
        20,
        GhostAreaBinding.Target.EACH_OCCUPANT,
        List.of(GhostRainEffect.INSTANCE)
    );
}
```

- `interval`：服务端 tick 间隔，必须大于零。
- `EACH_OCCUPANT`：对父鬼域当前有效覆盖中的每个存活生物调用一次；当前输入事实为 `GhostDomainExposureEvent`。
- `SOURCE`：按周期调用一次来源能力，输入 `ModuleTickEvent`，适合能力自行声明的范围维持开销。
- `effects`：附着到父范围的视觉声明，继续使用 `GhostDomainEffect` 客户端适配器；服务端只同步模块 ID 与能力 ID，不同步私有子数据。

`GhostAreaComposition` 复用鬼域管理器已经算好的覆盖集合，不重新扫描世界。父范围关闭、来源死亡、隔绝或对抗使目标不再有效时，效果停止。执行仍经过原能力媒介、目标路由、裁决、压制和消耗。父鬼域决定几何与局部对抗权重，子能力决定自己的效果强度。例如鬼雨仍使用鬼伞自己的强度公式，不能拿鬼眼强度覆盖它。

**当前范围提供者是父鬼域。** 子模块的鬼域操作端口映射到根父鬼域，因此继承的鬼域开关与层数操作作用于这一个共享范围，不会额外创建第二个子鬼域。父模块没有鬼域时，这个范围通路不可用。子模块自己的鬼域规则、自动化配置、分层声明与整套着色器不会自动继承。新增效果必须声明可附着契约；不会因为能力名字像“火”就自动猜测如何与其他能力组合。

鬼雨样例继承原有反噬和持续停步能力，组合不是免费移除这些限制。雨幕视觉使用父范围实际几何，球形范围也不会当成无限高雨柱处理。新增自定义视觉适配器应读取 `ClientGhostDomain.areaEffects()`，并自行遵守父范围空间裁剪。

## 调试命令

需要命令权限；融合只转移同一宿主已经存在的两个顶层模块，不凭空生成子实例。

玩家测试前应先分别驾驭两个模块；手持鬼雨伞物品不等于驾驭鬼雨伞。缺少鬼雨伞时先执行 `/qisplan2 possess qisplan2:ghost_umbrella`。

```mcfunction
/qisplan2 module player composition qisplan2:ghost_eye fuse qisplan2:ghost_umbrella
/qisplan2 module player composition qisplan2:ghost_eye info
/qisplan2 module player composition qisplan2:ghost_eye detach <子实例UUID>
```

物品把 `player` 换成 `item`，操作主手灵异物品。实体使用：

```mcfunction
/qisplan2 module entity composition <单个目标选择器> <父模块ID> fuse <子模块ID>
/qisplan2 module entity composition <单个目标选择器> <父模块ID> info
/qisplan2 module entity composition <单个目标选择器> <父模块ID> detach <子实例UUID>
```

`info` 展示完整子树。当前 `detach` 操作直接子实例，会连同其子树一起拆出；同名顶层实例已存在或承载容量不足时拒绝拆分。可以先组合一棵子树，再把它融合到另一个顶层模块形成嵌套。

鬼域同步协议版本已更新，服务端与客户端应使用相同构建。组合视觉会随登录快照恢复，效果集合变化时增量同步。

## 验证

`ModuleCompositionTest` 覆盖实例序列化、移除失败回滚、拆分完整恢复、同名子能力路径、媒介检查、刺激归属、父压制暂停、规则隔离、持续能力延续、有限力量耗尽与树深度上限。仍需在游戏中验证组合鬼雨的观感、来源死亡、退出重进和不同宿主效果。
