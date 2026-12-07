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
| 火焰棒行为（`$1b`-`$1f`） | 短棒 5 球 / 长棒 11 球；转速 `$28`/`$38` 交替、`$1d`/`$1e` 反向；相位低字节累加进位进高字节；`timerControl` 非零时冻结；判定盒 0×0、真实危险区由 `overlapsPlayer` 逐球 8×8 判交；不可踩、免疫火球 | `SelfTest.firebar()`（`src/model/SelfTest.java:3986`）十余条：球数、`FirebarSpinSpdData`/`FirebarSpinDirData`、冻结、逐球判定、`createEnemy` 接线；`UiSelfTest.firebarDrawn()` 5 条：差集像素必须恰好落在 `ballPixelX/Y` 的 5 个 8×8 格内（渲染若走通用 `drawEnemyChr`，枢轴会冒出孤立精灵而火球一颗不画）。变异验证：注释掉 `Renderer.java:394` 的 `drawFirebar` → 「每颗火球都画到了像素」报红 `[0,0,0,0,0]` |
| **已知缺口**：未实现的敌人对象号 | 实测已实现 `$06` Goomba、`$00` 绿龟、`$03` 红龟、`$02` 铁头、`$0e`/`$0f`/`$10` 三种飞龟、`$0c` 岩浆泡、`$07` 乌贼 Blooper、`$0a` 灰青鱼 / `$0b` 红青鱼、`$05` 锤子兄弟、`$11` 云龟 Lakitu、`$1b`-`$1e` 短火焰棒 / `$1f` 长火焰棒、`$2d` 库巴（`$0d` 食人花不走对象流，由 `spawnPiranhaPlants` 按管位生成；`$15` 库巴火不是 `Enemy`，由 `spawnDueEnemies` 单独投放到 `bowserFlames`）；其余对象号在 `World.createEnemy` 走 `default -> null` **静默丢弃**。按 32 关对象流统计：敌人对象共 479 个，已实现 475，未实现 **4（0.8%）**；未实现号只剩 `$17` 狂暴 Frenzy(4)：这 4 处全是 `d6` 位对象（`EnemySpawner.java:283` 只在二次通关困难模式才投放，`1-3`/`5-3` 各 2 条），本作不实现困难模式，正常玩法不可达。`$17` 也不是实体：原版 `InitEnemyFrenzy`（asm:8830-8846）把它当控制命令写进 `EnemyFrenzyBuffer`，与行 13 的 `EnemyFrenzyQueue` 是两套通道——这条 buffer 通道本作未接；实测（`scratch/Id17Dbg.java`）常规模式扫完 32 关一条 `$17` 都不会被解出，所以不影响可玩内容 | `SelfTest.enemyCoverage()`（已进 `run.sh --test`）：把 `createEnemy` 实际实现的号与对照表比对，且断言「32 关出现的未实现号 = 已知缺口清单」，多一个少一个都报红；另交叉校验「未实现对象数 = 缺口清单各号出现次数之和」；离线诊断可用 `scratch/EnemyLossScan.java`。**注意**：`censusEnemyIds` 曾用 `ENEMY_ID_NAMES.containsKey(id)` 做「已知号」过滤，于是 `$1b`/`$1d`（55 处，全在城堡关）既不计数也不进缺口清单，「32 关只缺 `$17`」成了自证循环；现已改为未知号一律计入（`SelfTest.java:3501`） |
| 岩浆泡的视觉 | 16×16 点阵（`EnemyArt.PODOBOO`），子调色板 4（黑/红/橙/浅黄），无换帧动画——原版 `#Podoboo` 直接跳走，唯一的动效是火舌；渲染走常规敌人路径，出生时 y 在屏幕下沿之外靠页绕回自然入场 | `UiSelfTest` 的岩浆泡点阵断言 |
| 飞龟的视觉 | 已绘制带白色翅膀的 16×24 两帧点阵（`EnemyArt.PARATROOPA_A/B`），A 帧翅在 `y0..y3`、B 帧下压到 `y3..y6`，白点数各 27 但位置差三行，形成扑翼；绿/红飞龟分别用龟/红龟子调色板 | `UiSelfTest` 的「飞龟点阵与绿龟不同」「两相位不同」两条断言 |
| 云龟（`$11`）/ 刺猬（`$12`）/ 锤子兄弟（`$05`）的 CHR 偏移 | 三者都登记在 asm:13597 `EnemyGfxTableOffsets`：`$05`→`$a8`、`$11`→`$90`、`$12`→`$24`，每帧 6 字节、第 2 帧 `+$06`（asm:13552 表内）。子调色板按 asm:13603 `EnemyAttributeData`：`$05`→`$01`、`$11`→`$01`、`$12`→`$02`，即组 5/5/6（本项目口径「组号 = 4 + 属性值」）。**这三条分支曾经全都漏写**，`Renderer.enemyOffset` 落到 `-1`，真 CHR 下云龟/刺猬被静默画成 Goomba、锤子兄弟退回占位点阵 | `UiSelfTest.specialEnemyGfxRows()` 15 条：表内首字节、`enemyOffset`/`enemyPalette` 映射、三者互不相同且不落在 Goomba 的 `$54`、以及「盒高 16 的云龟/刺猬精灵顶越过盒顶 8px」这条只有 3 行 24px CHR 布局才成立的黑盒断言。变异验证：`Lakitu` 分支改 `-1` → 2 条失败；`Spiny` 改返回 `GOOMBA` → 2 条失败 |
| 库巴（`$2d`）与库巴火（`$15`） | 5 点血、不可踩、踱步夹紧在出生点邻域、周期性跳跃、世界 ≥6 吐火；`BowserFlame` 水平飞行、撞地形/超时消亡、碰上即受伤。**数值为本项目给定值，非取自反汇编**（工作区无 asm 源可核对） | `SelfTest.bowser()`（血量字面量锁定、不可踩、跳跃、吐火世界门槛、火焰消亡三途）；视觉为 `EnemyArt` 占位点阵，`EnemyGfx` 暂无 `$2d/$15` 真实偏移 |
| 乌贼 Blooper（`$07`） | 不受重力、上下脉冲游动、朝玩家横向缓漂、可被踩死。**数值为本项目给定值，非取自反汇编** | `SelfTest.blooper()`（有上升/下降段、振幅、不沉底、朝玩家漂、踩死）；已做过「去掉方向翻转」的变异验证 |
| 青鱼 CheepCheep（`$0a`/`$0b`/`$14`） | 游动形态照 asm:9596 `MoveSwimmingCheepCheep`：恒定向左（灰 `$40` = 0.25px/帧，红 `$80` = 0.5px/帧），**只有槽位 ≥ 2 才上下摆动**（asm:9620 前两槽不摆），与出生点 `CheepCheepOrigYPos` 相差达 `$0f` 就翻 `CheepCheepMoveMFlag`（asm:9647-9662，8 帧/px）；判定盒 `$09` = (3,14)-(13,20) 即 10×6，可踩、不免疫火球。飞鱼 `$14` 照 asm:8420 `InitFlyingCheepCheep`：出生 Y 固定 `$f8`（画面下沿之下）、垂直初速 −5px/帧 + 重力 `$0d`、水平速度查 `FlyCheepCheepXSpeedData`（玩家快跑时用后 4 档）、出生 X 以**玩家**为基准按 d1 位加减、d1 且玩家静止时速度取反。渲染走 `EnemyGfx.CHEEP_F1`(`$48`)，红鱼第二帧 `+6`，子调色板 5 / 红鱼 6 | `SelfTest.cheepCheep()`：ID、判定盒 10×6、可踩、灰/红 8 帧位移 2px/4px、槽位 0 不摆 / 槽位 2 会摆且幅度 ≤15px、飞鱼初始 y=248 与 vy=−5、20 帧后小数累加进位到 −4px、槽位号≥3（近屏敌人数，见疯狂生成器行）时 `flying()` 返回 null、踩死与火球击碎；`UiSelfTest` 2 条：灰/红都落在 `CHEEP_F1` / `+6`。探针口径：`scratch/ProbeGaps.java` 的 `ENEMY_OK` 曾漏 `$0a`，把 2-3 / 7-3 各 1 条灰青鱼误报成「静默跳过」（同 `$1b`/`$1d` 那个坑，**该表与 `SelfTest.enemyCoverage()` 的对照表要一起改**），并补上 `$20-$36` 非敌人过滤。疯狂通道已接通（见下一行）；飞鱼与游动青鱼的速度表是照抄 asm 的，但游动青鱼的 Y 摆动上限/起点是照 asm 复刻而非像素级比对 |
| 疯狂生成器（行 13 的 `$14`/`$17`/`$18`） | 原版 asm:3524-3526 `AreaFrenzy` 把这三种对象写进 `EnemyFrenzyQueue`（**不占对象流字节**），由 asm:7873 `ChkEnemyFrenzy` 在「本帧要投一个敌人」时优先消费：队列非空就只走疯狂通道、本帧不再解对象流，而且即使被计时器或槽位上限拦下也照样清队列（原版的「白取一次」）。`Frenzy` 按相机右缘 `leftBound + 255` 逐条推进调度表（`AreaDecoder.Result.frenzySchedule` 存的是 `列<<4` 的世界像素）；`$18` 为停止（清队列、不出怪）。32 关共 21 个生成器：`$14` 5 个（2-3/7-3/8-4）、`$17` 5 个（2-2/7-2/6-3）、`$18` 11 个。**偏离**：原版 `$14` 的槽位判定看的是敌人缓冲区偏移（asm:8430-8435 `cpx $00`，≥3 就不投），本工程没有 6 槽缓冲，改用「近屏敌人数」顶替（见 `Frenzy.slotsInUse`）——绝不能拿 `enemies.size()` 当槽位号，8-4 场上常驻十几只敌人，那样飞鱼一次也投不出来 | `SelfTest.frenzy()` 26 条：右缘压线才入队、`$14` 当帧投飞鱼（y 仍在画面下沿之外）+ 回填 `FrenzyEnemyTimer`、计时器未归零时白取一次、`$17` 陆地投子弹比尔（x = 屏幕右缘 + 32）、水下投游泳青鱼、`$18` 不出怪、场上已有同号敌人则取消、槽位号到上限不投但计时器照填、以及「远处敌人不占槽位」的 8-4 回归。变异验证 4 项均被捕获：槽位口径退回 `enemies.size()` → 「远处敌人不占槽位」报红；去掉 `alreadyPresent` 取消 → 2 条报红；去掉 `$14` 计时器门控 → 「白取一次」报红；把水下判断改成 `false` → `$17` 两条报红 |
| 水域标志接线 | 水下关（`Level.Background.UNDERWATER`）构造与重生时把 `Player.swimming` 置 true。此前该字段**全代码库从未置位**，水下关实际跑陆地物理 | `SelfTest.underwaterFlag()`（2-2 为 true、1-1 为 false、重生后仍为 true） |
| 水下关水面夹紧 | 两处 `asm` 判据把玩家挡在水面附近，此前都缺：①asm:5937-5944 `ProcSwim`——泳态每帧重选力后**还要**覆盖一次：`Player_Y_Position < $14` 时 `VerticalForce = $18`（`Tuning.WATER_UP_FORCE` 早就有常量，但全仓无引用，是死常量）；②asm:6124-6134 `ProcJumping`——泳态且 `Y_Position < $14` 时把 `Player_Y_Speed` 清零（"keep player from swimming above water level"）。缺这两条时水下关上方没有瓦片，连按 A 可以一路游进地图外的空白区：实测 2-2 用 `scratch/WaterTopProbe` 升到 **y = -1426px**（约 -89 行）后向右漂，这才是当初「跑到第 281 列」的真正成因——玩家夹紧只做了水平方向，垂直方向没人管。顺带修掉 `Player.waterArea` 这个**从没被置 true** 的旁路字段：asm:6135-6139 判的就是 `AreaType == 0`，与 `SwimmingFlag` 同源，改用它后水关站在瓦片上时速度上限才走对档（陆地 24 / 水里 16） | `SelfTest.waterSurfaceClamp()` 7 条：2-2 连按 A 1500 帧 `minY >= -16`（修复前 −1222px）、深水按 A 拿到 −2、水面附近按 A 的 vy 被清零、水面每帧吃 `$18` 而深水吃 `$0a`、水/陆速度上限差一档。变异验证 3 项均被捕获：清速度那段改成 `false` → 「不会升出屏幕顶部」+「vy 清零」两条红（minY=−1222）；`$18` 覆盖改成 `false` → 「每帧按 $18 加力」红（expected=24 actual=10）；`waterArea→swimming` 那段退回 `false` → 「水里上限」红（expected=16 actual=24）。32 关 `Probe32Play` 3000 帧仍 ok=32 bad=0，2-2/7-2 玩家最远列 192（宽 208），不再越界 |
| **已知缺口**：飞龟的行为细节 | 落地后是否重新长翅膀、踩踏音效是否用 `Sfx_Kick`（原版无独立符号）未实现 | `src/model/Paratroopa.java` 类注释「已知未实现」 |
| 循环命令（行 13 索引 45，`$4b`）——4-4 / 7-4 / 8-4 的城堡回环 | 11 处对象：4-4 页 4/8、7-4 页 3/4/5/7/8/9、8-4 页 3/7/14（末处 `b1=$cb` 兼置 d7）。机制照 asm 逐段复刻：跳转表项 `LoopCmdE` 是空桩 `rts`（asm:3455），解析器只在 asm:3400-3404 置 `LoopCommand` 标志；结算在 `ProcLoopCommand`（asm:7827）——仅当「页首事件」发生时用「世界号 + 渲染器当前页 + `Player_Y_Position` **精确相等** + 站在地面」比 11 条表（`LoopCmdWorldNumber/PageNumber/YPosition`，asm:7788/7791/7794），页号不命中时**不清标志**（所以门控页≠对象页：4-4/7-4 是对象页 +1，8-4 是 +3/+4/+2）；判失败走 `ExecGameLoopback`（asm:7797-7825）：相机与玩家各减 4 页、`EnemyDataOffset`/`EnemyObjectPageSel`/`AreaObjectPageSel` 清零、`KillAllEnemies`；世界 7 另有 `MultiLoopPassCntr`/`MultiLoopCorrectCntr`（asm:7849-7866）——连过 3 处且 3 处都站对才放行，站错也算一次经过，只要有一次不对就回卷。**唯一的推算口径（非照抄）**：本项目整关预解码、没有流式「渲染器当前页」，改用 `World.parserPage() = 相机页 + 1`（依据：原版缓冲 2 屏、渲染领先一屏）；这一条无 ROM 实测支撑，差分时优先怀疑 | `SelfTest.loopCommand()` 53 条 + 5 项变异（门控页去掉 +1 / 去掉「只在页首结算」/ 世界 7 不比较站对次数 / Y 改 ±1 容差 / 回卷不移动相机）全部被捕获，分别报红 4/3/2/4/1 条。数据侧断言：32 关共 11 处、只有这三关有、三张表各 11 项、`AreaDataOfsLoopback` 首末项 `$12`/`$40`。**端到端不可观测**：这三关用「只按右+遇阻就跳」的机器人最多到第 14-32 列（`scratch/LoopGateProbe` 门控命中 0 次），迷宫第一道墙就挡死 |
| 计分与经济 | 踩踏连锁、金币、1UP、顶块 | 同上 |
| 背景/前景装饰 | `BSceneDataOffsets`/`BackSceneryData`/`BackSceneryMetatiles`/`FSceneDataOffsets`/`ForeSceneryData` 逐项抄入（asm:3082-3160） | `src/model/AreaDecoder.java` 的 `areaScenery` 自测 + `Renderer` 侧像素计数 |
| 暂停（S-07） | `PauseRoutine`（asm:852-883）+ 主循环冻结点（asm:783-843）：回车按下沿切换、`$2b` 去抖 43 帧、暂停时整段逻辑与计时器跳过、提示音占方波1 双音 42 帧（asm:15073-15088）、音乐指针冻结而非重置 | `UiSelfTest.pauseFreezesWorld()`（世界帧号冻结/恢复、去抖、曲目不换）+ `AudioSelfTest.pauseCueAndMusicFreeze()`（音高节奏、暂停期间输出为零但提示音有声、位置不动）；细节见 `docs/04-detailed-design.md` §7.1 |
| 背景 pattern table 偏移 | SMB1 初始化把 PPUCTRL 写成 `%00010000`（asm:678-679），bit4=1 → 背景 pattern table 在 $1000、精灵在 $0000。因此 asm 里所有背景 tile 号（`MetatileGraphics` 四表、`TopStatusBarLine` 文案字节）都是**相对 PT1** 的，8KB CHR 里要 +256 | `UiSelfTest.bgTileBase()`：用「前 256 块全透明、后 256 块全色号 3」的合成 CHR 断言偏移生效、换基址后缓存失效、占位表不受影响、越界报错 |
| 玩家精灵接 CHR | 玩家 tile 号来自 `PlayerGraphicsTable`（asm:14400），属**精灵表 PT0**，不能叠背景的 +256。`ChrSheet.spriteIndices` 恒按 PT0 解码、独立缓存；`drawSpriteTile` 在占位表上返回 `false` 让渲染回退到 `SpriteArt` | `UiSelfTest.bgTileBase()` 补 3 条：精灵恒读 PT0、与背景缓存互不污染、占位表回退 |
| HUD 接真实字形 | 状态栏 tile 号来自 `TopStatusBarLine`/`StatusBarData`（asm:1638/2520），属背景表（+256）。CHR 加载后 `Renderer.hudFont()` 返回 `ChrFont`，逐像素取 CHR 字形；否则 `BitmapFont` 手绘占位 | `UiSelfTest.realChrChangesScreen()`：占位与真实两张图状态栏带必须不同（证明切到 ChrFont），且两种来源都有字迹 |
| 关卡子调色板 | 四张 32 字节表：水面 asm:2239、地面 asm:2251、地下 asm:2263、城堡 asm:2275。`Renderer.render` 按 `Level.background()` 选表 | `UiSelfTest.areaPalettes()`：四表尺寸、水面精灵 4 组首色 `$22`（水里泛蓝）、换表改变取色 |
| 道具精灵接 CHR | 图块编排来自 `PowerUpGfxTable`（asm:13476，`src/ui/PowerUpGfx.java`）：四种道具 × 4 字节，上左/上右/下左/下右。**火焰花与星星的左右两格是同一个 tile 号**，原版靠 asm:13531 `FlipPUpRightSide` 给右列置 OAM 的 `$40` 做水平镜像，不是两张图。属性表 asm:13482 `PowerUpAttributes`=`$02,$01,$02,$01` 即子调色板下标 6/5/6/5，与 `ItemArt.PALETTE_*` 同口径。精灵仍走 PT0。**精灵顶与判定盒同顶**：原版 asm:13486-13489 的 sprite Y 是 `Enemy_Rel_YPos + 8`，但原版判定盒（`Enemy_BoundBoxCtrl=$03` → `BoundBoxCtrlData[3]` 的 y 偏移 `$09`、高 `$15`）比精灵更低更长；本项目把判定盒简化成 16×16 且落地按「盒底贴块顶」夹停（`Item.stepWalking`），照抄 +8 会让道具半埋进块里 | `UiSelfTest.itemSpritesUseChrTable()`：表长与逐行 tile 号、只有火焰花/星星镜像、以及用合成 CHR 的主对角线图块断言「16×16 掩码关于中线镜像对称且不关于 8 列平移重复」（少镜像即两条同时失败） |
| 火球与爆炸接 CHR | 火球图块 `tile = $64 ^ ((FrameCounter>>2)&1)`（asm:14243），即 `$64`/`$65` 每 4 帧换；属性写 `$02`，且 `(FrameCounter>>3)&1` 时 `ora %11000000`（asm:14247-14251）——**横竖同时翻 = 180° 旋转**，不是单方向镜像。爆炸 `ExplosionTiles = $68,$67,$66`（asm:14256）三帧，每帧只有**一个**图块号，asm:14268-14300 用 `DumpFourSpr` 把同一 tile 填进 4 个槽位、靠「不翻/竖翻/横翻/双翻」拼成 16×16，所以不是「4 张不同的图」。调色板按属性 `$02` 取第 6 组（`$0f,$16,$30,$27`，同火焰 Mario）——`FireballArt` 早先写 4 是误把「火焰配色」当成第 4 组，已统一到 `FireballGfx.PALETTE` | `UiSelfTest.fireballSpritesUseChrTable()`：图块号/爆炸帧表/调色板 6/8 帧翻转节拍，并用「左上一个点」的合成图块（主对角线在 180° 下自重合，检不出双翻）断言爆炸四个槽位的旋转关系。变异验证：去掉全部翻转位 → 3 条同时失败；爆炸三帧写成同一帧、`$65` 写成 `$66`、翻转恒 false，各被对应断言抓住 |
| 敌人对象号与侧向撞击（A6） | `Enemy.id()` 逐类返回 asm:596-625 的对象号（Goomba $06 / 绿龟 $00 / 铁头 $02 / 红龟 $03 / 锤子兄弟 $05 / Blooper $07 / Podoboo $0c / 食人花 $0d / 绿跳龟 $0e / 红飞龟 $0f / 飞绿龟 $10 / Lakitu $11 / Spiny $12 / 火棒 $1b-$1f / Bowser $2d）。**踩踏判定的 ID 分支**（asm:11377-11390）：下落（`vy>0`）无条件算踩；上升或静止时只有 ID ≥ $07 且 `Player_Y+12 < Enemy_Y` 才算踩——这条「从侧上方向碰大敌人也踩」的宽容判定此前写不出来，因为接口没有 ID。**侧向撞击**（asm:11393-11522）：玩家从侧面碰到敌人时，若敌人正背离玩家，先让它掉头再让玩家受伤；两条分支都以 `InjurePlayer` 收尾，唯一可见差异就是这一下转身。转身例外表照 asm:11683-11700 的**判定顺序**：食人花/Lakitu/锤子兄弟不转，Spiny($12)/绿跳龟($0e) 虽 ≥ $07 仍必须转，其余 ≥ $07 不转 | `SelfTest.enemyIdsAndSideCollision()` 33 条：16 个对象号逐项对表、转身例外表（含 Spiny/绿跳龟「虽 ≥ $07 仍转」）、`movingDir()` 由 `vx` 推导、`vy==0` 时 Blooper 偏上可踩而 Goomba 同位置仍受伤的对照、背离玩家时掉头。变异验证 5 项全部被捕获：`movingDir` 左右写反（2 条）、Spiny/绿跳龟从例外表移除（2 条）、去掉 ID ≥ $07 宽容分支（`defeated=false`）、把 `id<0` 之外也算大敌人（13 条，含既有的大 Mario 受伤降级断言）、侧向撞击不叫转身（2 条） | 逐帧对齐仍未做（§4 V2）；转身只改水平速度，不涉及 `Enemy_MovingDir` 的其余用途 |
| 敌人之间碰撞（A4） | 滑行壳撞死其它敌人 / 普通敌人互撞掉头，照 asm:11547-11605 `EnemiesCollision` + asm:11624-11685 `ProcEnemyCollisions`。**这段最容易读反**：判「谁是主动方」用的是 `Enemy_State >= $06`，而滑行壳的 state 是 `$03 \|\| d7 = $83`（asm:11352 踢壳时置 d7），静止壳 `$02`、行走 `$00` 都跨不过这条线——**是那条 d7 把滑行壳推进了「主动方」一侧**，把 $06 当成「缩壳」会得出「壳自己被撞死」的反向结论。已实现：滑行壳撞死敌人 + 按 `ShellChainCounter` 记 `$04+计数` 分（asm:11650）；两只滑行壳对撞先手记 1000 分后同归于尽（asm:11636-11642）；两只普通敌人互撞各掉头（走 `EnemyTurnAround` 例外表，与玩家侧撞同一条）；`Enemy_CollisionBits` 去抖（asm:11580-11598，滑行壳例外，每帧都吃）；入口过滤 ID ≥ `$15` / Lakitu / 食人花（asm:11556-11564）、水下关整段跳过（asm:11554）、`FrameCounter` 隔帧（asm:11550）。新增 `Enemy.shellDefeat()` 区分 `ShellOrBlockDefeat`(asm:11173) 与 `kill()`：行走态的龟被壳撞是**当场死**，不是缩壳 | `SelfTest.enemyVsEnemyCollision()` 14 条：滑行壳撞死 Goomba 且壳继续滑、连撞计数 +1、互撞双向掉头、仍叠着不重复掉头、双滑行壳同归于尽、食人花不被撞、行走龟被撞当场死（对照断言先确认它在 WALKING）、水下关不判、扁掉的 Goomba 不参与。变异验证 5 项全部被捕获：主动方判反（3 条红）、去掉去抖（1 条红）、`shellDefeat` 退化成 `kill`（1 条红）、水下判断改种（7 条红）、食人花过滤移除（2 条红） | ①`ShellChainCounter` 用全局一个计数，原版是 per-shell（两颗滑行壳共存时会串分）；②屏幕外过滤（`EnemyOffscrBitsMasked`）未做，整个「敌人屏幕外冻结」都没实现；③壳的复活计时器仍恒 0，`KickedShellPtsData` 查表未实现 |
| 踩踏音效与飞龟降级（A5） | 澄清了台账里挂着的两个疑问。**①飞龟落地不会重长翅膀**：原版只有 `ChkForDemoteKoopa`（asm:11482-11500）一条单向降级——`and #%00000001` 把 ID `$09/$0e/$0f/$10` 变成 `$00/$01`，`sty Enemy_State,x` 把状态归零（落成「正常行走龟」，不是缩壳），再没有任何路径把 ID 改回去。**②踩踏音效**：asm:11444 `Sfx_EnemyStomp` 对**所有**可踩敌人都发，飞龟此前整个漏掉（踩上去无声）、乌贼 `stomp()` 直接调 `kill()` 发成了火球的 `Sfx_EnemySmack`。同一分支还补了：400 分（asm:11493 `lda #$03`）、`EnemyFacePlayer` 降级龟转身面对玩家 + `DemotedKoopaXSpdData`（asm:11291 `$08/$f8`）按朝向定速 | `SelfTest.stompSoundsAndParatroopaDemote()` 12 条：踩飞龟有 stomp 音、本体消失就地换 Koopa、降级成 `$00`、玩家在左→朝右、玩家在右→红龟朝左、400 分控制码 `$03`、连跑 120 帧 ID 仍是普通龟（锁死「不重长翅膀」）、踩乌贼发 stomp 不发 kick、火球打乌贼仍发 kick。变异验证 3 项全捕获：去掉飞龟 stomp 音（1 红）、乌贼音效退回 kick（2 红）、`EnemyFacePlayer` 恒不转身（1 红） | 玩家弹跳仍走 `World` 统一分支 `STOMP_BOUNCE_SPEED = -4`（asm:11498 `lda #$fc`），未在 `Paratroopa.stomp` 内单独赋值 |
| 隐藏 1-up 块（`Hidden1UpBlock`） | 原版 `Hidden1UpFlag`（`$075d`）为 0 时该对象**整块不落**（asm:4173-4177 `lda Hidden1UpFlag / beq ExitDecBlock`），此时既看不见也撞不到；为真时按 metatile `$60`（Palette1 第 32 项 `hidden block (1-up)`，四个 tile 全是 `$24` 空白）铺一格，肉眼看仍是空的。标志是**一次性**的：块一落下就清零（asm:4176-4177）。置位三途：开局 asm:1042（所以 1-1 有那个著名的块）、通关进 -4 时 asm:5856-5863、走传输区 asm:12322（`World.changeArea` 的 mode 0 分支强制置位，见本表「传输区入口（A11）」）。-4 的判据是 `CoinTallyFor1Ups`（`$0748`，**只增不减、满 100 不清零**）≥ `Hidden1UpCoinAmts[world-1]`，表值 `$15,$23,$16,$1b,$17,$18,$23,$63` 逐字节抄自 asm:5829 | `SelfTest.hiddenOneUp()` 25 条：表值逐项、标志真假对照解码出的 `$60` 格数（1 / 0）、`Level.hasHidden1UpBlock()`、块落下后标志清零与「无块可吃则保留」、世界 3/8 的门槛边界（22/21、99/98）、以及「HUD 金币满 100 归零而这份累计到 100」的两笔账对照。变异验证 4 项全部被捕获：`>=` 改 `>`（2 条）、去掉「标志假则不落块」（`expected=0 actual=1`）、去掉「块落下吃标志」、`addCoin` 漏自增（`expected=100 actual=99`）。32 关普查：每个世界的 -1 各含 1 个该对象（`scratch/Hid1UpCensus.java`） |
| 藤蔓与攀爬（A8） | 攀爬是「状态 3 + 藤 metatile `$26`」两件事：`CheckSideMTiles`（asm:12150-12157）侧向探点命中 `$26` 且 `Player_Y_Position >= $20` 时调 `PutPlayerOnVine`（asm:12205-12240）——只清 `Player_X_Speed`、按 `ClimbXPosAdder`（`$0e,$04,$fc,$f2`，朝右 `$f9`/朝左 `$07` 吸附）改 X、置 `Player_State=3`，**不碰** `Y_Speed`/`Y_MoveForce`/`Player_YMF_Dummy`/`ClimbSideTimer`。上下由 `ClimbingSub`（asm:5880-5905）按 `Climb_Y_SpeedData`（`$00,$ff,$01`）与 `Climb_Y_MForceData`（`$00,$20,$ff`）选档：上 −1px/帧且每 8 帧被 `$20` 进位抵掉 1px（8 帧上移 7px），下 +1px/帧（8 帧 15px），都不按原地不动；左右是**换朝向 + 沿藤吸附**，`ClimbSideTimer` 冷却 `$18`(24) 帧，冷却期内按键无效。藤 `$2f` 由 `VineBlock`→`Setup_Vine`（asm:6676）在顶 `$56`/`$5b` 时种下，每 2 帧（`FrameCounter` bit1）长 1px 至 `VineHeightData`（`$30`/`$60`），高 ≥ `$20` 后往「藤尖 +$10」那一行写 `$26`（该格非空则不写）；`Setup_Vine` **无同块去重**，每顶一次再种一根 | `SelfTest.vine()` 21 条：顶 `$56`/`$5b` 各出一根且落在砖那一列、藤根 = 砖顶 y、同一块再顶 → 第二根（锁「原版无去重」）、普通块 `$c0` 不出藤、藤高 <32 不写 `$26`、长满 `$30` 后不再生长、长满后砖上两格都是 `$26` 且 `$26` 可穿透、`bit1=1` 的帧才长 1px、世界层 20 帧只长 9~11px（锁生长节奏）、左右抓藤的状态与吸附 X（`列×16∓7`）、抓藤清水平速度、余数 `$5/$a` 落在窗口外不抓、头顶探点碰 `$26` 不进攀爬、上/下/横移与换向冷却。变异验证 4 项全部被捕获：生长改读 bit0 + `stepVines()` 重复调用（2 条红）、`CLIMB_SNAP_X` 取反（2 条红）、`climbSub` 去掉 `collisionBits` 掩码（2 条红）、`grabVine` 多清 Y 速度/小数/`ClimbSideTimer`（5 条红）。端到端探针 `probe/VineProbe2.java`：顶砖→长满→抓藤→上爬 30 帧 y 48→21→下爬 10 帧 →41，全程 `state=3` | ①藤只种不回收：原版 `KillVine`（asm:6736-6742）在玩家离开藤后清 `VineObjOffset`/`VineHeight`，本作 `$26` 瓦片与 `Vine` 对象都留着（`Vine` 长满即停，不再占帧开销）；②`$26` 写到 `TileMap` 而非原版块缓冲，故藤「卷上去」时不会像原版那样在屏幕外顶出瓦片；③`PlayerCollisionBits` 语义已按 asm 改成「位为 1 = 该方向空」（`ImpedePlayerMove` asm:12349-12351 `eor #$ff / and` 清位），早先是反的 |
| 背景配色控制（A10） | 原版 `BackgroundColorCtrl`（`$0744`）有两个来源：**区域头第一字节低 3 位 ≥ 4**（asm:4404-4412 `and #%00000111 / cmp #$04`，< 4 才是前景装饰）、**行 14 对象 b1 的 d6 置位**（asm:3553-3565 `Alter2`：低 3 位 ≥ 4 时写 ctrl 并把前景装饰清零；d6 清零则走 `Alter1` 只改地形/背景装饰）。它决定两件事：①`$3F00` 通用背景色 = `BackgroundColors[ctrl ? ctrl : AreaType]`（asm:1427 前 4 项 `$22,$22,$0f,$0f` 按 AreaType、后 4 项 `$0f,$22,$0f,$0f` 按 ctrl 4-7；原版经 `$3F10` **镜像**写入 `$3F00`，asm:1461-1470）；②整套调色板——`BGColorCtrl_Addr`（asm:1424 `$00,$09,$0a,$04`，索引 ctrl-4）按 ctrl 选：4→`$00` 不换、5→`$09` `DaySnowPaletteData`、6→`$0a` `NightSnowPaletteData`（这两张只覆盖 `$3F00-$3F03` 四字节，组 1-3 仍来自 AreaType）、7→`$04` `CastlePaletteData`（整 32 字节）。32 关解码结果：3-1/3-2=6（夜色）、3-3=4（黑天）、5-1/5-2/7-1=5（白天雪地）、6-1/6-2=4（夜）、6-3=7（城堡配色），其余为 0。此前这七类关全按「地面关蓝天」渲染 | `SelfTest.backgroundColorCtrl()` 52 条：两个来源分别覆盖（3-3 头 `$94`→4、5-1 头 `$95`→5、6-3 头 `$97`→7，3-1 靠行 14 对象 `$66`→6）、头部低 3 位 < 4 时归前景装饰、d6 清零的 `$07` 不动 ctrl、后出现的 ctrl 覆盖先出现的、32 关全表逐关对值；`UiSelfTest.backgroundByColorCtrl()` 13 条：`BackgroundColors` 8 项取值、ctrl=5/6 只换组 0 而组 1-3 不动、ctrl=7 整表换城堡、ctrl=4 不换且不改原表、`Renderer.skyNesIndex`、以及整帧渲染的天空像素。变异验证 4 项全部被捕获：头部 `>=4` 改 `>4`（5+1 条）、去掉行 14 来源（7 条）、ctrl=7 分支失效（2 条）、ctrl=5 不换组 0（2 条） | ①行 14 的 `Alter2`/`Alter1` 中途改写 `ForegroundScenery`/`BackgroundScenery` 已按列实现，见下一行「行 14 改写装饰（B1）」；②`$3F00` 在原版只在入场 palette 阶段写一次，本工程取「对象流最终值」整关一次，对现有数据等价（3 处 ctrl 对象都在 page 0）；③占位 CHR 下 `chr.isLoaded()` 为假、不应用子调色板，故无 ROM 时只有天空色变化可见 |
| 行 14 改写装饰（B1） | 行 14 对象（跳转表索引 `$2e` `AlterAreaAttributes`，asm:3536-3565）按 b1 的 d6 分两支，**只影响其后各列**：`Alter1`（d6 清零，asm:3539-3551）写 `TerrainControl = b1 & $0f` 与 `BackgroundScenery = (b1 & $30) >> 4`，不碰前景；`Alter2`（d6 置位，asm:3553-3565）取 `A = b1 & $07`，`A < 4` 时只写 `ForegroundScenery = A`，`A >= 4` 时写 `BackgroundColorCtrl = A` 并**把 `ForegroundScenery` 清 0**。生效列是对象所在列的**下一列**：`ProcessAreaData` 挂在 `AreaParserCore` 末尾（asm:3266 `RendBBuf`），且对象要等 `CurrentColumnPos` 等于 b0 高半字节才解码（asm:3459-3464 `BackColC`），故本列装饰早已铺完。同一个 `RenderSceneryTerrain` 里还有一处覆盖顺序：原版先写远景（asm:3198-3206 `SceLoop1`）、再写前景（asm:3207-3212），**前景同格覆盖远景**；此前本工程按「两者都只填空格」处理，远景反而压住了前景。32 关普查：`Alter1` 221 例、`Alter2` 低 3 位 < 4 共 24 例、≥ 4 共 3 例。对照改动前后的解码指纹，本项改变 13 关（3-3、8-3、4-1、3-1、1-4/5-3、2-4/7-4、2-1、4-4、6-3、6-1、8-1、7-1、5-4），其中「前景压远景」单独影响 4 关（3-3、8-3、1-4/5-3、2-4/7-4） | `SelfTest.alteredScenery()` 36 条：合成关覆盖 `Alter1` 改背景（生效列前一列仍是云、生效首列即山）、`Alter2` 低 3 位 2 只改前景且不动 ctrl/背景、低 3 位 4 写 ctrl 并把前景清 0（改前有墙 / 改后无墙 / 头部字段仍记初值）、前景压远景（同格有、无前景对照）、前景墙的行范围（第 5-10 行）且不挡人；实数关对照 3-3 第 153/154 列（云 → 墙）、8-1 第 6/7 列（有墙 → 无墙）、6-1 第 6/7 列（行 14 `$44` 归零前景）。变异验证 4 项全部被抓：生效列少 `+1`（4 条红）、`Alter2` ≥ 4 只改 ctrl 不归零前景（3 条红，含 6-1 实数关）、`Alter1` 的 d5-d4 取错位（4 条红）、改回「前景只填空格」（4 条红） | ①32 关里每处 `Alter1` 的 d5-d4 取值都恰好等于当时的背景装饰值（如 3-3 的 `$10` 对头部 `$11`、8-3 的 `$31` 对 `$b1`），所以「背景装饰逐列改写」在现有数据上没有可见差异，做成逐列是为语义正确；②`BackgroundColorCtrl` 仍是整关单值（`$3F00` 原版只在入场 palette 阶段写一次，见上一行 ②）；③装饰仍只填「地形与对象没占到的格」，与原版「先装饰、后地形/对象」等价；但原版装饰也参与块缓冲下限过滤（asm:3268 `ChkMTLow`），本工程未复刻——32 关里没有会被这道过滤清零的装饰 metatile，故无差异 |
| 开场横管 `IntroPipe` | 行 13 对象的跳转表下标 **34**（`IDX_ROW13 + 0`，asm:3516 `dc.w IntroPipe`；asm:3786 实现）。此前**未实现**，导致 `$29`「管道过场区」一解码就抛「未实现的对象」——世界 1/2/4/7 各有一个该区（1-2/2-2/4-2/7-2 的入场过场），所以 `LevelLoader.load(w, stage)` 一直刻意跳过 area 1。几何是「出口管 + 常量的行号」：长度被 `ldy #$03 / jsr ChkLrgObjFixedLength`（asm:3788）钉成 3（**覆盖 b1 低 4 位**，1-2 的 b1 是 `$40`）→ 共 4 列；`ldy #$0a` 交给 `RenderSidewaysPipe`（asm:3819）后 `dey dey` 得 `$05=8`、管口行 `x=$05+1=9`，于是竖直段从第 0 行铺 8 行、管口落在第 9/10 行（出口管是 `x=b1&$0f-1`，其余 metatile 表 `SidePipeShaftData/SidePipeTopPart/SidePipeBottomPart` 完全共用）。返回后 carry 未置位（只在前两列，`SidePipeShaftData[$03]/[$02]` 都是 `$00`），就把第 **0-6 行无条件刷空**、第 7 行写竖管口——asm:3792 的注释写明了理由："because otherwise it will look like exit pipe"。这个竖管口的取值是 `lda VerticalPipeData,y` 用 `y=$08` 越过 8 项表读出来的，实际读到紧跟表后的 `VerticalPipe` 首指令字节 **`$20`**（`INTRO_PIPE_SHAFT_END`） | `SelfTest.introPipeArea()` 30 条：世界 1/2/4/7 四处 `$29` 的 ptr / 宽 32 / 入场方式 7，`(world, stage)` 表仍把 1-2 落到 `$c0` 而非过场区，管口 4 列第 9/10 行的 8 个 metatile（`$1c/$1d/$1e/$15`、`$1f/$20/$21/$15`），竖管口只出现在第 12/13 列第 7 行、第 8 行空，竖井第 0/6 行被刷空，以及世界 3 没有该区。变异验证 2 项全捕获：把清空循环上限改 0 → 「竖井行 0/6 被清空」报红（`actual=$14`）；不写竖管口 → 第 7 行两条报红（`actual=$14/$15`） | ①原版这两列是「先画竖井、后无条件刷空」，本工程同样先 `renderUnder` 再直接 `buf[r][col]=0`（不复刻 `ChkMTLow` 的块缓冲下限过滤，32 关数据里无影响）；②`$29` 的「从管道走出」过场动画本身仍属管道进入子系统（台账 `t_efb78164`），本行只解决「该区能解码 + 图形正确」 |
| 藤/食人花槽位（A12） | 澄清 asm:8004 `CheckFrenzyBuffer` 真实语义（原文 `tools/ref/smbdis.asm:8004-8017`）：先看 `EnemyFrenzyBuffer`（$06cb，与行 13 的 `EnemyFrenzyQueue` $06cd 是**两套独立单元**），非空就写进 `Enemy_ID,x`；为空时**仅当 `VineFlagOffset == 1`** 才把 `VineObject`($2f) 写进槽位。**它完全不处理食人花**——食人花走 `VerticalPipe`（asm:3859）`jsr FindEmptyEnemySlot`，槽满 `bcs DrawPipe` 跳过生成。**本作无需复刻，是模型等价而非遗漏**：①藤永不与敌人抢槽——`VineBlock` 是 `ldx #$05`（asm:7353）硬编码末槽，`FindEmptyEnemySlot` 只扫槽 0-4（asm:3903 `cpx #$05`），两者调用域不相交；本作用 `Vine` 独立列表承载，行为等价。②食人花由 `World.spawnPiranhaPlants`（World.java:668）按 `pipes()` 一次放完，差异只在「原版槽满可能少一只」，而本作无 6 槽上限，该容量语义在 `Frenzy.slotsInUse` 以「近屏敌人数」近似保留。③`EnemyFrenzyBuffer` 通道的其它用户（Lakitu 投 Spiny $12、Bowser 吐火 $15、烟花 $16）本作各自由 `Lakitu`/`bowserFlames`/烟花逻辑直接投放，不占缓冲 | `SelfTest.vine()` 补 2 条（⑮）：顶出 3 根藤后 `enemies.size()` 不变（藤不占敌人槽）、3 次顶块得到 3 个独立 `Vine`。变异验证：让 `spawnVine` 同时 `enemies.add(new Goomba(...))` → 「藤不占敌人槽」立即报红（`expected=0 actual=3`） | ①原版「藤占槽 5」这一特殊槽本作不存在（槽 5 本来就不给普通敌人），对本作可玩内容无可观测影响；②食人花「槽满不生成」的上限未复刻，见上；③台账原表述「`CheckFrenzyBuffer` 的藤蔓/食人花槽位逻辑」把两条不相干的通道并成一句，已订正 `EnemySpawner.java:20-52` 类注释 |
| 传输区入口（A11） | 对象索引 39 的 `ScrollLockObject_Warp`（asm:3567-3580，原文 `tools/ref/smbdis.asm`）比 40/41 多两件事。**① 定 `WarpZoneControl`**（$06d6）：`ldx #$04` 起，`WorldNumber != 0` 加一次、`AreaType == 1`（地面）再加一次→ 世界 1 = 4、世界 > 1 非地面 = 5、世界 > 1 地面 = 6。**② `lda #PiranhaPlant / jsr KillEnemies`**——把食人花全部失效。之后照常翻转 `ScrollLock`（本条本作早已按 40/41 同处理）。32 关实测只有**两处**：`1-2` 列 198（地下关、世界 1 → 4）、`4-2` 列 230（地下关、世界 4 → 5）。世界 > 1 地面档（6）在原版表里是 `$08,$07,$06` 数据残留，实际关卡不可达。**③ 真跳关**（asm:12285-12327 `WarpZoneObject`）：传输区里的竖管按 ↓ 时 `WarpZoneControl != 0` 就改走跳关分支——`(control&3)<<2` 取 `WarpZoneNumbers`（`World.java:243`）行基址，玩家 X `< $60` 左管、`$60-$9f` 中管、`≥ $a0` 右管，取到的世界号即目标世界，再去 `FindAreaPointer(world, 0)` 拿该世界第 1 区；入口页 0、`AltEntranceControl` 0、强制 `inc Hidden1UpFlag`（asm:12322） | `SelfTest.warpZone()`：32 关对象普查（两处、列号、`areaType`）、开局 `warpZoneControl == 0`、相机未到该列时「值仍为 0 且食人花一只未死」、越过 1-2 列 198 后 `== 4` 且 4 只食人花全灭、越过 4-2 列 230 后 `== 5` 且 2 只全灭、合成关卡覆盖三档编号（4 / 5 / 6）；**⑦ 真跳关 20 条**（`warpJump` 在合成关卡里铺真管口 `$10/$11`，按 ↓ 走完整换区计时器）：左/中/右管分别 → 4-1 `$22` / 3-1 `$24` / 2-1 `$28`，`stage=1`、页 0、alt 0、`Hidden1UpFlag` 为真；4-2 左管（表项 `$24`）判不通并交还 `SUB_PLAYER_CTRL`、中管（`$05`）→ 世界 5；**⑧ 选管按屏幕坐标 6 条**（相机 leftBound 钉在 2817，复现真实 1-2 传输区三根管 col 178/182/186 的屏幕 X = 39/103/167）：分别选中 4 / 3 / 2，以及「同一根管仅把相机右移 40px 就从世界 3 变世界 4」。这一组是**回归性质**——修 `applyWarpZone` 之前它 4 条红（`actual=2`），见右列 ③。变异验证 3 项全部被捕获：编号映射坍塌成恒 4（3 条红）、去掉杀食人花（2 条红，1-2 与 4-2 各一条）、忽略相机页无脑触发（2 条红：「值仍为 0」「食人花一只未死」都翻成 actual=4/0）；另新断言对「去掉 `- camera.leftBound()`」捕获 4 条 | ①**已知偏离**：`WarpZoneNumbers` 里的 `$24` 是原版 minus world 的数据残留，本工程世界号只有 1-8，取到表外值就当「这根管不通」（原版会跳进 `$24` 世界）；实际影响 4-2 传输区的左右两根，只剩中管有效；②**横幅已实现（2026-12-07）**：`WriteGameText`（打印「WELCOME TO WARP ZONE」与三个世界号）由渲染层照抄原版 tile 序列，见下条「传输区横幅」；③**已修的 bug（2026-12-07）**：`applyWarpZone` 原先把 `Fixed.px(player.x)`（**世界**坐标，`Player.java:23`）直接和原版屏幕内门限 `$60/$a0` 比较。合成自测把管放首屏（世界=屏幕），掩盖了这点；实测 1-2 传输区三根管世界坐标 2856/2920/2984 全部 `≥ $a0` → **三根管全跳世界 2**，左管去 4、中管去 3 永远进不去。asm:12298 读的是 `Player_X_Position`（屏幕内），故改为 `Fixed.px(player.x) - camera.leftBound()` |
| 传输区横幅（`WriteGameText`） | 原版 asm:1669-1676 `WarpZoneWelcome` 把正文写进 name table `$25,$84`（= **行 12 列 4**）起 21 个 tile，逐字节 `$20 $0e $15 $0c $18 $16 $0e $24 $1d $18 $24 $20 $0a $1b $19 $24 $23 $18 $17 $0e $2b`，即「WELCOME TO WARP ZONE!」；asm:1760-1770 `PrintWarpZoneNumbers` 再把 `WarpZoneNumbers` 的 3 个字节写进 `$26,$25` / `$26,$2d` / `$26,$35`（= **行 17 列 5 / 13 / 21**）。**这 3 个字节一物两用**：`$04` 既是字形 '4' 也是世界 4（`GetWNum` 用 `dey` 换成世界号），`$24` 既是空格 tile 也是 minus world 37，故 4-2 横幅只看得见中间那个数字、左右两格天生是空的。本作按屏幕坐标画（`Renderer.java:259` `drawWarpZoneBanner`）：触发它的 `ScrollLockObject_Warp` 同帧就翻转 `ScrollLock` 钉住相机，name table 的固定地址与屏幕固定位置等价；状态栏占顶部 4 行（32px），故「name table 行 r」在屏幕上就是 `y = 8r`，正文落在 `y=96..103`、世界号落在 `y=136..143` | `UiSelfTest.warpZoneBannerDrawn()` **22 条**：拿一对**只差 `warpZoneColumns`** 的同形世界（入口列 4 落在第 0 页 → 首帧即触发，另一份不带入口）做逐像素差分，断言横幅确实出现（`diffBox != null`）、纵向 `y=96..143`、横向不出 `x=32..199`；再逐格核 `'W'` 在列 4、`'!'` 在列 24、列 3/25 干净，三个世界号在行 17 的列 5/13/21、列 9/17 是空档；另验 4-2 档（`WarpZoneControl = 5`）tile 为 `$24/$05/$24`，左右占位**照原版数据不画**、只有中间画 '5'。变异：注掉 `render()` 里的 `drawWarpZoneBanner(img, world)` → **8 条红**（「横幅确实画了」+ 两个首尾格 + 三个世界号 + 4-2 的文字行与中管）；把 `WARP_ZONE_NUM_COLS` 的第三个列 21 改成 20（整体只挪一格）→ 1 条红（「世界号 2 在行 17 列 21」） | ①字体仍是占位点阵：接 ROM 后 `hudFont()` 自动换成真实 CHR 字形，位置/tile 号不变；②「只显示一个数字」是原版 minus world 的数据残留，不是漏画 |

自测现状（`sh run.sh --test`）：

```
逻辑内核 1413 / 差分比对器 25 / 渲染 395 / 音乐层 294     失败 0
```

> 渲染层 395 条中含 `UiSelfTest.itemSpritesUseChrTable()` 8 条（道具 CHR 图块表、右列镜像、以及「镜像真的发生」的反向证据）。镜像那条做过变异验证：把 `PowerUpGfx.rightMirrored()` 临时改为恒 `false`，3 条断言立即失败（左右不对称像素 32、平移重叠像素 16）。 之后火球/爆炸加了 `UiSelfTest.fireballSpritesUseChrTable()` 10 条，同样做过变异验证（去掉翻转位 3 条失败、爆炸三帧退化成同帧被抓住）。旗帜（7 条）、库巴与乌贼（26 条）、云龟/刺猬点阵（7 条）之后，又补了 `specialEnemyGfxRows()` 15 条专门锁「云龟/刺猬/锤子兄弟走各自 CHR 偏移」这张映射表。背景配色（A10）再加 `backgroundByColorCtrl()` 13 条，锁 `BackgroundColors` 8 项取值与 `BGColorCtrl_Addr` 选表（ctrl=5/6 只换组 0、7 整表换城堡、4 不换表），变异 4 项全捕获。青鱼再加 2 条（灰鱼 `enemyOffset` = `$48`、红鱼 = `$48+6`）。管道过场区（`IntroPipe`）再加 `introPipeArea()` 30 条，锁 `$29` 的入场方式 7 与 4 列管口/竖管口几何，变异 2 项全捕获；行 14 改写装饰（B1）加 `alteredScenery()` 36 条，锁 `Alter1`/`Alter2` 的逐列生效与「前景压远景」，变异 4 项全捕获。传输区横幅（`WriteGameText`）再加 `warpZoneBannerDrawn()` 22 条，锁 asm:1669-1676 的行列与三个世界号，变异（注掉渲染调用）8 条红。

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

