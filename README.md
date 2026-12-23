# Shutterbug 相机

> Shutterbug - Photography & Sharing Plugin For Minecraft

把望远镜变成一台相机：手持 Camera 右键进入取景，原地站定调好四个转盘，再右键按下快门，
一张真正的地图画就冲洗出来了 —— 可以拿在手里、挂上墙、存进箱子，重启服务器也还在。
嫌地图的 128 像素不够清楚，还可以把同一张照片渲成 256 像素的画芯挂到墙上，靠数据包同步，不用外挂资源（见 §7）。
冲印完聊天里会问一句 `Photo #N is ready.`，点一下就能给这张照片起个英文短名，之后物品丢了也能按名字取回（见 §4）。

目标版本：Paper `26.3` 与 `26.4.1`（`api-version: '26.3'`），Java 25。

---

## 1. 安装

```bash
# 在插件项目目录下
gradle jar            # 产出 build/libs/Shutterbug-1.0.0.jar
```

把 jar 丢进服务器的 `plugins/`，启动后即可在 `plugins/Shutterbug/` 看到自动生成的
`config.yml`、`palette.yml` 和相机材质包目录。

### 版本兼容

插件**按最低支持版本编译**：依赖 `io.papermc.paper:paper-api:26.3.build.277-stable`，
`plugin.yml` 里写 `api-version: '26.3'`。Paper 只会拒绝 api-version 比服务端新的插件，
所以同一只 jar 在 26.3 与 26.4.1 上都能装；反过来若拿 26.4 的 API 编译，26.3 服就会在运行期缺方法。

两条版本线的 API 字节码都是 class major 69（Java 25），工具链必须用 JDK 25。

想针对更新的 API 重新校验，传属性即可，`api-version` 会跟着走：

```bash
gradle build -PpaperApi=io.papermc.paper:paper-api:26.4.1.build.83-alpha -PapiVersion=26.4
```

构建环境（本机）：

| 项目 | 值 |
| --- | --- |
| Gradle | `D:\Dev\gradle-9.9.2` |
| JDK | `D:\Dev\jdk-25.0.5.1+2`（toolchain 也会自动解析） |
| GRADLE_USER_HOME | `D:\Dev\gradle-home` |
| 编码 | `-Dfile.encoding=UTF-8`，`options.encoding = "UTF-8"` |
| 真机验证 | `tools/live-test.mjs` 驱动无头 Paper，命令走 stdin |


---

## 2. 相机物品

相机的本体就是 `SPYGLASS`（可换成任意物品，见 `crafting.base-item`），但原版的味道被剥掉了：

- 名称固定显示金色的 `Shutterbug 相机`（词条 `item-name`），lore 两行写明当前相机的焦距、视距、相框；名字与 lore 都显式关掉斜体
  （`CameraItems.upright`），原版那条蓝色的「无法破坏」提示用 `TOOLTIP_DISPLAY` 隐藏组件收掉了，界面只留灰、灰黑、绿、金。
- 取景结束（拍下或退出）时，转盘档位会写回相机本体：数值进 `shutterbug:` 标签（改名前打标的旧物品也认），指针进 `dial_*`，
  lore 同步刷新。下一次举起同一台相机，就从上次的位置继续。
- **是不是相机只看物品身上的标签**：`CameraItems.resolve` 先问 `shutterbug:camera` 在不在（改名前打标的旧物品仍算），
  `cameras:` 段里列出的材质只提供默认参数，不会把裸物品变成相机。所以 `/give @s spyglass` 拿到的
  普通望远镜右键照常缩放、进不了取景、也拍不出照片；要相机就 `/photo give` 或按下面的合成表做。
- 相机右键不再缩放 —— `PlayerInteractEvent` 里 `useItemInHand` 与 `useInteractedBlock` 双双 `DENY`，
  只对挂了标签的物品生效。
- 带相机数据的本体不可合成、不可拆解（`crafting.lock-camera-recipes`）：`PrepareItemCraftEvent` 里，
  只要合成格里有任何一件物品挂了 `shutterbug:camera` 标签，或产出带标签而配方不是 `shutterbug:camera`，结果置空；
  `PrepareInventoryResultEvent`（铁砧、砂轮、锻造台）上半区出现带标签的物品时同样置空，防止绕过配方改名或合并。
  原版望远镜合成不受影响，紫水晶片 + 铜锭照常出望远镜。
- 不可损坏，挂了 `shutterbug:camera` 的 PDC 标签，相机参数（fov、reach、frame、exposure 等）都写在标签里，
  所以"哪把相机"是数据，不是代码分支。
- 独立贴图：`ItemMeta.setItemModel(NamespacedKey)` 指向自带材质包里的模型定义。

### 两种模式

`config.yml` 顶层的 `mode` 决定相机身份怎么认、地图从哪儿扣：

- `realistic`（默认）就是上面这套 —— 相机必须是插件打过标签的那件物品，`shutterbug:camera` 合成表开着，
  扣地图时背包里任意一张空地图都算。
- `vanilla` 让一把**普通望远镜**直接当相机用：`cameras:` 段里写到的材质不用打标就能取景拍摄，
  参数全部来自那一段配置；相机合成表在这个模式下会自动撤掉（控制台记一行
  `Camera recipe not registered - mode is vanilla, so the base item shoots as it is`），
  扣地图只认**副手**那张 —— 主手举望远镜、副手拿地图这个动作本身就是全部前置条件，背包深处的地图不会被误扣。

取景、转盘、冲洗这两条链路在两种模式下完全共用，切换只是读一个配置项，
`/photo config mode vanilla` 当场生效并立刻重挂/撤掉配方，不需要重启。

### 合成表

```
I S I
I M I
I O I
```

`I` 铁锭、`S` 望远镜、`M` 地图、`O` 侦测器。图案与钥匙都在 `crafting:` 段里，改配置就能换配方。

---

## 3. 取景玩法

1. 主手（或副手，看 `allow-offhand`）拿 Camera，背包里至少一张**空地图**。
2. **右键**进入取景：播放望远镜展开音效，弹出金色标题「取景模式」+ 副标题的转盘条，
   动作栏持续显示当前档位，同时人被钉在原地（`PlayerMoveEvent` 只允许转向，`tick()` 还会兜底拉回锚点）。
   鼠标环视完全自由。
3. **W/A/S/D 任意一个键 = 轮换到下一个设置项**。按下沿触发：同一个键必须松开再按才算第二次，
   长按顶住身体不会把面板刷过去。实现方式是 `PlayerInputEvent` 加上每 tick 轮询
   `Player#getCurrentInput()`，在 `Session.down[4]` 里记住上一次的按键状态。
4. **左键**调节当前高亮那一项的值；**潜行 + 左键**反向调。换转盘是按钮点击音（`UI_BUTTON_CLICK`，
   音高 `1.0 + 转盘序号 * 0.16`，六个转盘一路升上去），调数值是沙盒音阶，两种操作在耳朵里分得开。
5. **右键**按下快门：消耗一张空地图，退出取景，按 `develop-ticks` 延时冲洗，
   成品 `FILLED_MAP` 直接进背包（背包满则按 `drop-if-full` 掉在脚下）。
   快门瞬间放 `FLASH`（26.x 起这个粒子必须带 `Color`）加一团 `POOF`，音效是猫嘶 + 鳕鱼受惊，音量 2.4；
   冲印完成再放 `HAPPY_VILLAGER` 与 `POOF` 并敲一下紫水晶铃音。六个转盘的位置在这一步一并写回相机。
6. 退出方式：Q（丢弃键）或 F（副手交换键）—— 原版协议里**没有 R 键的上报**，
   服务端永远收不到 R，所以用这两个可见的键代替；想在客户端用回 R，
   在控制设置里把 Drop Item / Swap Offhand 改绑到 R 即可。命令、超时（`max-seconds`）、
   放下相机、下线同样会退出且不扣地图。

六个转盘的中文名是「焦距 / 曝光 / 颗粒 / 相框 / 生物 / 色彩」（`view:` 段可增删档位与标签，标签与转盘名都会过语言表）：

| 转盘 | 含义 | 默认档位 | 落地方式 |
| --- | --- | --- | --- |
| 焦距 | 视野角度 | 70 / 45 / 26（广角 / 标准 / 望远） | 写进 `CameraSpec.fov`，同时挂一个**无图标、无粒子**的速度或缓慢效果（`ambient=true, particles=false, icon=false`）来撑开/收窄玩家视野，这是服务端能做到的最接近变焦环的东西 |
| 曝光 | 曝光倍率 | 0.82 / 1.0 / 1.32 | 参与 `ShutterbugFilm.grade` 的亮度乘子 |
| 颗粒 | 每条光线覆盖的像素 | 1 / 2 / 3 | 采样步长，越大越马赛克 |
| 相框 | 出片样式 | white / plain / slide | 白框、无边、幻灯片三种地图排版 |
| 生物 | 这一张要不要把玩家和生物画进去 | 入镜 / 空镜 | 关掉时 `WorldCapture` 根本不查实体，`SceneRayTracer` 走原来的方块路径；打开时实体按盒子进射线，见 §9 |
| 色彩 | 出黑白还是彩色 | 彩色 / 黑白 | `CameraSpec.colour` 为假时 `grade` 传 `saturation=0` 且 `warmShift=0`（暖色偏移会给黑白染上黄调），地图与高清画芯两条出片路径都走这一档 |

动作栏只留移动键当前所在的那一档：档名绿色、取值白色粗体，后面跟黄色的操作提示，
形如 `曝光 增亮  W/A/S/D 切换设置项 / 左键 调整数值 / 右键 拍摄 / Q 或 F 退出取景`。
六个档位不再并排显示 —— 英文标签下整条会顶出屏幕两侧，其余四档按一次 W/A/S/D 就切到；
进取景时那条标题的副标题也是同一行。

---

## 4. 命令与权限

| 命令 | 权限 | 作用 |
| --- | --- | --- |
| `/photo give [物品] [数量]` | `shutterbug.give` | 领取 Camera（默认望远镜本体） |
| `/photo shoot` | `shutterbug.shoot` | 不进取景，直接按一次快门 |
| `/photo dump [世界 x y z yaw pitch]` | `shutterbug.admin` | 离线渲染一张照片到 `plugins/Shutterbug/dump/*.png`，玩家或控制台都能用 |
| `/photo sample` | `shutterbug.admin` | 沿准星走一条射线，报告第一个不透明方块的材质、取样颜色与类型 |
| `/photo list [页]` | `shutterbug.shoot` | 分页看库存照片 |
| `/photo name <编号或名字> <新名字>` | `shutterbug.name` | 给照片挂一个英文短名，之后就能按名字检索；占用中的名字会被拒绝 |
| `/photo find <名字或编号>` | `shutterbug.shoot` | 查一条记录，确认画面数据还在，并给一行可点击的重新冲印 |
| `/photo print <编号或名字>` | `shutterbug.give` | 把已有照片再冲印一份 |
| `/photo hd <编号或名字>` | `shutterbug.give` | 按 `hd.size` 重渲一张高清画芯，写进数据包并挂到前方墙上 |
| `/photo hdpack` | `shutterbug.admin` | 补写画芯数据包，打印目录、槽位数、数据包列表与注册表状态 |
| `/share` | `shutterbug.share` | 把手上的物品分享到聊天，别人点击那行文字即可查看 |
| `/gallery` | `shutterbug.gallery` | 打开画廊（箱子 GUI），看别人上架的作品、点赞、拷贝、下架 |
| `/gallery push` | `shutterbug.gallery` | 手持照片把这张照片挂上画廊，受 `gallery.daily-push-limit` 限制 |
| `/photo view <分享号>` | - | 分享文字被点击时走内部命令，打开展示界面 |
| `/photo pack` | `shutterbug.admin` | 重新导出 `camera-pack.zip` 并打印 sha1 |
| `/photo info` | `shutterbug.admin` | 快门数、队列、库存、取景人数、上次采样/渲染耗时 |
| `/photo language [en\|zh\|<语言码>]` | `shutterbug.admin` | 查看或切换界面语言，切换会记住（写 `plugins/Shutterbug/language.txt`） |
| `/photo config [key] [value]` | `shutterbug.admin` | 不带参数列出全部 `key: value`（分页），带 key 查一项或展开一段，带 value 改写并即时生效 |
| `/photo reload` | `shutterbug.admin` | 重载 `config.yml` 与 `palette.yml` |

别名 `/photo` 另名 `/photography`、`/polaroid`、`/pa`；`/share` 另名 `/photoshare`，也可以写 `/photo share`；
`/gallery` 另名 `/photogallery`。

### 配置指令

`/photo config` 覆盖 `config.yml` 的**每一个**键，包括 `gallery.daily-push-limit`、`hd.size`、`look.*`、`capture.*`
这些后来加的项，因为它不认白名单、只认文件本身：列表时把 `config.yml` 里写出来的键和 jar 内置默认层的键合并（Paper 把 jar 里的
`config.yml` 当默认值层，只写了部分键的老文件也能列全新版），`key.` 前缀命中的是配置段就展开成子键，
而不是打印 `MemorySection[...]`。

写入走三步：`file.set(key, typedValue(raw))` → `saveConfig()` → `reloadAll()`，所以改完立刻生效，不用重启也不用 `/reload`。
`typedValue` 按字面猜类型：`true/false` 成布尔、纯数字成整数、带小数点成浮点、`[a,b]` 成列表，其余按字符串。
两个代价在提示里说明白：`saveConfig()` 会抹掉 `config.yml` 的注释；改 `hd.slots`、`hd.size` 这类要重新扫数据包的键，
会提醒「运行期改没用，得重启」（`/reload` 不会重扫 `datapacks` 目录）。

### 命名、检索与存档

快门之后，拍摄者的聊天栏会出现一条英文提示（玩家文本之外这一条刻意保持英文，方便名字直接落在 ASCII 里）：

```
Photo #42 is ready. Click here to name it letters, digits and underscore, up to 16.
```

中间那段是 `SUGGEST_COMMAND`：点击只把 `/photo name 42 ` 填进输入框，名字仍然由玩家自己敲。

- **名字规则**（`PhotoNames`）：1 到 16 个英文字母 / 数字 / 下划线，检索不区分大小写，全库唯一。
  带空格、中文、连字符、超过 16 个字符的一律拒绝，并在聊天里回一句字符集说明；
  命令行里名字写成 `two words` 也不会被截断成 `two`，而是整段拿去校验、按非法退回。
- **纯数字的名字会被当成编号**：`/photo find 2026` 先按数字解析，所以别用纯数字命名。
- **改名立刻落盘**：快门把索引标脏、由 `storage.flush-ticks` 定时器批量写，
  但 `/photo name` 是玩家主动的一次动作，当场 flush，崩服也不会丢名字。
  改名会把旧名字从索引里退掉，不会留下一条指向同一张照片的别名。
- **物品丢了能按索引取回**：`/photo find <名字>` 报告拍摄者、时间、坐标、相框参数，
  再用 `PhotoStore#holds` 区分「画面数据还在库里，可以原样取回」和「只剩记录，得按坐标重渲」，
  最后一行点击就是 `/photo print <编号>`。

存档本身是「一张照片一个渲染网格 + 一份 YAML 索引」：

```
plugins/Shutterbug/photos.yml        # 索引：photos.<id>.*，含 name
plugins/Shutterbug/photos/<id>.grid  # 4 字节大端 gridWidth / gridHeight，后面每格一个地图索引字节
plugins/Shutterbug/photos/<id>.png   # 可选，output.save-png-preview
```

网格是光线追踪真正算出来的那张 raster，不是 128x128 的地图画布：`pixel-size: 1` 是 112x104，
2 是 56x52，3 是 37x34，所以相机的颗粒档位直接决定占盘。读回来时 `ShutterbugFilm#rebuild`
把每格按最近邻放大成画布，而「先量化再放大」与「先放大再量化」逐字节等价（`compose` 每个目标像素
只对应一个源格，`MapPalette.imageToBytes` 又是逐像素量化），因此老照片不会因为改存档格式而变样。
字幕行与相框用的几个常量落在照片区域之外，所以旧的 16384 字节 `.map` 也能无损折回网格：
第一次读到它就顺手写一份 `.grid` 并删掉原文件。实测白框相框 grain 1 从 16384 字节降到 11652 字节。

### 分享（/share）

主手（主手空着就看副手）拿着任意物品输入 `/share`，聊天里出现一行带编号的文字：

```
Keri shared [Camera]
Keri shared photo [Shutterbug #12]      照片物品会在名字前面加一个金色的 photo
```

- **悬停**看元数据：物品 ID 与数量，照片的编号 / 拍摄者 / 日期 / 坐标 / 光线参数，相机的焦距 / 视距 /
  颗粒 / 采光 / 相框 / 冷却，以及物品 PDC 上挂着的标签名。
- **点击**进展示界面：一只漏斗，中间那格就是被分享的物品，只能看不能拿
  （`InventoryClickEvent` 与 `InventoryDragEvent` 一律取消，shift 点击、数字键、拖拽都拦下）。
  照片物品同样是漏斗，但服务端先补挂渲染器再 `Player#sendMap` 推两次地图数据，
  所以鼠标放到那格地图上就能看到冲洗出来的地图画。
- 分享内容登记在服务端内存的编号表里（`ShareBoard`：上限 256 条，一小时后失效），
  聊天文本只带编号不带物品数据，因此点击永远由服务端按编号回查，伪造不了别人的分享，
  重启后旧消息只会回一句「这个分享已经过期了」。
- 展示类型由 `ShareCard.Kind` 携带：`ITEM` 无标签，`PHOTO` 带金色 `photo`。
  高清画芯（`/photo hd`）要接进分享的话，只需再加一种带标签与展示分支的类型。

### 画廊（/gallery）

玩家把冲印出来的照片挂上墙，别人来参观、点赞、拷贝。四件新文件，各管一层：

- `GalleryListing` 一条上架记录（编号、照片编号、上架者、时间、点赞名单），纯数据可离线测；
  点赞名一律折成小写存，所以同一个名字换大小写也投不出第二票。
- `GalleryBoard` 这面墙本身：`hang`/`remove`/`vote`/`ordered`/`page`/`hungSince`，
  存档在 `plugins/Shutterbug/gallery.yml`，每次改动直接落盘（文件很小，崩了不该丢作品）。
  排序四种，点漏斗轮换：按名称、按点赞数、按作者、按上架时间；没起名的照片排在有名字的后面。
  每日上限按「今天上架了几条」现算，不另存计数器，所以跨天自然归零，`daily-push-limit: 0` 就是不限。
- `GalleryViews` 界面：54 格箱子，0-44 是画作，最后一格一排控件——
  45 上一页、47 排序、49 当前页 n/n、53 下一页（两端紫水晶、中间书本、漏斗切排序）。
  点画作进 27 格的详情：4 号位是画本身，11 点赞（红花，点过变凋零玫瑰，再点取消）、
  13 拷贝（制图台，扣一张空白地图）、15 下架（火药，仅上架者与管理员）、22 返回（屏障）。
  翻页与排序的状态挂在 `InventoryHolder` 上，不另开一张玩家状态表。
- `GalleryCommand` 只管 `/gallery` 与 `/gallery push` 两个入口。

拷贝出来的是**同一张地图的副本**：`FILLED_MAP` 绑同一个 map id，画面靠既有渲染器，
所以不额外占图像存储；副本带 `shutterbug:copy` 标签、名字后缀与一行 lore 标明「画廊副本」，
原件与副本在库里指向同一张照片记录。悬停能看到画面，靠的是和分享展示同一套手法：
先 `ensureRenderer`，再 `Player#sendMap`。

权限 `shutterbug.gallery`（默认开）与 `shutterbug.gallery.admin`（默认 op，用来下架别人的作品）。
所有界面文字走 `Lang` 词条（`gallery-*` 索引），中英两份表都已补齐。

---

## 5. 配置速查

`config.yml` 每段注释里都有说明，这里只列骨架：

- `mode` `realistic`（默认）或 `vanilla`，决定相机身份怎么认、地图从哪儿扣，见 §2 模式一节。
- `cameras` 每种底物品名的默认参数（key 就是材质名）。加一把新相机不需要改代码：写一段配置，
  再 `/photo give <材质>` 发一把带标签的出去；光有配置段的物品仍然只是普通物品。
- `interaction` 即时拍摄模式（`view.enabled: false`）下的潜行要求、副手开关。
- `view` 取景模式：总开关、是否要求空地图、是否钉住、超时、焦距效果、五个转盘的档位与标签、动作栏提示。
- `language` 界面语言，默认 `en`；`/photo language` 切换后以 `language.txt` 为准。词条按索引查，见 §4 语言一节。
- `crafting` 合成图案、钥匙、底物品、是否锁住带相机数据本体的合成与拆解。
- `resources` 材质包 URL / sha1 / 进服自动推送。
- `hd` 高清画芯：总开关、槽位池大小、画的方块边长（贴图 = 边长 x 16）、超采样倍率、是否烧字幕。
- `gallery` 画廊：每人每天能上架几张（`daily-push-limit`，0 为不限）、每页展示几张（`per-page`，1-45）。
- `capture` 单次拍摄最多读多少区块、采样网格体素上限（超了会自动缩短视距）、
  是否默认把玩家和生物拍进画面（`entities`）、一张最多画几个（`entity-limit`，0 等于关掉）、
  按 EntityType 名字排除谁（`entities-exclude`，默认排掉 `armor_stand`）。
  `view.entities` 是同一件事的取景默认档位，`cameras.<材质>.entities` 则能把默认钉在某一把相机上。
- `look` 环境底光、月光底光、雾起点与浓度、暗角、曝光、饱和度、暖色偏移、量化抖动、自动曝光与测光目标、
  太阳月亮、星星。亮处与暗处的可读性几乎全靠这一段，逐项说明见 `config.yml` 注释与第 9 节。
- `output` 照片标题与 lore 模板（`%id% %name% %author% %date% %world% %x% %y% %z% %fov% %reach% %pixel-size%`）、
  背包满是否掉落、是否额外存 `photos/<id>.png`。`%name%` 在未命名的照片上渲染成 `unnamed`。
  白框（`white`）底部烧录的那行时间是 `output.caption-zone` 指定的时区，格式为 ISO 8601 基本格式
  `yyyyMMdd HH:mmX`（例 `20261223 08:00+08`，UTC 显示成 `Z`）。用基本格式而不是带横杠的 `yyyy-MM-dd`
  是量出来的：地图点阵字体每字符 6 px，带横杠的写法在 `+0530` / `+0545` 这类半小时时区要 120 px，
  末端落到 x=129 而画面只有 128 px，偏移量会被裁掉；基本格式最坏 108 px、末端 117，留 11 px 余量。
  坐标不再烧进画面（放不下），仍写在物品 lore 里。字幕由记录现算，所以旧照片重新冲印一次就会换成新格式。
  字幕按真实墨迹纵向拉 2 倍：`MinecraftFont` 的 sprite 是 5x8，但数字只在最上面 5 行有墨（实测 0-9 全是 5x5 盒），
  所以拉伸必须按 5 行算 —— 早先按 8 行铺会把字拉断认不出。拉到 10 px 高，白带（照片下方 16 px）上下各留 3 px 空，
  起点 `captionY=115`；横向不拉，`20261223 09:28+08` 仍占 96 px（末端 105，白框右边在 120）。
  128 px 画布装不下「又全又大」：地图字体每字符约 5 px，19 字符的原生串要 2 倍放大就是 192 px，所以要么缩内容要么认小字。墨色取 `MapPalette.GRAY_2`，
  实测 RGB 117/117/117 是色板里唯一的中性灰（GRAY_1=140 太淡、LIGHT_GRAY=115/118/129 偏蓝、DARK_GRAY=79 近黑）。
  放大对照图在 `build/preview/caption-strip.png`（4 倍近邻放大）。
- `storage` 定期为已有照片补挂渲染器的间隔（重启后恢复地图画靠它），
  以及 `flush-ticks`：索引攒多久批量写一次 `photos.yml`（默认 200 tick，最小 20）。
- `worlds.blacklist` 禁拍的世界；`debug.timings` 后台耗时日志。

升级时注意：`saveDefaultConfig()` 只在文件不存在时写一份，老的 `config.yml` 不会自己长出 `moonlight`、
`auto-exposure`、`auto-exposure-target`、`capture.entities` 这些新键。代码里的默认值照样生效（实测的出片就是靠默认值跑出来的），
但想要注释和调参入口，得把 `plugins/Shutterbug/config.yml` 挪走再重启一次让它重新生成。

---

### 语言与措辞

词条用稳定索引，不用句子本身：`t("view-title")`。索引一旦写成明文，改一句措辞就会让所有语言的查找同时失效，
所以中英两份表都按 id 对齐（`lang/en.yml`、`lang/zh.yml`，条数相同，随 jar 发布）。
**英语既是默认也是兜底**：`language` 缺省、写错、或某门语言漏了某个 id，都会落到英语；
id 在两份表里都没有时原样打印索引，好让拼写错误自己暴露。
服务端可以在 `plugins/Shutterbug/lang/<语言码>.yml` 覆盖任意一条、或整份新增一门语言，不需要重新编译。
`config.yml` 里的 `view.*.labels`、`view.hint`、`output.title`、`output.lore` 写的也是索引（`tier-wide`、`photo-title` 等），
直接写一句话同样能用，只是那句就不会随语言切换了。

覆盖范围是全部对外文字：物品名与 lore、取景标题与动作栏、快门与冲印反馈、照片标题、分享文案、命令回显与用法，
以及启动与运行日志（`Camera recipe registered`、`Shot sampled`、`Craft refused` 这些）- 默认英语，`/photo language zh` 立刻换回中文。

## 6. 材质包（相机贴图）

插件启动时把 `src/main/resources/camera-pack/` 里的文件原样写到 `plugins/Shutterbug/camera-pack/`，
再打包成 `plugins/Shutterbug/camera-pack.zip` 并打印 sha1：

```
pack.mcmeta
assets/shutterbug/items/camera.json          # 物品定义，指向下面的立体模型
assets/shutterbug/items/photo.json           # 冲印好的地图画走另一条定义
assets/shutterbug/models/item/camera.json    # 平面 parent，留给不需要 3D 的场合
assets/shutterbug/models/item/camera_3d.json # 七个 elements 拼出的机身 + 各视角 display
assets/shutterbug/models/item/photo.json     # parent minecraft:item/generated + layer0
assets/shutterbug/textures/item/camera.png   # 16x16 RGBA
assets/shutterbug/textures/item/camera_3d.png
assets/shutterbug/textures/item/photo.png    # 照片物品的独立贴图
```

照片用的是 `filled_map`，光看物品认不出哪张冲印过，所以插件给已入库的照片挂
`ItemMeta.setItemModel(shutterbug:photo)`，物品栏里就是一张带白边的成像；重启前已经存在的旧照片
在玩家一进服时被 `refreshRenderers()` 逐格补上（`PhotoService#upgradeAll`），不用重新冲印。
画芯 PNG 也由 `PackBuilder` 在打包时从画芯目录一并塞进 `assets/shutterbug/textures/painting/` ——
数据包的 `resources/` 客户端是拿不到的，只写在 datapack 里的画芯只会渲染成紫黑棋盘。

客户端只肯从 **http(s)** 拉资源包，所以：

1. 把 `camera-pack.zip` 传到任意静态地址（对象存储、nginx、CDN 都行）。
2. 填 `resources.pack-url`，`resources.pack-hash` 填日志里那个 sha1（可留空，让客户端自己校验）。
3. 想要进服自动推送，把 `resources.auto-send` 打开。否则把 zip 发给玩家放进 `resourcepacks/` 也可以。

贴图三个来源，都是可复现的文本生成而不是手画的二进制：`node tools/make-camera-texture.mjs` 手写 PNG
编码器出平面的 `camera.png`（ASCII 字符网格 + 命名调色板，顺手在 `build/preview/` 落一张 8 倍近邻放大图好看清），
`node tools/make-camera-model.mjs` 由一份盒子规格同时生成 `camera_3d.json` 与它的图集（模型 UV 和涂的像素永远不会对不上），
`java tools/PhotoIcon.java <输出路径>` 落照片那颗 16x16。改图后重跑对应工具，再 `/photo pack` 重导 zip；
zip 条目时间戳钉在 DOS epoch，所以内容不变 hash 就不变，改了图才需要同步 `resources.pack-hash`。
运行期重出包走 `PackBuilder#refresh()`：打完立刻给在线玩家重发一次。

---

## 7. 高清画芯（数据包 painting_variant）

地图的分辨率是钉死的：`MapCanvas` 只有 128 x 128 个索引像素，`MapView#setScale` 改的是覆盖范围不是清晰度。
想更清楚就得换个载体 —— `painting_variant` 是数据包注册表里的一条记录，`asset_id` 指向的贴图想多大就多大，
而数据包自带的 `resources/` 目录由服务端自己同步给客户端，不用外挂 HTTP，也没有哈希变动反复下载的问题。

插件在 `onLoad` 里往关卡存档写一只数据包（`world` 换成 `server.properties` 里的 `level-name`）：

```
world/datapacks/photo-hd/
├── pack.mcmeta
├── data/photo/painting_variant/photo_0.json          # asset_id + width/height，单位是方块
└── resources/assets/photo/textures/painting/photo_0.png   # 边长 x 16 像素
```

槽位是一个轮转池：`hd.slots` 决定有几张画芯，`hd.yml` 记住每张照片占哪个槽、每个槽当前是谁的。
照片超出池子就挤掉轮转指针指向的那张，被挤掉的只是画芯贴图，地图版本照旧还在。

排版沿用同一套相框：`HdFilm.frame` 把 `ShutterbugFilm.Layout` 按整数倍放大（`hd.size 16` 就是 2 倍），
`compose` 最近邻贴图，`bakeCaption` 用原版点阵把日期坐标烧进画面下沿，一个地图像素对应 `scale` 个贴图像素，
所以高清版和 128 像素版排的是同一行字。渲染复用主链路：主线程采样世界，后台线程打光，最后 `ImageIO` 写 PNG。

用法：

1. `/photo hd <编号>` 按 `hd.size` 重渲一张，写进这张照片的槽位，再在正前方 32 格内找一面挂得下的墙挂上去。
   控制台没有位置概念，只会把贴图写好并提示回游戏里再执行一次。
2. `/photo hdpack` 打印数据包目录、变体 JSON 数量、服务端数据包列表里的状态、注册表能查到几个槽位、当前边长。

三个坑是无头实测出来的：

- **只扫 `<level-name>/datapacks`**：`server.properties` 同级的 `datapacks/` 和维度目录都不会被读；
  这个版本 `World#getWorldFolder()` 指向的是维度目录，所以关卡名只能从 `server.properties` 取。
- **首次安装要重启一次**：painting_variant 进的是冻结注册表，而服务端扫描数据包早于加载插件，
  `/reload` 只会重读它已经认识的包、不会发现新出现的目录。改 `hd.size` 或 `hd.slots` 同理。
- **客户端要重载资源**：画芯换了画面之后按 F3+T（或重进服务器）才会生效。

`pack.mcmeta` 同时写 1.21.9 之后的 `min_format` / `max_format` 和旧的 `pack_format` / `supported_formats`，
区间取 0-9999，新旧解析器都不会一口回绝，服务端版本升级也不会把包判成不兼容。

---

## 8. 方块配色 palette.yml

渲染时每种方块要折算成一个 RGB。默认走 Bukkit 的方块颜色近似，`palette.yml` 的 `overrides:` 段可以覆盖：

```yaml
overrides:
  grass_block:
    color: "#5D9E3C"   # 顶面颜色
    side: "#6B5031"    # 侧面颜色，省略则与顶面相同
    kind: opaque       # opaque 挡住光线 / tint 半透明染色 / pass 完全不挡
    emit: 0            # 0-15 自发光
  water:
    color: "#3E73D0"
    kind: tint
  sea_lantern:
    color: "#F6F0C8"
    emit: 15
  structure_void:
    kind: pass
```

`/photo reload` 之后立即生效。

同一份文件还有一个平级的 `entities:` 段，写法完全一样，键换成 `EntityType` 名字：
生物的颜色也是数据，内置表（`BlockPalette.ENTITY_BUILTIN`，几十个常见生物）只是兜底，
`entities:` 里写的条目优先，都没命中就用 `entities.default`。羊、狼项圈、潜影盒这类自带染色的实体
直接吃那份染色，不看表。

```yaml
entities:
  default: "#B9906B"
  player: "#4E7A9B"
  creeper: "#55913F"
```

---

## 9. 渲染管线

1. 主线程按相机视锥采样世界，填 `SceneGrid`（方块 id + 方块光 + 天空光）和 `PaletteTable`（调色快照）。
   `capture.entities`（或取景转盘）打开时顺带收一次 `world.getNearbyEntities`：只收 `LivingEntity`
   且没死没隐身的，跳过拍摄者自己与 `entities-exclude` 里的类型，最多 `entity-limit` 个，
   每个按 `EntityShapes` 拆成头 / 身 / 腿三段轴对齐盒子塞进 `EntityBoxes`。
   掉落物、经验球、箭、船这类没有身体和脸的实体不进画面。
2. 交给后台线程池，逐像素做 Amanatides-Woo DDA 体素行进：
   - **面光从入射侧相邻格读**：Minecraft 的光照存在空气里，不透明方块自己的 `skyLight` 是 0，
     照着命中格取光会让整幅只剩 `ambientFloor` 再混上天空色，地面直接发蓝灰。方块与实体走同一条规则。
   - 面明暗：顶 1.00、Z 向 0.88、X 向 0.74、底 0.52。
   - 亮度 `light = max(daylight, moonlight)`、`lit = max(blockLight, skyLight * light) / 15`，
     `bright = ambientFloor + (1 - ambientFloor) * lit^0.82 * shade`，方块光偏暖。
     月光只抬地面不抬天空：午夜时线上 `daylight == 0`，没有这道底光每个面都只剩 `ambientFloor`，
     整张地皮是一个颜色的平板；天空仍然按夜晚算，星星才有暗背景可显。
   - 阴影往天空色里混 `(1 - lit) * 0.28`，远处按 `fog-start / fog-strength` 起雾。
   - `tint` 方块最多叠三层滤镜继续穿透，`pass` 方块直接无视。
   - 实体盒子用标准 slab 测试和方块命中距离比大小，谁近谁算：墙后面的生物不会透出来，
     墙前面的生物把墙挡住。命中的面照样过 `surface()`，所以顶面亮、侧面暗、远处起雾、
     隔着玻璃染色全都自动成立。盒子的光照从**进入面外侧 0.02 格**的那个空气格里取，
     站在门洞里的生物跟着暗，站在天光下的生物跟着亮；采样体积之外按满天空光算。
3. 没打中的像素走程序化天空：天顶/地平线双色渐变、黄昏暖带、日月圆盘、 hashed 星点。
4. `ShutterbugFilm.autoExposure` 先按整帧亮度中位数（含天空）算出增益，把直方图主体搬进色板密集的那一段，
   钳在 0.62-1.6；相机转盘的曝光只是相对量，乘在这道增益之上。
5. `ShutterbugFilm.grade` 做饱和/暖移/暗角，每一通道过一道 `HIGHLIGHT_KNEE = 0.72` 以上的 tanh 肩部：
   直接乘会有一批像素顶到 255，色板在 192-255 只有 5 个中性阶，顺序一丢就再也分不回来；
   肩部只压斜率、不翻转顺序、也不让任何像素堆到纯白。
6. `quantizeGrid` 把渲染网格量化进地图的 128 色板（存盘就是这份字节），`look.dither` 打开时做蛇形
   Floyd-Steinberg 误差扩散——抖动属于量化而不是打光，因为粗的是色板：150-255 的淡蓝天空渐变单独量化
   只剩 5 个索引，扩散之后同样这批像素能花掉 11 个，而平均亮度不变。
7. `rebuild` / `expandGrid` 再按最近邻放大成带相框的 128x128，`PhotoMapRenderer` 把它写进 `MapCanvas`。

原始画布是 128x128 的地图索引，但落盘只存渲染网格 `photos/<id>.grid`，索引在 `photos.yml`，
所以照片能跨重启存活、物品丢了也能按编号或名字取回（见第 4 节）。

高清画芯（第 7 节）复用同一套打光、自动曝光与高光肩部，也复用同一份 `EntityBoxes`，但没有量化与抖动：painting 贴图是全 RGB 的，
「色板只有四十来个中性台阶」这条约束对它不成立，它需要的只是别让直方图顶到纯白。

---

## 10. 验证

```bash
gradle test
```

131 个用例（18 个类），全部离线跑、不需要起服务端；`FilmExposureTest` 与 `GridArchiveTest` 会直接调
`org.bukkit.map.MapPalette` 的静态查表，为的就是让断言落在真色板的索引上而不是近似值：

- `LangTest` 词条查找：命中走目标语言、未命中退回中文原句、`%d` 之类的占位符在换语言后仍然填得进去，
  并且校验 jar 里那份 `lang/en.yml` 能解析、没有空值、没有中文圆点、每条的占位符数量与中文一致。
- `FramingTest` 转盘模型：起始位、五键轮换与回绕、左键只动高亮项、相框携带样式 id、
  生物转盘折叠成 `CameraSpec.entities`、`positions()` / `seek()` 按 `Dial.values()` 对齐（存档位再开一次
  相机，焦距相框生物都回到原位）、`lit()` 只交出亮着的那一档、缺标签时退回数字。
- `LangTest` 里 `theFramingBarStaysOnScreen` 按「中日韩字符占两列」量一遍：最宽档名 + 最宽档值 + 提示，
  中英两版都压在 96 列以内（按最宽组合算是英文 88 列、中文 75 列；改之前五个档位并排，英文那条 174 列）。
- `SceneRayTracerTest` 相机数学：用「只有地面 + 一面墙」的合成世界手算像素值
  （石墙侧面 `127 * 0.88 ≈ 112`，误差 ±2），验证不透明墙完全挡住天空（`sky == 0`、`hits == 1024`）、
  染色玻璃压暗变冷但不截断光线、抬头见天低头见草、夜晚自发光方块撑住画面（亮度 4 倍以上）、
  黄昏暖于正午且星星只在夜间出现、双通道光照与调色板快照冻结。
  `moonlightPutsNightTerrainBackWithoutWakingTheSky` 钉住夜里那道底光：月光 0 时顶面与侧面亮度差不到 2
  （就是一块平板），月光 0.6 时同一个差要拉开到 6 以上、且侧面亮度落在色板有级差的地方，
  而天空 RGB 必须逐位不变，否则星星就没有暗背景了。
  另外 `writesInspectablePreviews()` 会把三种相框的成品写到 `build/preview/scene-*.png`，可以直接用眼睛验收。
  生物那四条同样手算：站在墙前的实体把墙换掉自己的颜色（`actors > 4` 且中心像素转暖），
  墙后面的实体一个像素都不透出（`assertArrayEquals` 整帧逐位相同、`actors == 0`），
  与墙同色同面的盒子必须和墙**逐位相等**（这条是「实体走的是同一套面明暗与光照」的全部理由），
  以及同一只盒子在天光下与在暗格里，月光 0 时两个像素相等、月光 0.6 时亮处要暗处的两倍——
  证明光照是从进入面外侧的空气格取的，而不是写死的。
- `EntityShapesTest` 分段盒子：0.6 x 1.8 拆成头 / 身 / 腿三段且首尾相接（头顶正好是身高、腿底正好是脚），
  头比身子窄、腿比身子窄但头仍宽到 0.3 以上（再细就在地图上消失了），
  五种体型都不越出真实碰撞箱，0.3 高的东西不拆、0.02 高的东西也至少撑到 0.08 以免一个像素都占不到，
  宽度为 0 时什么都不画。
- `FilmExposureTest` 曝光与量化，全部对着真色板量出来的数字断言，而不是「看着顺眼」：
  中性灰渐变按亮度分桶实测只有 12（<64）/ 16（64-127）/ 10（128-191）/ 5（192-255）个台阶，
  于是 150-255 的日光帧原样量化就是 10 色、压到 0.7 再扩散变 15 色；20-90 的夜景抬到钳位上限 1.6
  从 16 色涨到 24 色以上；150-255 的淡蓝天空原样只剩 5 色，整帧含天空测光把它拉下来之后涨到 11 色以上。
  另外三条：测光在正常帧上给出 1.008（±0.02）、全黑与全白分别被钳在 1.6 与 0.62；
  肩部曲线让 256 个灰阶零翻转、零堆白，而同样曝光直乘会削平 86 个值；
  误差扩散确定可复现、比最近邻多出 5 色以上、且平均亮度偏移不到 3。
- `ShareCardTest` 分享文案：`玩家名 shared [物品名]` 的字序、` shared ` 是灰色、照片那条前面挂着金色
  `photo`、普通物品那条没有标签也没有 `photo` 字样、点击事件是 `RUN_COMMAND` 且指向
  `/photo view <编号>`、悬停里出现物品 ID 与 `x3` 数量、每条元数据、以及「点击查看展示」，
  没有自定义名时退回客户端翻译键 `<item.minecraft.spyglass>`，facts 在建卡时就冻结。
- `ShareBoardTest` 编号表：发布编号递增、未知编号返回空、`Entry.expired` 在 ±1 ms 上的边界、
  `find` 顺手清掉已过期的并把表腾空、刷过 256 条上限时丢最旧留最新。
- `HdFilmTest` / `HdPrintsTest` 高清画芯的排版、槽位与数据包结构。
- `GalleryBoardTest` 画廊：编号递增且同一张照片挂不上两次、下架只认上架者（折大小写）与管理员、
  点赞按名字折小写只算一票且能撤回、四种排序各读出一面不同的墙（没起名的排在有名字的后面）、
  翻页切分与越界页号回落到最后一页、每日上限只数今天的且 0 表示不限、`gallery.yml` 存了再读回来投票与编号都还在。
- `GridArchiveTest` 存档等价性：grain 1 逐格平移、粗颗粒按区域重复、相框由同一批常量画出、
  无相框布局铺满整张画布、`sampleGrid(expandGrid(x)) == x` 覆盖三种相框 x 三档颗粒，
  以及承重的那条 `quantisingEarlyAndExpandingLateLandOnTheSamePixels`——
  网格先量化再放大，与先放大成画布再量化，逐字节相同（这就是可以扔掉 16 KiB 画布的全部理由）。
- `PhotoStoreTest` 库存：一张照片只占它的网格（`4 + w*h` 而不是固定 16384）、读回来正好是
  `ShutterbugFilm.rebuild` 的那份画布、快门只标脏不改写索引（`flush` 之前 `photos.yml` 不存在）、
  名字当检索键（大小写折叠、占用拒绝、改名后旧名字退库）、非法名字拒绝、改名立刻落盘、
  旧的 16 KiB `.map` 首次读到即折成 `.grid` 并退役、只有文件没有索引记录也算「知道存在」。
- `PhotoNamingTest` 快门后那条英文提示：以 `Photo #42 is ready.` 开头、含 `Click here to name it`、
  点击事件是 `SUGGEST_COMMAND` 且预填 `/photo name 42 `（名字归玩家自己敲）、提示里写清字符集，
  外加 `PhotoNames.valid` / `key` 的边界：16 个字符通过、17 个不通过，空格 / 中文 / 连字符 / 空串 / null 全拒。
- `CameraRecipesTest` 合成拦截的真值表：普通望远镜配方放行、`shutterbug:camera` 自己出片、
  带相机数据的物品当料一律拒绝（连自己的配方也不行）、别人的配方吐不出相机数据。
- `PartialBlocksTest` 非整格几何：整格拦住所有光线、下半砖只让开自己上面那格、上半砖让开下面那格、
  地毯只占自己的厚度、栅栏让开柱子之间的缝、楼梯填满踏面与踢面且**随朝向转**（朝北的 tall half 在南侧）、
  门 / 活板 / 梯子是一面而不是一坨、栅栏每接一个方向多长一条手臂、薄片只高它实际那么高、
  花占住两个对角平面，最后一条钉住 `shape` 与朝向打包进一个 byte 之后仍然读得回来。
- `SkinColorsTest` 玩家皮肤采样：头 / 身 / 臂 / 腿各读自己那块区域（传的是偏移而不是绝对坐标）、
  帽子层不透明时压掉底图、全透明时让底图穿过来、半透明时按 alpha 混色、
  slim 模型的手臂取样窗口比常规窄一格、整张透明等于没有着色、64x32 的旧版皮肤直接拒收。

真机验证：`tools/live-test.mjs` 起无头服务端，命令走 stdin，日志落在服务端目录。
同一只 jar（`api-version: '26.3'`）在两台服务器上跑通：

| 服务端 | 结果 |
| --- | --- |
| Paper `26.3-277`（stable） | 启用无异常、导出 `camera-pack.zip`、`/photo dump` 白天与夜晚各一张、`photos/*.map` 落盘、`/photo list` 列出两条记录 |
| Paper `26.4.1-83`（alpha） | 同上，采样 15-23 ms、渲染 24-73 ms、128x128 命中 5264 条光线 |

加了分享功能之后，同一只 jar（md5 `fd2f4e2b…`）再各跑一轮：
两台都启用无异常、`/photo info` 报「可点击的分享 0 条」、控制台执行 `/share` 与 `/photo view 1`
分别回「控制台没有手上的物品」「控制台没有界面可以打开」、
连打两次 `/photo reload` 都不再出现 `Duplicate recipe ignored with ID shutterbug:camera`、
`/photo dump world 0 -58.5 0 0 0 70 64` 出片（26.3：采样 27 ms / 渲染 60 ms / 5674 条光线，
26.4.1：采样 25 ms / 渲染 50 ms / 5674 条光线），事后 `库存照片` 各加一张。

改成「只锁带相机数据的本体」之后，同一只 jar（md5 `b9189a8b…`）再各跑一轮：两台都启用无异常、
`/photo info` 与连打两次 `/photo reload` 都干净退出（exit 0），日志里只有那条已知的
`palette.yml already exists` 提示。规则本身由 `CameraRecipesTest` 离线钉住，但
**`getMatrix()` 的遍历和铁砧/砂轮/锻造台的事件挂载需要真玩家**，上服后按这条路径验收：
紫水晶片 + 铜锭能合成望远镜、`ISI/IMI/IOI` + 普通望远镜能合成相机、
把相机当料放进任意配方（含相机配方自己）结果框是空的、
相机放进铁砧改名或叠砂轮时结果同样为空。

「裸物品不能当相机」这条改的是 `CameraItems.resolve` 的入口判断（只认 `shutterbug:camera` 标签），
四个入口 `PlayerInteractEvent`、`/photo shoot`、取景保活 `Viewfinders#tick`、分享悬停 `ShareViews`
全走这一处，所以无头服务端只能确认启用与出片没受影响（`/photo reload` 干净、`/photo dump` 照常出片）；
**判定本身要真玩家**，上服后按这条路径验收：

```
/give @s spyglass     → 主手拿原版望远镜右键：正常开镜缩放，不进取景、不掉照片
/photo give        → 拿 Camera 右键：进取景，快门出照片
/photo shoot       → 手上只有原版望远镜时回「手上没有相机，先 /photo give」
/share 原版望远镜      → 悬停里不再出现「相机 …」那两行参数
```

聊天文案、悬停元数据、点击命令、编号过期与上限由 `ShareCardTest` / `ShareBoardTest` 离线覆盖；
**漏斗展示界面、物品拿不走、地图画 tooltip 这三件事需要真客户端**，无头服务端没有玩家，
上服后请按这条路径验收：手持照片 `/share` → 看聊天里金色的 `photo` → 悬停看元数据 → 点击 →
漏斗中间是那张地图 → 鼠标停在上面能看到画面 → 试着拖动/shift 点击/数字键都取不出来。

高清画芯在 Paper `26.4.1-83` 上按「装 - 重启 - 出片」跑通：第一次启动写好数据包并提示重启，
第二次启动日志出现 `Found new data pack file/photo-hd, loading it automatically`，
`/photo hdpack` 回「变体 JSON 24 个 - 槽位上限 24」「服务端数据包列表：file/photo-hd 已启用」
「注册表可查 24 / 24」「边长 16 方块 = 256 像素贴图」，也就是自定义 painting_variant 确实进了冻结的
`Registry.ART`。接着 `/photo dump world 0 6 0 0 0` 出照片 #5，`/photo hd 5` 用 201 ms 把它渲成
256 像素，槽位贴图 `photo_1.png` 从 7398 字节的占位斜纹变成 29838 字节的 256x256 真照片，
`hd.yml` 里同时记下 `photo.5.slot` 与 `slot.1.photo`。

**挂到墙上与客户端能不能画出这张 256 像素的画，还得真客户端**：无头服务端没有玩家，
既找不到「正前方 32 格内的空墙」，也没人接收数据包同步过来的 `resources/`。上服后按这条路径验收：
`/photo give` → 拍一张 → `/photo hd <编号>` → F3+T → 看那块 16x16 方块的画是不是比地图清楚得多。

改成「存网格 + 按名字检索」之后，同一台 Paper `26.4.1-83` 再跑一轮，实测数据如下：

- 新出的照片落成 `photos/6.grid` = 11652 字节（白框相框 grain 1），同一张的老格式画布是 16384 字节。
- `/photo print 0` 在控制台触发补挂渲染器，于是照片 #0 的 `0.map` 第一次读到就被折成 `0.grid`
  并且原文件删掉；`/photo info` 的库存占用随之从 108.8 KB 掉到 104.2 KB，正好是那一格的差。
- `/photo name 6 two words` 回字符集说明（不会截断成 `two`）；`/photo name 6 sunset_first`
  回「名字 sunset_first 已经被别的照片占了」；`/photo name 6 Harbour_Dusk` 成功后，
  上一次遗留的旧名字 `two` 从索引退掉，`/photo find harbour_dusk` 按小写命中 `#6`，
  并回「画面数据在库里，物品丢了也能原样取回」加一行点击即 `/photo print 6`。
- `/photo list` 每行把名字插在编号后面，`/photo info` 多一行「库存占用 / 已命名张数 / 批量落盘间隔」。

**真正按快门之后聊天里那条英文提示、点一下预填命令、以及玩家手敲名字的手感需要真客户端**：
无头服务端没有玩家，`deliver()` 与 `namingPrompt()` 只能靠 `PhotoNamingTest` 离线钉住文本与点击事件。

「亮处和暗处都发糊」这一改是在 Paper `26.4.1-83` 的同一张平坦世界上，用同一条
`/photo dump` 命令在正午（`dayTime 6000`）与午夜（`dayTime 18000`）各出一张，再数成品 PNG
**画面区域**（相框与字幕不算，它们本来就是白的）的地图索引得到的：

| 时刻 | 不同色数 | 平均亮度 | 亮度标准差 | p2-p98 跨度 | 过曝占比 | 相邻像素变化 |
| --- | --- | --- | --- | --- | --- | --- |
| 正午 改前 | 20 | 125.5 | 51.1 | 157 | 0 % | 12199 |
| 正午 改后 | 43 | 120.4 | 50.8 | 159 | 0 % | 17999 |
| 午夜 改前 | 16 | 30.3 | 14.9 | 31 | 0 % | 14072 |
| 午夜 改后 | 33 | 44.8 | 19.6 | 45 | 0.1 % | 16500 |

正午的色数翻倍而平均亮度、对比几乎没动（125.5 → 120.4），说明多出来的级数是从色板里要出来的，
不是把画面整体提亮糊过去；夜里亮度的标准差与 p2-p98 跨度都涨了三四成，地面从「一个颜色的平板」
变成能看出顶面与侧面的草皮纹理，天空仍然是夜空的暗底，星星照旧点得出来。

顺带记下被否掉的那版：把天空像素从测光里剔出去，正午只有 26 色（含天空测光是 43 色），
平均亮度被抬到 178.1，画面顶部顶到 255、**12.6 % 的像素糊成纯白**。原因是中位数落在地面，
抬亮之后地面自己挤进了色板最稀的顶部。所以测光必须含天空，这条写进了
`aFrameUnderABrightSkyComesDownAndTheSkyGainsColours`。

「把生物拍进画面」这一改同样是真机 A/B：同一台 Paper `26.4.1-83`、同一条
`/photo dump world 0 -57 0 0 0 45 40`，世界里钉着三只 `NoAI` 的实体
（`zombie` 6 格、`cow` 10 格、染成红色的 `sheep` 12 格），只改 `capture.entities`：

| capture.entities | 采样 | 渲染 | 命中光线 | 成品 |
| --- | --- | --- | --- | --- |
| `true` | 256 ms | 231 ms | 5266 | `dump-1797970943981.png` |
| `false` | 975 ms | 203 ms | 4592 | `dump-1797971030167.png` |

画面区域逐像素对比有 7876 个不同（67.6 %），但这个数不能直接当「生物占了 67 % 的画面」读：
自动曝光是按整帧中位数算的，多进三只实体就会挪动增益，蛇形抖动又会把这种挪动摊满整片天空。
比并排裁切更靠得住的是逐像素的色值扫描（`build/probe/DumpLine.java`，量 dump PNG 照片矩形里的连续色段）：

- 沿 x=48 竖切，开实体那张从 y=32 起就是 `43584F` / `0A5F46` / `1E4B4A` 这一片深绿，一直压到 y=80 以下；
  关实体那张同一列要到 y=64 才落地，上面全是 `A0A0FF` / `C7C7C7` / `DCDCDC` 的天空色在抖。
- 沿 y=60 横切，开实体那张依次是 x=17..29 的牛棕（`352318` / `542B13`）、x=40..50 的僵尸深绿、
  x=68..76 的羊红（`B40000` / `A3292A`），关实体那张同三段位置全是天空。
  三段宽 13 / 11 / 9 像素，和 10 / 6 / 12 格距离上 0.9 / 0.6 / 0.9 格宽的碰撞箱按 45° 水平视角折算的宽度对得上，
  左右次序也对：牛在世界 x=+2 落在画面左侧，羊在 x=-2 落在右侧。

并排裁切留在 `build/probe/entities-ab.png`（左开右关，5 倍放大），但它只能当概览：放大之后实体色块里
最显眼的是抖动的逐行交替，形状要认上面那组色值。命中光线多出 674 条，正是这些原本射向天空的像素
现在落在了实体身上。`build/probe/` 下这几个 `Dump*.java` 是一次性量图脚本，用 JDK 的
`java --source 25 DumpLine.java <png> 8 row|col <固定轴> <起> <止>` 直接跑，不进 jar、`clean` 会连图一起删。
采样那两列（256 ms 与 975 ms）不能用来比实体开销：同一台机器同一世界，历史数据里这条命令的采样
在 3 ms 到 975 ms 之间跳，取决于区块快照是不是刚热过，而实体侧只多了一次包围盒查询。
比实体开销要看渲染（231 ms 对 203 ms，同一张图多几十个盒子）或直接看代码路径：
`capture.entities: false` 时连 `getNearbyEntities` 都不调用。

**转盘本身要真客户端**（无头服务端没有 `PlayerInputEvent`）：上服后按这条路径验收：

```
/photo give → 右键进取景 → W/A/S/D 转到第五项「生物」→ 左键在「入镜 / 空镜」之间切
→ 让另一个玩家或一头牛站在准星前 → 右键出片：入镜那张有它，空镜那张没有
→ 退出再进：转盘停在上次那一档（位置写回 `shutterbug:dial_entities`）
→ 自己不出现在画面里（第一人称的身体本来就占满镜头）
```

`/photo dump` 会在 `plugins/Shutterbug/dump/` 落一张 PNG，
`output.save-png-preview: true` 则每张照片都留一份 `photos/<id>.png`。


---

## 11. 已知限制

- **R 键不可见**：Minecraft 协议不单独上报 R，退出键只能是 Q / F（或玩家自行改绑）。
- **变焦手感靠效果**：服务端改不了客户端 FOV，只能用无图标速度/缓慢效果近似；
  真实取景范围以 `CameraSpec.fov` 为准，两者不保证逐帧一致。
- **贴图要外挂 HTTP**：没有 URL 就只是名字和 lore 变了，物品模型仍是望远镜。
- **画芯要重启一次**：数据包扫描早于插件加载，首次安装、改 `hd.size` 或 `hd.slots` 都得重启，
  `/reload` 和 `/photo hdpack` 都补不回来（后者只能确认状态并补写文件）。
- **画芯池是覆盖式的**：全场只有 `hd.slots` 张贴图，照片多了就按轮转指针挤掉旧画芯，
  被挤掉的那张只剩 128 像素的地图版；重跑 `/photo hd` 会重新占一个槽。
- **挂画挑地方**：`hd.size` 越大越难找整面空墙，正前方 32 格内挂不下时就只写贴图不挂画。
- **高清画面未经客户端实测**：服务端侧已确认自定义 painting_variant 进了注册表、贴图按 256 像素落盘，
  但原版客户端会不会把数据包同步过去的超 128 像素 painting 贴图按原尺寸画出来，只有真客户端能证明。
- **生物只是盒子**：服务端读不到客户端模型与动画，只有位置、碰撞箱和染色数据，
  所以画面里的生物是头 / 身 / 腿三段纯色方块：没有五官、没有四肢、也没有朝向 ——
  原版碰撞箱在水平面是正方形，转身不改变轮廓，因此 `yaw` 是**有意**忽略的。
  颜色有三层来源：真人优先读自己的皮肤贴图（`PlayerProfile.getTextures()` 给 URL，虚拟线程取回来交给
  `SkinColors` 按头 / 身 / 臂 / 腿四块求均值，帽子层按 alpha 压掉或混进底图，原始 PNG 缓存到
  `plugins/Shutterbug/skins/<uuid>.png`；**离线模式的服务器根本没有 textures 属性，这一层会自动退回下一层**），
  其次读 `palette.yml` 的 `entities:` 段里声明的 head / body / legs，最后才按 EntityType 的配色兜底。
  形状要改代码，颜色整段可以挪进配置。
- **实体那一段是近似而不是重建**：`getNearbyEntities` 不保证顺序，`entity-limit` 数够就停，
  所以一群人里两次拍摄可能挑到不同的几个；盒子之间、盒子与方块之间都不求交，
  贴得极近的两个生物会糊成一块，半个身子在墙里的生物整只画在墙前面。
- **地图色板只有 128 色，而且分得极不均匀**：实测一条中性灰渐变在亮度 64 以下只买到 12 个台阶、
  64-127 有 16 个、128-191 有 10 个、192-255 只剩 5 个，整段 0..255 一共约 41 个中性级。
  自动曝光、高光肩部与误差扩散都是围绕这张表做的，但它们的上限也在这里：
  淡而饱和的天空蓝（例如 150-255 的 `(v, v, 255)`）原样量化只有 5 个索引，抖开之后 11 个，
  再多的色相细节任何后处理都变不出来 —— 照片天然是风格化而非写实。
- **分享是内存态的**：编号表不落盘，重启或一小时之后旧的聊天行就只能看到文字，点开会提示过期；
  展示界面里的地图画取决于客户端能不能渲染那格地图，地图数据没推达时看到的是一张空图。
- **库存只增不减**：没有任何删除或归档路径，`photos/` 与 `photos.yml` 随快门数线性增长。
  存网格已经把单张成本从固定 16384 字节降到 `4 + w*h`（grain 1 约 11.4 KB、grain 2 约 2.8 KB、
  grain 3 约 1.2 KB），但清理由玩家自行删文件；索引是攒到 `storage.flush-ticks` 才批量写，
  所以一次写盘的成本随库存变大而变大，不适合长期堆到几万张不管。
- **名字只能是 ASCII 短串**：16 个字母 / 数字 / 下划线，检索不区分大小写、全库唯一；
  纯数字的名字会和编号歧义（`resolve` 先按数字解析）。
- **改名不会回头改已发物品的 lore**：名字烧在 `ItemStack` 里，已经递出去的那张仍写着 `unnamed`，
  重新冲印一份才会带上名字。
- 标题与 lore 用的是 Bukkit 地图渲染路径，`MapPalette.imageToBytes` / `getColor` 在 Paper 里已标记
  deprecated-for-removal 且 `org.bukkit.map` 没有替代品，将来 API 变动需要自行内联一份色板。
- 采样受 `capture.max-chunks` / `capture.max-cells` 约束，超限时会自动缩短 `reach`，
  所以超大 fov + 超远视距的组合会被静默降级。
- 不支持 Folia（`folia-supported: false`），渲染线程池与 Bukkit 调度器绑定。
