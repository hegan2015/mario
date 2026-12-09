# 超级马里奥兄弟 · 帧级复刻

用 Java 从零复刻 NES《Super Mario Bros.》(1985) 的逻辑层，目标是**逐帧一致**：
同一串按键输入，本作与原版 ROM 跑出逐帧相同的玩家坐标、相机位置、敌人状态。

不是重制，不是仿制。所有物理常量、关卡数据、敌人行为都从公开反汇编逐条搬运并标注行号，
再用原版 ROM 本身跑出基准帧表做逐帧差分验证。

**仓库不含任何版权内容**：ROM、CHR 图块、反汇编文本全部在 `.gitignore` 里。
跑起来需要你自备卡带 dump（见[美术与 ROM](#美术与-rom)）。

---

## 快速开始

需要 **JDK 17+**，无其他依赖。

```bash
git clone https://github.com/hegan2015/mario.git
cd mario

./run.sh          # 编译并启动游戏
./run.sh --test   # 跑全部无头自测（2578 条断言）
```

`./run.sh --test` 的退出码就是结论，适合接 CI。当前结果：

```
=== 逻辑内核自测 ===    通过 1710 / 失败 0
=== 差分比对器自测 ===  通过   25 / 失败 0
=== 渲染自测（无头） === 通过  549 / 失败 0
=== 音乐层自测 ===      通过  294 / 失败 0
```

## 操作

| 键 | 作用 |
| --- | --- |
| ← → | 左右移动 |
| Z / 空格 / ↑ | 跳跃（↑ 同时用于进水管） |
| Shift | 加速跑 / 发火球 |
| ↓ | 下蹲 / 进水管 |
| Enter | 开始游戏 / 暂停 / Game Over 后回标题画面 |
| Tab | 标题画面切换 1P / 2P（**现状：只改标题显示与通关文案，游戏内尚无双人交替**） |
| 任意键 | 退出标题画面的吸引力演示（见下） |

### 吸引力演示

标题画面挂机约 8 秒（`DemoTimer = $18` = 24 格，每 21 帧减 1，且上电首帧即减一次
→ 实测第 484 帧）后自动开演原版的 attract mode：用真关卡 + 真物理跑 1-1，按键由
`model.DemoEngine` 照抄的 `DemoActionData` / `DemoTimingData` 两张表驱动，
1119 帧（≈18.6 秒）播完回标题重新计时。演示期间静音（原版 `GetAreaMusic` 一进门
就判 `lda OperMode / beq ExitGetM`，标题模式直接返回，asm:2794-2796）。

演示中按键：Enter 直接开局、Tab 回标题、**其它任意键也回标题**。原版
`GameMenuRoutine` 在演示期间（`DemoTimer == 0`）只认两个键，且**都是回标题**：
`Start` 经 `ChkContinue` 的 `ldy DemoTimer / beq ResetTitle`（asm:1035-1036）、
`Select` 经 `SelectBLogic` 的 `beq ResetTitle`（asm:994-995）；其余键落到
asm:988 `jmp RunDemo` 继续跑——因为 `DemoEngine` 每帧把脚本位直写
`SavedJoypad1Bits`（asm:1105-1106）盖掉玩家输入。故本作有两处刻意偏离，
登记见 `docs/06-verification-status.md` §6：

- **任意键可退出**：桌面窗口里玩家按下第一个键（方向键、字母键）若毫无反应，
  只会以为程序卡死。
- **Enter 直接开局**：原版演示中按 Start 是回标题、还得再按一次才开局。

### 存档与续关

不需要手动存档：Game Over 与关窗时自动落盘到 `~/.mario-java-save`
（单行纯文本 `world=<0-8>;stage=<1-4>;topScore=<N>`，可手改；用
`-Dsmb.save=/path` 换位置。旧版没有 `stage` 字段的存档照样能读，按第 1 关处理）。

续关的操作口径照原版：**在标题画面按住 Z 不放，再按 Enter**，屏幕上会显示
`PRESS A AND START TO CONTINUE`。续关保留起始关卡（Game Over 那一刻所在的
`world-stage`），分数与命数重来。**这一条是本作偏离**：原版 `GoContinue` 只把
`WorldNumber` 设为 `ContinueWorld`、`AreaNumber` 一律清 0（asm:1057-1060），也就是
只续到那个世界的第一关；本作多存一个关卡号，免得把玩家踢回一整段已经打过的内容。
落盘时机仍与原版一致——只有 Game Over 写 `world`+`stage`，中途关窗不更新续关点。
取舍登记见 `docs/06-verification-status.md` §6。

死光命后按 Enter 是**回标题画面**（原版 asm:2985 `TerminateGame`），
所以一个进程里就能反复「死掉 → 回标题 → 续关」，不必重启游戏。
只按 Enter 不按 Z 则是普通开局，从 1-1 起。

## 全部命令

```
./run.sh                        编译并启动游戏（自动探测自备 ROM 的 CHR）
./run.sh --test                 全部无头自测（model + probe + ui + audio）
./run.sh --probe                只跑差分比对器自测
./run.sh --oracle [N] [脚本]    逐帧对照原版 ROM（需 nes-py，见下）
./run.sh --diff A.csv B.csv     比对两份帧表，分叉时退出码 1
./run.sh --music                单独试听地面关 BGM
./run.sh --clean                清理 out/

./run.sh -Dsmb.chr=/path/to/dump.nes   用自备 ROM 的真实图块
```

---

## 怎么证明「逐帧一致」

这是整个项目最核心的部分。**「照着汇编抄对了」和「跑起来一样」是两回事**，
只有后者能用证据说话。项目为此建了一条三段式差分链：

```
原版 ROM ──nes-py 真跑──▶ 每帧 RAM 快照 ─┐
                                        ├─▶ 逐帧 diff ──▶ 不一致帧数 = 0
本作      ──probe 探针──▶ 每帧状态快照 ─┘
```

```bash
# 依赖只此子命令需要，编译/自测/游戏本体都不碰
python3 -m venv .tmp/nesenv && .tmp/nesenv/bin/pip install nes-py
./run.sh --oracle 3000

# 退出码：0 逐帧一致 / 1 有分叉 / 2 装不上或找不到 ROM
```

**实测结论（1-1，一直按右，3000 帧）：3 段共 1632 帧逐帧一致，分叉 0。**

比对四个量：玩家 X、玩家 Y、相机左缘、帧号。全部换算到世界坐标同一口径——
原版的 `Player_X_Position` 是屏幕内坐标，不补页号就会和本作的 `Player.x` 差出一整个相机量。
Y 还要补回 `Player_Y_HighPos`，它在死亡下坠时是状态标记而不是高位字节。

### 差分抓到过什么

这套机制不是摆设，抓到过一串真 bug：

- **撞墙后不该清速度余量**：`ImpedePlayerMove`（asm:12319-12351）只清 `X_Speed`，不清 `MoveForce`。改对后玩家卡管位置从 x=722 收到 701，原版 697
- **敌人撞墙探点必须用移动前 X**：`EnemyToBGCollisionDet` 在原版先于移动子程序执行。改对后跳跃段的分叉从 209 帧降到 0
- **死亡下坠用错了重力常量**：原版 `sub==$0b` 时恒写 `$28`，本作错用 `$70/$90`。修后弹起顶点与原版同值 123
- **循环命令的解析器页号是推算的**：原先用「相机页+1」，跑真 ROM 实测发现真实关系是 `(相机左缘 + 374) >>> 8`，6000 帧里 5999 帧命中。旧公式在页内偏移 ≥138px 后差整 2 页，会让 4-4 的回环判定晚大半个屏

---

## 当前状态

诚实分两栏：**反汇编核准**（数值/表抄对没有）与 **ROM 实测核准**（跑起来一样不一样）。

| | 反汇编核准 | ROM 实测核准 |
| --- | --- | --- |
| 依据 | `tools/ref/smbdis.asm` 代码与数据表 | 原版 ROM 逐帧 RAM |
| 能证明 | 数值抄写无误、逻辑结构照搬 | 行为与原版逐帧相同 |
| 状态 | **全覆盖**，每条带行号可复核 | **仅 1-1 的「右跑+死亡重进」路径** |

### 已核准

- 玩家物理全链路（加减速度、跳跃、碰撞解算、单向平台、水下参数）
- 32 关关卡数据：34 area 关卡流 + 34 area 敌人流共 4460 字节，
  `python3 tools/check_levels_against_rom.py` 逐字节搜进 ROM PRG，命中 66/66
- 音乐：20 header + 1349 字节字节池，`python3 tools/gen_songs.py` 可复核
- 敌人：Goomba、四种龟、三种飞龟、岩浆泡、食人花、乌贼、青鱼、锤子兄弟、
  云龟、刺猬、火焰棒、库巴与库巴火、锤子——32 关 479 个敌人对象实现 475（99.2%）
- 城堡回环（4-4/7-4/8-4）、管道换区与奖励关、传输区跳关、半程点、存档续关

### 没做完

- **其余 31 关没有逐帧差分**。目前只有 1-1 的右跑路径实测通过；
  跳跃/踩敌/进管三条路径各留一小段未收敛（详见 `docs/06` §4.1-4.3）
- **乌贼 Blooper 已按 asm 复刻但无 ROM 实测**：逻辑与常量逐条照
  `MoveBloober`（asm:9469）搬过来并有自测锁定，但它是 2-2 的敌人，
  而逐帧差分的输入脚本目前只能进 1-1，故这一条路径没有 ROM 对照过
- **双打未实现**：标题画面能切两人，实际只用玩家 1
- 4 个敌人对象（`$17` 狂暴）不实现，属困难模式专用，正常玩法不可达

「完全一致」这句话在第三栏做完之前不成立。`Tuning.PHYSICS_READY` 与
`Tuning.ROM_ASSETS_APPROVED` 两个开关就是用来区分这两个口径的。

---

## 设计取舍

### 定点运算，不用浮点

1 像素 = 16 亚像素，全部位置/速度/加速度都是 `int`。
浮点累积误差在原理上无法满足逐帧一致——1/16 精度的差异迟早会显现。

### 逻辑层零随机

原版的「随机」来自 RAM 里的伪随机寄存器。本作同构复刻那套寄存器，
**绝不使用 `java.util.Random`**（其序列不跨平台保证）。同一串输入必然逐帧同态。

### 三层解耦，逻辑层不碰 AWT

```
ui  ──只读查询──▶  model  ──事件队列──▶  audio
                    ▲
                    └── 提取产物（离线，来自 tools/）
```

`model` 是纯逻辑，不 import 任何 `java.awt`。这才让 1710 条逻辑断言能在无头环境跑、
让差分测试能脱离渲染直接读状态。依赖方向由自测强制，不是靠自觉。

### 照抄结构，不照抄代码

原版是 6502 汇编状态机。本项目复刻它的**状态划分与控制流**，
不逐条翻译指令——目标是行为一致，不是指令级等价。

---

## 美术与 ROM

图块与角色默认是手绘点阵（`TileArt` / `SpriteArt`），配色取自真实 NES 调色板。
它们**不是** ROM 的 CHR 图块——CHR 属任天堂版权物，本仓库不打包也不下载。

要看到原版像素，用你自己 dump 的 ROM：

```bash
./run.sh -Dsmb.chr=/path/to/self-dumped.nes
# 或环境变量
SMB_CHR=/path/to/dump.nes ./run.sh
```

找不到会自动退回首绘并**打印原因**，不会静默冒充原版画面。

自动探测顺序：`tools/rom/` → `~/游戏文件/小霸王rom/` → `~/Downloads/`，
文件名须含「马里奥 / 玛莉 / Mario / SMB」，同目录里的其他游戏不会误认。

> **版权**：从 ROM 提取的 CHR、关卡数据、音乐数据属任天堂版权物。
> 本仓库只含代码与自绘占位美术，可以公开；
> 但你本地用 ROM 跑出的画面**不适合再分发**。这是法务边界，不是技术问题。

---

## 项目结构

```
src/model/     逻辑内核：World / Player / Camera / 各敌人 / Tuning（全部物理常量）
src/ui/        渲染与窗口：Renderer / MarioGame / ChrSheet / 自绘点阵
src/audio/     APU 复刻与音序器
probe/         差分探针：FrameTable 导出本作帧表供比对
tools/         离线工具：ROM 反解析、数据生成、差分脚本（不入运行时）
docs/          需求 / 架构 / 详细设计 / 物理参考 / 验证状态
```

约 3.7 万行 Java，76 个源文件。**没有构建工具**——`run.sh` 就是 `javac` + `java`，
不引入 Maven/Gradle，因为依赖数为零。

## 文档

| 文档 | 内容 |
| --- | --- |
| [01-requirements](docs/01-requirements.md) | 什么叫「完全一致」，以及怎么验收（先读这篇） |
| [02-architecture](docs/02-architecture.md) | 分层与依赖方向、确定性优先原则 |
| [04-detailed-design](docs/04-detailed-design.md) | 物理/相机/敌人/关卡/音乐的详细设计 |
| [05-physics-reference](docs/05-physics-reference.md) | 反汇编物理常量的逐条出处 |
| [06-verification-status](docs/06-verification-status.md) | **验证台账：核准了什么、还缺什么、怎么补** |

## 数据是怎么来的

关卡、敌人、音乐数据不是手输的，由 `tools/` 下的脚本从反汇编提取生成。
生成物禁止手改——改脚本重生成。

```bash
python3 tools/gen_area_data.py --check   # 只校验不落盘，末行「校验通过（未落盘）」
python3 tools/gen_songs.py               # 会重写 src/audio/SongData.java，末行应为
                                         # 「字节池 1349 字节，标签 21 个，header 20 个」
git status --short                       # 与入库版本一致时应当无输出
```

注意 `gen_songs.py` **没有** `--check` 模式，它是直接覆盖写；靠「跑完 `git status` 无改动」
来证明生成物与入库版本一致。真 ROM 对照还有一条更硬的：

```bash
python3 tools/check_levels_against_rom.py   # 末行「合计：命中 66 / 66，未命中 0」
```

`tools/ref/` 存放反汇编文本，供工具读取，**不入库**（同为版权衍生作品）。
