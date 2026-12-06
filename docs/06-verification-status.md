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
| **已知缺口**：未实现的敌人对象号 | 实测已实现 `$06` Goomba、`$00` 绿龟、`$03` 红龟、`$02` 铁头、`$0e`/`$0f`/`$10` 三种飞龟、`$0c` 岩浆泡（`$0d` 食人花不走对象流，由 `spawnPiranhaPlants` 按管位生成）；其余对象号在 `World.createEnemy` 走 `default -> null` **静默丢弃**。按 32 关对象流统计：敌人对象共 420 个，已实现 347，未实现 **73（17.4%）**，出现在 19 关；未实现号恰为 `$05` Hammer Bro(19)、`$07` Blooper(28)、`$11` Lakitu(6)、`$15` Bowser 火(8)、`$17` 狂暴(4)、`$2d` Bowser(8) | `SelfTest.enemyCoverage()`（已进 `run.sh --test`）：把 `createEnemy` 实际实现的号与对照表比对，且断言「32 关出现的未实现号 = 已知缺口清单」，多一个少一个都报红；离线诊断可用 `scratch/EnemyLossScan.java` |
| 岩浆泡的视觉 | 16×16 点阵（`EnemyArt.PODOBOO`），子调色板 4（黑/红/橙/浅黄），无换帧动画——原版 `#Podoboo` 直接跳走，唯一的动效是火舌；渲染走常规敌人路径，出生时 y 在屏幕下沿之外靠页绕回自然入场 | `UiSelfTest` 的岩浆泡点阵断言 |
| 飞龟的视觉 | 已绘制带白色翅膀的 16×24 两帧点阵（`EnemyArt.PARATROOPA_A/B`），A 帧翅在 `y0..y3`、B 帧下压到 `y3..y6`，白点数各 27 但位置差三行，形成扑翼；绿/红飞龟分别用龟/红龟子调色板 | `UiSelfTest` 的「飞龟点阵与绿龟不同」「两相位不同」两条断言 |
| **已知缺口**：飞龟的行为细节 | 落地后是否重新长翅膀、踩踏音效是否用 `Sfx_Kick`（原版无独立符号）未实现 | `src/model/Paratroopa.java` 类注释「已知未实现」 |
| 计分与经济 | 踩踏连锁、金币、1UP、顶块 | 同上 |
| 背景/前景装饰 | `BSceneDataOffsets`/`BackSceneryData`/`BackSceneryMetatiles`/`FSceneDataOffsets`/`ForeSceneryData` 逐项抄入（asm:3082-3160） | `src/model/AreaDecoder.java` 的 `areaScenery` 自测 + `Renderer` 侧像素计数 |
| 暂停（S-07） | `PauseRoutine`（asm:852-883）+ 主循环冻结点（asm:783-843）：回车按下沿切换、`$2b` 去抖 43 帧、暂停时整段逻辑与计时器跳过、提示音占方波1 双音 42 帧（asm:15073-15088）、音乐指针冻结而非重置 | `UiSelfTest.pauseFreezesWorld()`（世界帧号冻结/恢复、去抖、曲目不换）+ `AudioSelfTest.pauseCueAndMusicFreeze()`（音高节奏、暂停期间输出为零但提示音有声、位置不动）；细节见 `docs/04-detailed-design.md` §7.1 |

自测现状（`sh run.sh --test`）：

```
逻辑内核 833 / 差分比对器 25 / 渲染 269 / 音乐层 294     失败 0
```

自测现状（`sh run.sh --test`）：

```
逻辑内核 833 / 差分比对器 25 / 渲染 257 / 音乐层 282     失败 0
```

---

## 3. 未核准（必须 ROM 才能补）

| # | 缺什么 | 现状（file:line） | 补齐步骤 | 不补的后果 |
| --- | --- | --- | --- | --- |
| V1 | **CHR 图块位图** | 仅手绘占位图 `src/ui/SpriteArt.java`；`Tuning.ROM_ASSETS_APPROVED=false`（`Tuning.java:36`） | `./run.sh -Dsmb.chr=/path/to/self-dumped.chr`，或直接给 `.nes` 由 `ChrSheet` 切 bank | 画面是占位色块，**不是原版像素** |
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

**烟花尺寸也偏离了原版**（用户要求「做得大一些、明显一些」）：

| 项 | 原版行为（已核实） | 本作行为 | 位置 |
|---|---|---|---|
| 烟花点阵 | `DrawExplosion_Fireworks` 与 `DrawExplosion_Fireball` 取同一套 `ExplosionTiles`（`asm:14256`），即 16×16、有效图案只占中间约 12px | 改用 32×32 专用点阵，三帧分别约 23×24（起爆）、30×30（全开）、30×30（溃散），全开帧像素数约为旧版 5 倍 | `ui/FireworkArt.java`、`Renderer.drawFireworks` |

点阵放大后要按 `FireworkArt.DRAW_OFFSET` 往左上回退 8px，否则爆炸中心会比原来右下偏 8px
（`UiSelfTest.fireworksAreBig` 断言中心仍在 ≈(128,98)）。**动画时序、发数、每发 500 分、
32 帧间隔都没动**，只改了绘制。

