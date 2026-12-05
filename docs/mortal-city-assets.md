# 城市资源与配置

## 目录

配置与 NBT 分开，使用显式 `template` 关联，不再依靠文件名猜用途。

```text
data/qisplan2/
  city/the_mortal_city/
    buildings/
      residential/    公寓
      office/         办公楼
      education/      学校
      culture/        博物馆
    parts/            附属段声明，不独立生成
    widgets/          小组件声明，不参与建筑地块选取
      park/           休闲设施、遮阳圆桌
      traffic/        路灯等交通设施
      beach/          沙滩遮阳伞
  structure/the_mortal_city/
    buildings/        与上面相同分类的 NBT
    parts/            museum_addition.nbt
    widgets/          按 park、traffic、beach 同步分类的 NBT
```

每个 JSON 必须声明 `kind`（`building`、`part`、`widget`）与 `template` 资源 ID。框架启动后首次使用时扫描配置，稳定排序后加载，不需要在 Java 中注册建筑名称。旧 `city/buildings/the_mortal_city` 配置仍兼容，但不要给同一资产保留两份相冲突的声明。

维度文件 `dimension/the_mortal_city.json` 只声明生成器类型与基础地形设置，不再维护 `buildings` 名单。新增建筑只需提供对应 NBT 与本目录下的 JSON。生成器仍兼容旧存档的 `buildings` 字段，并以独立配置覆盖同 ID 的旧设置；新存档省略该字段。修改配置后需重启，已有区块不会自动重生成。

迁移声明中的 `legacy_templates` 用于把旧存档生成器里保存的资源 ID 替换为新 ID，避免迁移目录后仍读取旧路径。它不是对所有原版结构命令生效的全局别名。新建筑通常不需要这个字段。

## 建筑基础与生成策略

```json
{
  "kind": "building",
  "template": "qisplan2:the_mortal_city/buildings/education/school",
  "ground_y": 10,
  "front": "west",
  "generation": {
    "weight": 2,
    "chance": 1.0,
    "min_distance": 512
  }
}
```

- `ground_y`：与地面顶面 Y=64 对齐的模板局部高度，放置原点 Y=`64-ground_y`。
- `front`：旧的单入口写法；也可以使用下面的 `entrances`。
- `weight`：非负相对权重，默认 10。权重 0 禁用建筑。普通建筑只在能放下且面积接近的候选中比较，同时考虑占地利用率；带最小间距的地标先进行区域级组权重抽选，**不是最终生成百分比**。大型模板可能只有少量地块能容纳。
- `chance`：候选参与概率，0～1，默认 1；普通建筑按地块判定，带最小间距的地标以 weight×chance 参与前置组抽选。仍须满足尺寸与最小间距，不能当成最终生成百分比。完整与降级方案共享分组。
- `min_distance`：同类建筑占地中心之间最小水平欧氏距离，默认 0，范围 0～2048 格。跨规划区域生效，负坐标和区块生成顺序不影响结果。
- `group`：可选的同类 ID，默认使用模板资源 ID。同组共享间距约束；组内不同声明采用最大的间距。组合建筑与自己的降级方案自动共享分组。

学校暂定权重 2、间距 512；博物馆权重 1、间距 768；其余建筑权重 10、间距 0。可直接调整 JSON。

间距采用确定性候选与邻区优先级裁决。每片规划区域先至多预留一座带最小间距的地标，普通建筑抽中则不预留。地标被拒绝后，整块用地重新横纵拆分，用多个普通建筑与内部道路填补，不保留原来的大框；没有适合候选的余量作为绿地或铺装。不会读取已经生成的区块，也不会为了检测间距加载邻区；优先级算法保证不冲突，但不保证尽可能密集地放满每一个稀有建筑候选。

## 多入口

```json
"entrances": [
  { "side": "east", "role": "main", "offset": 0.5, "width": 5 },
  { "side": "north", "role": "secondary", "offset": 0.5, "width": 3 },
  { "side": "west", "role": "path", "offset": 0.5, "width": 3 },
  { "side": "south", "role": "through", "offset": 0.5, "width": 3 }
]
```

提供 `entrances` 后覆盖旧 `front`，必须恰好一个 `main`。`side` 是模板原始方向，随结构旋转；`role` 区分主入口、次入口、小路、穿行侧，主入口决定优先朝向，其余入口也接路。`through` 不会打穿模板内部墙壁。

`offset` 为沿边从小坐标到大坐标的比例，范围 0～1，默认 0.5：南北边沿 X，东西边沿 Z。`width` 为外部接路步道宽度，主入口默认 5，其余默认 3，允许 1～32。未提供精确门洞坐标时，中点只是占位值，需要作者自行调整。框架只在模板边界与地块边界之间铺接路步道。

## 博物馆与附属段

博物馆主配置：`buildings/culture/museum.json`；附属段配置：`parts/museum_addition.json`。

```json
"parts": [
  {
    "template": "qisplan2:the_mortal_city/parts/museum_addition",
    "attach": "north",
    "optional": true
  }
]
```

目前支持一个主段附接一个子段，方向为 `north/south/east/west`，贴边居中。暂不支持多级嵌套、多个附属段、额外缝隙或旋转偏移，错误配置会明确报错。

主馆 125×31×210，附属馆 125×12×68。北侧拼接后组合占地 **125×278**：主馆局部 Z 偏移 68，附属馆 Z 为 0，两者边界相接。这里的 north 是原始模板方向；整体旋转后附属馆也会转到相应世界方向，不会永远放在世界北方。各段独立使用自己的 `ground_y`，当前都为 2，即底部对齐。

`optional=true` 会产生完整方案和仅主馆方案。完整方案能放入当前地块时优先保留完整方案；不能完整放下时，才允许仅生成主馆。两种方案仍是一座博物馆，共享权重、候选概率和间距，附属馆不会独立抽签生成。`optional=false` 时不提供仅主馆方案。可选指布局空间不足，**不吞掉 NBT 丢失、配置错误或读取异常**。

各子段保持独立切片，不复制合并巨大 NBT。对外入口从各段外边界汇总，内部接缝上的入口不接到外部道路；模板内部通道仍由建筑作者提供。

## 小组件

```json
{
  "kind": "widget",
  "template": "qisplan2:the_mortal_city/widgets/park/roadside_shaded_round_table",
  "ground_y": 1,
  "front": "south",
  "placement": {
    "chance": 0.45,
    "min_count": 4,
    "max_count": 5,
    "gap": 3,
    "clearance": 2
  }
}
```

该组件实际尺寸为 5×5×5。每块地先选择一种组件，再按 chance 尝试生成**一排**，4～5 个，间隔 3 格，与建筑、入口通道和地块边界保留 2 格。空间不足时不放，绝不超出配置上限。多个组件类型也不会各自再叠加一排。

只使用地块边缘、建筑占地之外的余量，组件底部及周围一格保留铺装；不会把 NBT 内部空气、屋顶、马路、人行道或花坛当空位。入口通道按矩形保护带避让。组件按统一切片流程生成，跨区块不会重复生成。

布局变化后需重启并重置测试维度或使用新世界，不能靠重新加载旧区块自动更新。

## 沙滩组件

组件的 `placement.habitat` 默认为 `city`，继续使用地块边缘成排摆放。设为 `beach` 后改为海滩散布：每个 24×24 候选格最多一个组件，格内随机偏移、四向旋转，三款遮阳伞均为 5×5，`ground_y: 0`。框架会读取真实 NBT 尺寸。

```json
{
  "kind": "widget",
  "template": "qisplan2:the_mortal_city/widgets/beach/beach_parasol_red",
  "ground_y": 0,
  "front": "south",
  "placement": { "habitat": "beach", "chance": 0.65 }
}
```

`chance` 是候选概率，并非每块沙滩的覆盖率。沙滩组件必须完全处于干燥海滩，包含一格外围缓冲的占地必须同高；目前只使用整格顶面的平台，以免 NBT 方块无法贴齐半格地表。组件不会改变沙滩坡度，也不会进入城区与河流桥面。`min_count/max_count/gap/clearance` 为城市成排组件参数，沙滩散布不使用它们。大于 16×16 的沙滩组件暂不参与散布。

## 路网与斜路临街偏好

斜向变化由城市路网统一决定，建筑配置不会在建筑旁额外创建道路。每六个规划区域组成一个走廊单元，按世界种子选择横向、纵向或保留直路；相邻节点成组移动，让少量干道连续偏转后接回直路，避免各节点独立摇摆。共享端点保证跨区连接。

主干道与集散路使用走廊映射；内部支路保持世界坐标正交。框架先求斜边街区中的最大轴对齐内接矩形，再按真实 NBT 尺寸紧凑划地，支路端头延伸到真实街边。不再把最坏剪切余量附加到每一栋建筑。边缘三角余地暂保留草坪，NBT 只平移和四向旋转。

餐厅 `wc_donalds` 默认权重为 3、同类最小间距为 384 格，作为有限数量的商业点参与候选，不进入普通填空池。当前每个规划区域最多预留一个需间距限制的建筑候选，随后仍要通过跨区域距离裁决；不能用餐厅重复切分所有狭窄余地。

```json
"road_alignment": {
  "preferred": { "sides": ["west", "east"], "direction": [1, 5] },
  "fallback": "orthogonal",
  "remaining_space": "grass"
}
```

`direction` 是模板局部 `[dx,dz]`。`corporate_campus` 的上述偏好表示局部西/东侧适合 1:5 斜街，匹配时优先选择对应四向旋转；旋转九十度后可以匹配横向斜街。匹配按区域道路方向取近似值，并非承诺两侧道路与建筑边界逐格完全平行。不匹配时 `orthogonal` 允许使用普通完整矩形方案，不会为建筑另修一对斜路；`none` 则跳过不匹配区域。

当前仍使用矩形 NBT 的完整保护范围，未引入可裁切多边形建筑。路网几何、建筑选址及组件检查不读取邻区块。更换算法后既有区块不会重新生成，旧新路网交界可能断开，完整验收建议使用新都市。

## 路灯资源与道路生成

配置与结构均按 `widgets/park`、`widgets/traffic`、`widgets/beach` 分类。配置递归扫描，文件夹不决定生成行为，仍以显式 `template` 与 `placement` 为准。旧组件 ID 随此次目录迁移更新；已生成的方块不受影响，手动 `/place template` 或外部资源包需使用新路径。

四款路灯位于 `widgets/traffic`，已启用 `placement.enabled: true`。存在 `road_attachment` 的组件由专用道路规划器处理，不加入空地组件池；关闭 enabled 可禁用该路灯。小路使用 small_road，宽路使用 road 并按道路稳定选择一个款式、两侧成对朝向车道；corner 用于骨干路转角。

| 模板 | 尺寸 | ground_y | 杆位 anchor | 朝向 | 用途 |
|---|---|---|---|---|---|
| streetlight_0 | 1×7×1 | 0 | [0,0,0] | south（占位朝向） | 小路单灯 |
| streetlight_1 | 5×25×5 | 1 | [2,1,2] | south、west | 转角双向灯 |
| streetlight_2 | 1×18×4 | 1 | [0,1,0] | south | 道路两侧成对布置 |
| streetlight_3 | 7×17×1 | 1 | [4,1,0] | west | 道路两侧成对布置 |

`size` 是已核对的模板尺寸说明，生成器实际仍从 NBT 读取尺寸。`road_attachment` 由交通摆放器读取：`anchor` 使用 NBT 零起始局部 [x,y,z] 坐标，表示地面以上杆身底部；`facing` 列出灯臂方向；`usage` 为 small_road、corner 或 road；`arrangement` 为 single、corner 或 paired。旋转时同时变换杆位与主朝向，不以包围盒角点充当杆位。当前 corner 对应 south/west 双臂模板；facing 数组与 arrangement 是形态说明，生成器按 usage 选择既定摆放方式，暂不解释任意灯臂组合。

1～3 号模板含一层地面，使用 ground_y=1 将杆底放到地面顶面；0 号无地面层，使用 0。3 号的杆位以实际 NBT 为准，是 [4,1,0]。两侧成对意指旋转模板使灯臂朝向对应车道，不是将两个模板按原朝向复制。

`placement.spacing` 是沿道路的采样间距，范围 16～256 格；默认小灯 32、其他直路灯 64。两侧共用同一采样节距。路口附近跳过直路灯，仅在合适的人行道转角放置转角灯；地形、建筑或杆位检查失败时跳过候选，因此实际间距可能变大。斜路灯的落点随路网映射，NBT 仍仅支持四向旋转，不任意旋转方块模型。

交通 NBT 加载时剔除 ground_y 以下的地面层、空气、结构空位和短草。完整灯具占地须适合陆地、避开建筑，杆位须落在人行道上；河桥暂不布灯。模板沿用逐区块裁切放置，所有候选由种子及道路坐标决定。

## 程序化公园与运动设施

公园本体不使用 NBT。`MortalCityParks` 在 128×128 的固定规划片区中，逐格排除建筑、道路、建筑入口、既有装饰和非城市地形，将四格空间单元组成连通绿地。小块不强塞设施；较大空间规划环路、弯曲主径、最高四格草坡、成片花带、树丛、座椅和庭院灯。活动区至少需要连续且有缓冲的 40×36 格空地，内部场地为 32×28 格。

运动设施使用 `placement.habitat: "park"`，不参与普通空地成排摆放。`placement.role` 支持 `table_tennis`（活动区两张）与 `horizontal_bar`（每个声明一组）。三个新模板均 `ground_y: 0`：table_tennis_table 为 5×3×5、south；horizontal_bar_0 为 9×5×1、north；horizontal_bar_1 为 6×5×1、north。占地尺寸实际读取 NBT，场地放不下的设施跳过。所有设施共享平地基础，保留运动空间，NBT 中的空气不清除周围景观。

公园按空间片区而非生成区块缓存，最多保存 128 份规划。只写当前区块，树冠和设施跨区块各写自己的切片；不读取邻区块地形，也不扫描已加载实体。当前是可用空地中的程序化社区公园，并非复制参考图：树形为程序生成的橡树/白桦变体；没有山顶亭、水景或跨规划片区的统一大型园区。规划边缘地形回落至平地，不改动海滩。
