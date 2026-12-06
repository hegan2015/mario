# 验证状态：哪些核准了、哪些还没有、怎么补

**一句话结论**：逻辑层的数值与数据表**已按公开反汇编逐条核准**（可逐行复核行号）；
但**尚未与 ROM 做过逐帧差分实测**，图块位图也仍需用户自备 ROM。
本文是这两件事的状态台账，不重复 `05-physics-reference.md` 的反汇编内容。

---

## 1. 两种「核准」不是一回事

混用这两个概念会得出错误结论：前者能保证「照代码抄对了」，后者才能保证「跑起来一致」。

| | 反汇编核准 | ROM 实测核准 |
| --- | --- | --- |
| 依据 | `tools/ref/smbdis.asm` 的代码与数据表 | 原版 ROM 在 FCEUX 里逐帧导出的 RAM |
| 能证明 | 数值/表字节抄写无误、逻辑结构照搬 | 行为与原版**逐帧完全相同** |
| 不能证明 | 我的解释、时序、执行顺序与原版一致 | 无 |
| 当前状态 | **已完成**（带行号，可复核） | **未做**（缺 ROM 基线） |
| 开关 | `Tuning.PHYSICS_READY = true` | `Tuning.ROM_ASSETS_APPROVED = false` |

> 因此「574 条自测通过」只等于第一列。任何「已完全一致」的说法在第三列做完前都不成立。

---

## 2. 已核准（反汇编侧，可复核）

每项都能用一条命令当场复核，不靠口头结论。

| 项 | 内容 | 复核方式 |
| --- | --- | --- |
| 物理常量 | 加减速度、最大速度、跳跃初速/重力、水下参数，逐条带 `asm:行号` | `python3 tools/gen_area_data.py --check` 之外，看 `src/model/Tuning.java` 每条注释 |
| 关卡对象表 | 34 area 关卡流 + 34 area 敌人流，共 3372 + 1088 字节 | `python3 tools/gen_area_data.py --check`（应打印「校验通过」） |
| 音乐数据 | 20 header + 1349 字节字节池 + 8/8/33 索引表 | `python3 tools/gen_songs.py`（末行应为 1349 字节 / 20 header） |
| 敌人行为 | Goomba、绿龟/红龟/铁头的踩踏、踢壳、扁帧数、红龟边缘转身、铁头抗火；三种飞龟（`$0e` 跳/`$0f` 红飞/`$10` 飞绿）的运动与「踩掉翅膀变行走龟」；岩浆泡（`$0c`）的出生位、首跳时机、上抛峰值、周期取自伪随机寄存器低位、不可踩/免疫火球；食人花（`$0d`）按管位生成、管口居中、升降 24px、玩家贴近不冒头、死亡下移 | `src/model/SelfTest.java` 的 `koopaVariants()` / `paratroopaVariants()` / `podoboo()` / `piranhaPlants()` 断言 |
| **已知缺口**：未实现的敌人对象号 | 实测已实现 `$06` Goomba、`$00` 绿龟、`$03` 红龟、`$02` 铁头、`$0e`/`$0f`/`$10` 三种飞龟、`$0c` 岩浆泡、`$07` 乌贼 Blooper、`$05` 锤子兄弟、`$11` 云龟 Lakitu、`$2d` 库巴（`$0d` 食人花不走对象流，由 `spawnPiranhaPlants` 按管位生成；`$15` 库巴火不是 `Enemy`，由 `spawnDueEnemies` 单独投放到 `bowserFlames`）；其余对象号在 `World.createEnemy` 走 `default -> null` **静默丢弃**。按 32 关对象流统计：敌人对象共 420 个，已实现 416，未实现 **4（1.0%）**；未实现号只剩 `$17` 狂暴 Frenzy(4)。`$17` 在任何表里都没有对应实体类，`EnemyArt`/`EnemyGfx` 里也没有它的名字——点阵存在（云龟/刺猬）不等于 `$17` 存在 | `SelfTest.enemyCoverage()`（已进 `run.sh --test`）：把 `createEnemy` 实际实现的号与对照表比对，且断言「32 关出现的未实现号 = 已知缺口清单」，多一个少一个都报红；另交叉校验「未实现对象数 = 缺口清单各号出现次数之和」；离线诊断可用 `scratch/EnemyLossScan.java` |
| 岩浆泡的视觉 | 16×16 点阵（`EnemyArt.PODOBOO`），子调色板 4（黑/红/橙/浅黄），无换帧动画——原版 `#Podoboo` 直接跳走，唯一的动效是火舌；渲染走常规敌人路径，出生时 y 在屏幕下沿之外靠页绕回自然入场 | `UiSelfTest` 的岩浆泡点阵断言 |
| 飞龟的视觉 | 已绘制带白色翅膀的 16×24 两帧点阵（`EnemyArt.PARATROOPA_A/B`），A 帧翅在 `y0..y3`、B 帧下压到 `y3..y6`，白点数各 27 但位置差三行，形成扑翼；绿/红飞龟分别用龟/红龟子调色板 | `UiSelfTest` 的「飞龟点阵与绿龟不同」「两相位不同」两条断言 |
| 云龟（`$11`）/ 刺猬（`$12`）/ 锤子兄弟（`$05`）的 CHR 偏移 | 三者都登记在 asm:13597 `EnemyGfxTableOffsets`：`$05`→`$a8`、`$11`→`$90`、`$12`→`$24`，每帧 6 字节、第 2 帧 `+$06`（asm:13552 表内）。子调色板按 asm:13603 `EnemyAttributeData`：`$05`→`$01`、`$11`→`$01`、`$12`→`$02`，即组 5/5/6（本项目口径「组号 = 4 + 属性值」）。**这三条分支曾经全都漏写**，`Renderer.enemyOffset` 落到 `-1`，真 CHR 下云龟/刺猬被静默画成 Goomba、锤子兄弟退回占位点阵 | `UiSelfTest.specialEnemyGfxRows()` 15 条：表内首字节、`enemyOffset`/`enemyPalette` 映射、三者互不相同且不落在 Goomba 的 `$54`、以及「盒高 16 的云龟/刺猬精灵顶越过盒顶 8px」这条只有 3 行 24px CHR 布局才成立的黑盒断言。变异验证：`Lakitu` 分支改 `-1` → 2 条失败；`Spiny` 改返回 `GOOMBA` → 2 条失败 |
| 库巴（`$2d`）与库巴火（`$15`） | 5 点血、不可踩、踱步夹紧在出生点邻域、周期性跳跃、世界 ≥6 吐火；`BowserFlame` 水平飞行、撞地形/超时消亡、碰上即受伤。**数值为本项目给定值，非取自反汇编**（工作区无 asm 源可核对） | `SelfTest.bowser()`（血量字面量锁定、不可踩、跳跃、吐火世界门槛、火焰消亡三途）；视觉为 `EnemyArt` 占位点阵，`EnemyGfx` 暂无 `$2d/$15` 真实偏移 |
| 乌贼 Blooper（`$07`） | 不受重力、上下脉冲游动、朝玩家横向缓漂、可被踩死。**数值为本项目给定值，非取自反汇编** | `SelfTest.blooper()`（有上升/下降段、振幅、不沉底、朝玩家漂、踩死）；已做过「去掉方向翻转」的变异验证 |
| 水域标志接线 | 水下关（`Level.Background.UNDERWATER`）构造与重生时把 `Player.swimming` 置 true。此前该字段**全代码库从未置位**，水下关实际跑陆地物理 | `SelfTest.underwaterFlag()`（2-2 为 true、1-1 为 false、重生后仍为 true） |
| **已知缺口**：飞龟的行为细节 | 落地后是否重新长翅膀、踩踏音效是否用 `Sfx_Kick`（原版无独立符号）未实现 | `src/model/Paratroopa.java` 类注释「已知未实现」 |
| 计分与经济 | 踩踏连锁、金币、1UP、顶块 | 同上 |
| 背景/前景装饰 | `BSceneDataOffsets`/`BackSceneryData`/`BackSceneryMetatiles`/`FSceneDataOffsets`/`ForeSceneryData` 逐项抄入（asm:3082-3160） | `src/model/AreaDecoder.java` 的 `areaScenery` 自测 + `Renderer` 侧像素计数 |
| 暂停（S-07） | `PauseRoutine`（asm:852-883）+ 主循环冻结点（asm:783-843）：回车按下沿切换、`$2b` 去抖 43 帧、暂停时整段逻辑与计时器跳过、提示音占方波1 双音 42 帧（asm:15073-15088）、音乐指针冻结而非重置 | `UiSelfTest.pauseFreezesWorld()`（世界帧号冻结/恢复、去抖、曲目不换）+ `AudioSelfTest.pauseCueAndMusicFreeze()`（音高节奏、暂停期间输出为零但提示音有声、位置不动）；细节见 `docs/04-detailed-design.md` §7.1 |
| 背景 pattern table 偏移 | SMB1 初始化把 PPUCTRL 写成 `%00010000`（asm:678-679），bit4=1 → 背景 pattern table 在 $1000、精灵在 $0000。因此 asm 里所有背景 tile 号（`MetatileGraphics` 四表、`TopStatusBarLine` 文案字节）都是**相对 PT1** 的，8KB CHR 里要 +256 | `UiSelfTest.bgTileBase()`：用「前 256 块全透明、后 256 块全色号 3」的合成 CHR 断言偏移生效、换基址后缓存失效、占位表不受影响、越界报错 |
| 玩家精灵接 CHR | 玩家 tile 号来自 `PlayerGraphicsTable`（asm:14400），属**精灵表 PT0**，不能叠背景的 +256。`ChrSheet.spriteIndices` 恒按 PT0 解码、独立缓存；`drawSpriteTile` 在占位表上返回 `false` 让渲染回退到 `SpriteArt` | `UiSelfTest.bgTileBase()` 补 3 条：精灵恒读 PT0、与背景缓存互不污染、占位表回退 |
| HUD 接真实字形 | 状态栏 tile 号来自 `TopStatusBarLine`/`StatusBarData`（asm:1638/2520），属背景表（+256）。CHR 加载后 `Renderer.hudFont()` 返回 `ChrFont`，逐像素取 CHR 字形；否则 `BitmapFont` 手绘占位 | `UiSelfTest.realChrChangesScreen()`：占位与真实两张图状态栏带必须不同（证明切到 ChrFont），且两种来源都有字迹 |
| 关卡子调色板 | 四张 32 字节表：水面 asm:2239、地面 asm:2251、地下 asm:2263、城堡 asm:2275。`Renderer.render` 按 `Level.background()` 选表 | `UiSelfTest.areaPalettes()`：四表尺寸、水面精灵 4 组首色 `$22`（水里泛蓝）、换表改变取色 |
| 道具精灵接 CHR | 图块编排来自 `PowerUpGfxTable`（asm:13476，`src/ui/PowerUpGfx.java`）：四种道具 × 4 字节，上左/上右/下左/下右。**火焰花与星星的左右两格是同一个 tile 号**，原版靠 asm:13531 `FlipPUpRightSide` 给右列置 OAM 的 `$40` 做水平镜像，不是两张图。属性表 asm:13482 `PowerUpAttributes`=`$02,$01,$02,$01` 即子调色板下标 6/5/6/5，与 `ItemArt.PALETTE_*` 同口径。精灵仍走 PT0。**精灵顶与判定盒同顶**：原版 asm:13486-13489 的 sprite Y 是 `Enemy_Rel_YPos + 8`，但原版判定盒（`Enemy_BoundBoxCtrl=$03` → `BoundBoxCtrlData[3]` 的 y 偏移 `$09`、高 `$15`）比精灵更低更长；本项目把判定盒简化成 16×16 且落地按「盒底贴块顶」夹停（`Item.stepWalking`），照抄 +8 会让道具半埋进块里 | `UiSelfTest.itemSpritesUseChrTable()`：表长与逐行 tile 号、只有火焰花/星星镜像、以及用合成 CHR 的主对角线图块断言「16×16 掩码关于中线镜像对称且不关于 8 列平移重复」（少镜像即两条同时失败） |
| 火球与爆炸接 CHR | 火球图块 `tile = $64 ^ ((FrameCounter>>2)&1)`（asm:14243），即 `$64`/`$65` 每 4 帧换；属性写 `$02`，且 `(FrameCounter>>3)&1` 时 `ora %11000000`（asm:14247-14251）——**横竖同时翻 = 180° 旋转**，不是单方向镜像。爆炸 `ExplosionTiles = $68,$67,$66`（asm:14256）三帧，每帧只有**一个**图块号，asm:14268-14300 用 `DumpFourSpr` 把同一 tile 填进 4 个槽位、靠「不翻/竖翻/横翻/双翻」拼成 16×16，所以不是「4 张不同的图」。调色板按属性 `$02` 取第 6 组（`$0f,$16,$30,$27`，同火焰 Mario）——`FireballArt` 早先写 4 是误把「火焰配色」当成第 4 组，已统一到 `FireballGfx.PALETTE` | `UiSelfTest.fireballSpritesUseChrTable()`：图块号/爆炸帧表/调色板 6/8 帧翻转节拍，并用「左上一个点」的合成图块（主对角线在 180° 下自重合，检不出双翻）断言爆炸四个槽位的旋转关系。变异验证：去掉全部翻转位 → 3 条同时失败；爆炸三帧写成同一帧、`$65` 写成 `$66`、翻转恒 false，各被对应断言抓住 |

自测现状（`sh run.sh --test`）：

```
逻辑内核 874 / 差分比对器 25 / 渲染 346 / 音乐层 294     失败 0
```

> 渲染层 346 条中含 `UiSelfTest.itemSpritesUseChrTable()` 8 条（道具 CHR 图块表、右列镜像、以及「镜像真的发生」的反向证据）。镜像那条做过变异验证：把 `PowerUpGfx.rightMirrored()` 临时改为恒 `false`，3 条断言立即失败（左右不对称像素 32、平移重叠像素 16）。 之后火球/爆炸加了 `UiSelfTest.fireballSpritesUseChrTable()` 10 条，同样做过变异验证（去掉翻转位 3 条失败、爆炸三帧退化成同帧被抓住）。旗帜（7 条）、库巴与乌贼（26 条）、云龟/刺猬点阵（7 条）之后，又补了 `specialEnemyGfxRows()` 15 条专门锁「云龟/刺猬/锤子兄弟走各自 CHR 偏移」这张映射表。

---

## 3. 未核准（必须 ROM 才能补）

| # | 缺什么 | 现状（file:line） | 补齐步骤 | 不补的后果 |
| --- | --- | --- | --- | --- |
| V1 | **CHR 图块位图** | **背景层 + 玩家 + 敌人 + 道具 + HUD 已可接真实 CHR**：`./run.sh -Dsmb.chr=xxx.nes` 即可，`ChrSheet.fromBytes` 按 iNES 头切出 CHR 段。背景走 PT1（+256，见 §2 末行）；**玩家**（`PlayerGraphicsTable`，asm:14400）、**敌人**（`EnemyGraphicsTable` + `EnemyGfxTableOffsets`，asm:13552/13597，`src/ui/EnemyGfx.java`）、**道具**（`PowerUpGfxTable`，asm:13476，`src/ui/PowerUpGfx.java`）都走 PT0（`ChrSheet.spriteIndices`，**不叠** +256）；**HUD 字形走 `ChrFont`**（`Renderer.hudFont()`）。**火球与火球爆炸已接入**（`ExplosionTiles` + `DrawFirebar` 翻转位，asm:14237-14300，`src/ui/FireballGfx.java`）。**烟花爆炸已接入**（与火球爆炸同一套 `ExplosionTiles = $68,$67,$66`，asm:14256，`Renderer.drawFireworks`）。**砖块碎片仍是手绘**。**两面旗帜已接入**：杆上三角旗（`FlagpoleFlagObject`，3 sprite `$7e/$7f/$7e` 调色板 1，asm:3984/13260）与城堡星旗（`StarFlagObject`，4 sprite `$54-$57` 调色板 2，asm:3748-3764/10444-10554），均走 PT0。`Tuning.ROM_ASSETS_APPROVED` 仍为 `false`（`Tuning.java:38`） | 上述已接入的部分：直接给 `.nes`。砖块碎片：需搬其 asm 图块表与绘制偏移。敌人 CHR 路径（`Renderer.drawEnemyChr`）现有 `UiSelfTest.specialEnemyGfxRows()` 覆盖「偏移映射 + 3 行 24px 纵向对齐」；**云龟 `$90`/刺猬 `$24`/锤子兄弟 `$a8` 已接通**（此前漏接，会被静默画成 Goomba/占位） | **砖块碎片仍是手绘近似，不是原版像素**（旗帜、烟花已是 CHR，见左） |
| V2 | **差分测试基准 CSV** | 比对器已完整实现并自测通过（`probe/DiffRunner.java`），命令行入口已补（`probe/DiffCli.java`，`./run.sh --diff`），缺基准数据 | 见下方 §4 三件套 | 无法定位第一个分叉帧，帧级一致只能靠主观判断 |
| V3 | **RAM 探测地址** | `docs/04-detailed-design.md` §9.2 各量地址仍标 `【待 ROM 核准】` | 从 ROM 反汇编 + 模拟器内存查看确认后填入探测配置 | 探针导不出与原版同格式的列 |
| V4 | **ROM SHA-1** | `Tuning.ROM_SHA1 = ""`（`Tuning.java:44`） | 用户提供 ROM 后填入，防止用错版本基线 | 换了 ROM 版本做基线会得到假分叉 |
| V5 | **ctrl 值到姿态的映射** | `Tuning.java` 三处标「【映射待 ROM 实测确认】」（asm:5591/5594/5599 分支结构与紧邻注释矛盾） | 实机抓 3 个姿态的 `$0200-$02xx` 走一帧 | 大/小 Mario 与蹲下的贴图可能错位，逻辑不受影响 |

> V1 与 V2 **都必须由用户提供自己合法持有的 ROM**。仓库不含、也不下载任何版权数据。

---

## 4. 启用差分测试需要用户提供三样东西

链路只差输入，代码侧不用改（`DiffRunner` 已是通用比对器，不依赖具体字段）。

1. **ROM 基线**：FCEUX + Lua 脚本逐帧导出 RAM，形成 CSV（每行一帧，`frame` 列必须有）。
2. **字段表头**：本作探针按**同一表头**导出 CSV。列顺序固定，保证「首个分叉」可复现。
3. **输入序列**：同一串按键脚本（如「一直按右，第 120 帧起跳」）。没有确定输入，diff 无意义。

拿到后直接一条命令跑完 diff（V6 已补，`probe.DiffCli`）：

```
./run.sh --diff baseline.csv actual.csv
# 退出码：0 逐帧完全一致 / 1 有分叉 / 2 参数或读文件失败
# 输出：[分叉] 第 120 帧（数据行 120）字段 playerXpx 分叉：基准=41 本作=42
```

包内 API 也可直接调用（与 CLI 共用同一实现，`probe.DiffCli.compareTexts`）：

```java
DiffRunner.Csv baseline = DiffRunner.parse(baselineText);
DiffRunner.Csv actual   = DiffRunner.parse(actualText);
DiffRunner.Result r = DiffRunner.compare(baseline.header, baseline.rows, actual.rows);
// r.identical / r.firstDivergentFrame / r.field / r.expected / r.actual
```

> 表头不一致时 CLI 直接判分叉并报 `<表头>`——不拿基准表头去贴本作数据，
> 否则「首个分叉字段」这个结论本身就是错的。

验收门槛沿用 `04-detailed-design.md` §9.3：**1-1 跑 3000 帧逐帧完全相同**。
在此之前不要开始 32 关的输出比对——1-1 过不了说明物理层有错，后续工作都会建在错误基础上。

---

## 5. 维护规则（防止数据被改坏）

- **`src/model/LevelData.java` 与 `src/audio/SongData.java` 禁止手改**。它们是生成物，
  改了下次重跑生成器就被覆盖。要改数据，改生成器或反汇编来源。
- 生成器自带断言（表数、字节数、终止符），**断言失败就是导航错**，不要手调数值让它通过。
- 生成器注释里记着已经踩过的坑（`gen_area_data.py` 的 `L_`/`E_` 前缀与终止符截断、
  `gen_songs.py` 的 unused space 边界）。改脚本前必须读完，否则会重新踩一遍。
- 新增物理/敌人常量时，注释里**必须带 `asm:行号`**。没有行号的数值不接受。
  唯一例外是 §6 列出的「有意偏离复刻」项，它们必须 `CUSTOM` 标注并在此登记。

## 6. 有意偏离复刻的清单

这一节记的是**明知与原版不同、由用户明确要求**的改动。它们没有 `asm:行号` 可引，
所以不适用 §5 的硬约束；但必须在此登记，否则会被后来的复核当成移植错误「修回去」。

| 项 | 原版行为（已核实） | 本作行为 | 位置 |
|---|---|---|---|
| 过关烟花发数 | `GameTimerFireworks`（`asm:10467-10481`）**只看游戏时间末位**：1→1 发、3→3 发、6→6 发，其余不放。`FireworksCounter` 在全反汇编里只有 5 处引用（定义 + `asm:8640/8653/10479/10525`），**没有任何一处读命数、死亡数、金币数或击杀数**。 | 在时间末位基数上叠加：本关无死亡 +2、每击杀 10 敌 +1（最多 +2）、金币 ≥20 枚 +1，合计封顶 6 发，为 0 则不放。 | `World.stepGameTimerFireworks()`、常量 `FW_*` |

**为什么封顶 6**：爆炸位置表 `FireworksXPosData`/`FireworksYPosData`（`asm:8627-8632`）
各只有 6 项，且取位公式是 `idx = fireworksCounter + fireworksState`。令
`fireworksState = 6 - 发数`，N 发正好用掉表末尾 N 项——这正是原版 `ldy #$05/#$03/#$00`
在做的事（它自注 "possibly not necessary"）。发数一旦超过 6，这张表就映射不出位置。

**新增的统计量**（原版无对应符号，仅服务于上述自定义规则）：
- `World.deaths`：在 `killPlayer()` 里累加，`DYING` 状态下的重复调用不重复计数。
  重生于同一区域时**不清零**——否则「本关无死亡」加成永远成立，规则失去意义。
- `World.killCount`：用 `Enemy.defeated()` 的前后状态对比判定，踩扁 `Goomba`（`flatTimer`
  倒数中，`alive` 仍为 true）计入，踩行走的 `Koopa` 只是缩壳、**不计入**。

**烟花尺寸已回到原版 16×16**：早先曾放大成 32×32 专用点阵（`FireworkArt`），
现已按用户要求改回原版像素——`DrawExplosion_Fireworks` 与 `DrawExplosion_Fireball`
取同一套 `ExplosionTiles = $68,$67,$66`（`asm:14256`），同样用 `DumpFourSpr` 把
同一个 tile 填 4 个精灵槽、靠属性翻转拼成 16×16。`Renderer.drawFireworks` 因此直接
复用 `drawExplosionChr`，与火球爆炸同一条路径；无真实 CHR 时回退到同样 16×16 的
`FireballArt.explosion`（不再是 32×32 的 `FireworkArt`）。`FireworkArt` 已无调用方。
动画时序、发数、每发 500 分、32 帧间隔都没动，只改了绘制。

