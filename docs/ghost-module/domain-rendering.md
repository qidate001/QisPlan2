# 鬼域渲染与效果

[返回开发指南目录](../ghost-module-development.md)

#### 独有效果怎样扩展

`GhostDomainEffect` 是开放接口，**不是框架枚举，也不是一组雨、雪、雾开关**。效果声明必须是服务端安全的数据，不得引用 `Minecraft`、`ShaderInstance` 等客户端类。

当前鬼伞的声明组合为：

```java
List.of(
        new GhostDomainAtmosphere(.12F, .12F, .12F, .45F, .10F, .85F, 0, 0, 0),
        GhostRainEffect.INSTANCE
)
```

大气和降雨各有自己的实现；自定义着色器仍是可选扩展：

| 声明 | 客户端适配器 | 负责内容 |
| --- | --- | --- |
| `GhostDomainAtmosphere` | `DomainAtmosphereAdapter` → `DomainAtmosphereRenderer` | 合成颜色、雾密度与染色参数；多空间共用后处理 |
| `GhostDomainShaderEffect` | `StandardDomainShaderAdapter` → `ModuleGhostDomainRenderEffect` | 加载 Shader、筛选所属模块的域、绑定标准纹理与参数、交给总管线绘制 |
| `GhostRainEffect` | `GhostRainClient` → `GhostRainRenderer` | 鬼雨专属雨柱、雨声、事件监听和清理；当前雨柱实现使用圆柱几何 |

新增一个独有效果的完整路径为：

1. 在该效果所属模块的包中创建实现 `GhostDomainEffect` 的 record 或类，声明它自己的参数；无参数效果可像 `GhostRainEffect` 一样用单例 enum。
2. 在客户端包实现 `GhostDomainClientEffect<你的声明类型>`。`install(moduleId, definition)` 负责安装该效果；需要 Shader 时覆盖 `registerShaders(event, definition, loaded)`，需要世界渲染、声音或粒子时在自己的适配器中安装相应事件。多模块共享同一监听器时必须防止重复注册，退出世界时清理表现状态，参照 `GhostRainClient`。
3. 在 `QisPlan2Client` 的客户端效果绑定区添加一次 `GhostDomainClientEffects.register(声明类型.class, 适配器)`，位置在 `installModules()` 之前。这里注册的是一种声明的客户端实现，不是再注册厉鬼或鬼域。其他模块复用此效果不必再次注册适配器。
4. 模块在 `domainDefinition().effects()` 中提出该效果。`GhostDomainClientEffects.installModules()` 自动读取所有模块的效果列表；未绑定客户端实现会明确报错，不会静默忽略。匹配采用声明的精确运行时类型。

新增第十种独有效果时，仍只增加该效果的声明、实现和一次客户端绑定，不修改 `GhostDomainDefinition`、`ModuleGhostDomains` 或总渲染管线。影响服务端世界的效果应继续声明为模块能力，通过语义事实或持续能力入口调用，不能藏进客户端效果。

#### 颜色、融合与大气合批

当前鬼眼、鬼雾、鬼伞的屏幕表现选择 `GhostDomainAtmosphere`。声明仍属于鬼域形态的 `effects()`，不增加具体厉鬼开关，也不涉及宿主。

```java
// RGB、基础染色、每级染色增量、染色上限、每点强度雾密度、噪声比例、内边界柔化距离
new GhostDomainAtmosphere(.78F, .80F, .80F, 0, 0, 0, .045F, 1, 12)
```

- RGB 使用 0～1 色值。`GhostDomainPalette` 在色轮上按饱和度加权混合色相，饱和度取最大值、明度相乘，结果与组件顺序无关。纯白不争夺色相，近黑压暗亮度；红色与青绿色可自然混成金色。纯黑仍会令结果全黑，鬼伞用 `.12F` 近黑保留细节。恰好抵消的互补色退化为灰色。
- 同一融合空间的染色透射率相乘，雾密度相加，噪声与柔化距离取最大值。密度中的强度暂沿用 1～20 的视觉钳制，不影响服务端真实强度。
- 同一空间的所有大气组件只做一次空间积分及颜色输出。单个或五个鬼眼、鬼眼融合鬼雾，都由同一个批量效果渲染；每批最多 32 个空间，超出继续分批，没有悄悄丢弃鬼域的数量上限。
- 每批仅复制一次当前屏幕颜色；深度与隔绝身份整帧共用。世界射线每像素重建一次，逆矩阵每帧在 CPU 求解一次；空间分段由整批共用，仍按真实球体/圆柱、对抗扣除和隔绝身份积分。
- 缓存组合声明、光学参数及 GPU 纹理；参数未变化不上传，关系未变化不重建扣除矩阵。不能跨帧缓存最终画面，因为摄像机、遮挡深度、雾噪声与开合动画都会改变。
- 鬼雨几何、声音及其他独特效果仍由各自适配器处理。任意 `GhostDomainShaderEffect` 不会自动拼接 GLSL，继续走独立后处理；想参与合批的大气应选择上述参数声明。

#### 标准着色器前缀到底由谁实现

前缀现在只属于可选效果 `GhostDomainShaderEffect(shaderId, uniformPrefix)`，不再是 `GhostDomainDefinition` 的字段，也不是所有效果必须遵守的约定。

调用链与代码位置是：

1. **模块提出声明**：例如自定义效果使用 `new GhostDomainShaderEffect(ID, "ExampleMist")`（内置大气已经改走合批声明）。
2. **客户端绑定声明类型**：`QisPlan2Client` 将 `GhostDomainShaderEffect.class` 绑定到 `StandardDomainShaderAdapter`。
3. **加载资源**：`QisPlan2` 的 Shader 注册事件调用 `GhostDomainClientEffects.registerShaders(event)`，后者委托 `StandardDomainShaderAdapter.registerShaders` 加载声明中的资源 ID。共享的 Shader ID 每次资源重载只加载一次。
4. **安装表现**：`StandardDomainShaderAdapter.install` 创建 `ModuleGhostDomainRenderEffect(moduleId, shaderId, prefix)`；模块 ID 用于筛选鬼域，Shader ID 用于查资源，两者不能混用。
5. **设置参数并绘制**：`GhostDomainRenderPipeline` 准备公共输入，随后调用效果的 `setupSamplers` 和 `setupUniforms`；真正拼接前缀、写参数的是 `ModuleGhostDomainRenderEffect`。管线不识别鬼眼、鬼雾或鬼雨。

以上实现位于 `ghost/domain/client/renderer/`；公共声明位于 `ghost/module/domain/`。标准适配器遵守以下资源契约，其中 `P` 为声明的前缀：

| 输入名称 | 数据来源 | 负责实现 |
| --- | --- | --- |
| `DiffuseSampler` | 场景颜色 | 总渲染管线 |
| `MainDepthSampler` | 复制的主场景深度 | 总渲染管线 |
| `P + RegionIdentity` | 灵异隔绝空间身份纹理 | `ModuleGhostDomainRenderEffect.setupSamplers` |
| `P + ProjMat` / `P + ModelViewMat` | 当前投影矩阵 / 已捕获的世界模型视图矩阵 | `setupUniforms` |
| `P + CameraPos` | 相机世界位置 | `setupUniforms` |
| `P + DomainCenter` / `DomainRadius` | 鬼域中心 / 客户端平滑后的范围 | `setupUniforms` |
| `P + DomainActive` / `DomainLayer` / `DomainStrength` | 启用值 1 / 层数 / 鬼域强度 | `setupUniforms` |
| `P + Time` | 世界时间秒数，按一天循环 | `setupUniforms` |
| `P + SourceRegion` | 来源空间身份；开放空间为 0，否则编码为 `(regionIndex + 1) / 256` | `setupUniforms` |

标准适配器要求 Shader 声明 `P + RegionIdentity` sampler；其他未使用的 uniform 可省略。矩阵、向量与标量的类型和数量必须与代码一致，参照 `ghost_mist.json`。不要通过其他 uniform 是否存在来猜测 sampler。新的专属 sampler 或参数布局应由自己的 `GhostDomainClientEffect` 和 `GhostDomainRenderEffect` 实现，在各自的 `setupSamplers/setupUniforms` 中绑定，不向总管线加入模块名称分支。

#### 从现有 Shader 构建自己的资源

要让上面的示例使用自己的雾气资源，可按以下步骤完成，不需要修改通用 Java 渲染代码：

1. 将 `src/main/resources/assets/qisplan2/shaders/core/ghost_mist.json`、`ghost_mist.vsh`、`ghost_mist.fsh` 复制为同目录下的 `example_mist.json`、`example_mist.vsh`、`example_mist.fsh`。
2. 将 JSON 中 `vertex` 与 `fragment` 的资源 ID 改为 `qisplan2:example_mist`。
3. 在这三个新文件内将 `GhostMist` 参数前缀统一替换为 `ExampleMist`。不要改公共输入 `DiffuseSampler`、`MainDepthSampler` 或顶点属性 `Position`。JSON 的 sampler/uniform 名称必须和 GLSL 完全一致。
4. 将模块声明改为 `new GhostDomainShaderEffect(ID, "ExampleMist")`，然后修改新 `.fsh` 中颜色、噪声等视觉计算。保留已有深度、鬼域边界和空间身份判定，可避免效果穿透隔绝边界或影响全屏。
5. 在资源重载或重新启动客户端后验证。模块、Shader 与语言资源都已接通，不需要额外调用旧的逐鬼域 `register()`。

这种方式复用的是标准输入绑定。若自己的效果完全不使用此参数约定，声明自定义 `GhostDomainEffect` 并实现独立适配器即可，不能为了省事给标准前缀适配器不断增加专属判断。

## 空间对抗与隔绝遮罩

标准效果通过 `DomainConflictGeometry / DomainConflictCuts / DomainConflictCount / DomainConflictIndex` 使用共享的实际领地结果。公共 GLSL 沿球体/圆柱交点分段积分，内域扣除外域区段，同源不削弱彼此。不要在效果中仅按相机所在域关闭整个屏幕的另一种效果。

共享导入必须带资源命名空间，例如 `#moj_import <qisplan2:domain_conflict.glsl>`。无命名空间会被解析到 minecraft，不能依赖“与当前 shader 同目录”推断模组命名空间。

隔绝 Region Identity 与 Stencil 都使用 `isolation_visibility.glsl`：外部观察需有实际可见表面落在区域边界附近，不能只因视线穿过远处未绘制的区域就遮掉天空；相机位于区域内时保持保护。该判断只影响画面，不改服务端隔绝规则，也不强制加载区块。

运行 `gradlew.bat domainShaderTest --offline` 可通过游戏预处理器和 NeoForge 实际导入解析，在隐藏 OpenGL 上下文中验证着色器与隔绝像素。它不能替代游戏内多鬼域、区块卸载与内外视角的实测。


### 公共 GLSL 片段的导入

公共片段放入 `assets/<命名空间>/shaders/include/`，使用绝对导入：

```glsl
#moj_import <qisplan2:domain_conflict.glsl>
```

不要对带命名空间的公共片段使用双引号相对导入。某些兼容层会为相对导入再次补全
当前着色器的命名空间，形成 `qisplan2:qisplan2:...` 的非法资源路径。
绝对导入由资源系统从 `shaders/include/` 查找，无需判断安装了哪些模组。


### 可合批的体积火幕

鬼域形态的 `effects()` 可组合 `GhostDomainAtmosphere`（颜色）与 `new GhostDomainFlames(1F, .22F, 1F)`（亮度、空间频率、流动速度）。火幕是通用表现，不判断模块 ID；只有火焰而无需染色、雾气时，将大气的 tint/density 设为零。

火幕与雾、染色共用 `DomainAtmosphereRenderer`；每空间三列 RGBA 参数，融合不增加全屏绘制。每个有效空间片段固定六个采样，边界通过渐隐和噪声打散，亮核与宽辉光直接合成，不创建额外模糊帧缓冲。它是自发光外观，不是会更新世界光照的动态光源。

`GhostDomainTargetVisuals` 使用已缓存的有效覆盖集合，十 tick 错峰发射全亮目标火舌，混色与天空一致。每域每次最多二十四个目标、每维度每 tick 一百九十二颗粒子，目标轮转并保留原版观察距离限制；不会遍历世界实体。粒子不设置原版燃烧状态，不烧地形或额外扣血。压制仍由 `GhostSuppressionAura` 维护，与客户端粒子预算无关。

方块外观通过客户端 `ClientLevel.doAnimateTick` 已有的邻近采样追加，绝不主动扫描世界。每 tick 最多检查二百五十六个采样点、发射二十四颗粒子；空间归属和隔绝身份均参与过滤。静态方块用 `PositionedGhostBlockHost` 临时绑定坐标，仍共享不可变定义；地毯、草丛接触与通用方块交互因此都能接受同位置鬼域的压制。

内置鬼火参考：`implementation/fire/GhostFireModule.java` 与 `GhostFireModuleDomain.java`。初始强度暂定 30、半径 48、默认三级不分层；复苏时自动展开。对域内承载宿主采用有效强度 100% 的常态压制，玩家主动能力为开关鬼域，形态声明源头存在。使用原有注册表、刷怪蛋列表、融合与面板，无独立厉鬼实体或组合配方。


### 融合效果的所在层

`GhostAreaEffectRef` 携带组成的 `maxLayer`，可通过 `activeAt(layer)` / `effectsAt(layer)` 查询。客户端在引用列表变化时缓存十层表现，`ClientGhostDomain.areaEffects()`、`atmospheres()`、`flames()`、`palette()` 均返回当前摄像机所在层的切片。自定义渲染器应使用这些入口或 `hasComponent`，不能以域的主模块 ID 作为回退而重新启用被层数过滤的效果。鬼雨、标准着色器和目标火焰均遵守同一限制。
