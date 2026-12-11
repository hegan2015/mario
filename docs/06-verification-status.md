# 验证状态：哪些核准了、哪些还没有、怎么补

**一句话结论**：逻辑层的数值与数据表**已按公开反汇编逐条核准**（可逐行复核行号）；
1-1 已用原版 ROM **逐帧差分实测通过**（「一直按右」3000 帧 3 段共 1632 帧、无输入 301 帧，零分叉，见 §4），
RAM 探测地址（V3）也已补齐；乌贼也已按 `MoveBloober`（asm:9469）逐条复刻（此前「数值仍非原版」
的说法是反汇编到位前回写的，见 §2 乌贼行）。剩下的只有两件：
**跳跃/踩敌/进管与其 31 关未做差分**、**CHR 图块需用户自备 ROM**（V1/V4/V5）。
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
| 关卡对象表 | 34 area 关卡流 + 34 area 敌人流，共 3372 + 1088 字节 | `python3 tools/gen_area_data.py --check`（应打印「校验通过」）。**再加一层真实 ROM 对照**：`python3 tools/check_levels_against_rom.py` 把 `LevelData.java` 的 68 张表逐字节搜进本机 ROM 的 32KB PRG（ROM 与 asm 是否同源），应打印「命中 66 / 66，未命中 0」（`GroundArea10/16` 的敌人流是只有 `$ff` 的空表，无从比对，标 N/A）。实测全部命中且同族相邻表首尾相接、顺序与 asm 地址表一致 |
| 音乐数据 | 20 header + 1349 字节字节池 + 8/8/33 索引表 | `python3 tools/gen_songs.py`（末行应为 1349 字节 / 20 header） |
| 敌人行为 | Goomba、绿龟/红龟/铁头的踩踏、踢壳、扁帧数、红龟边缘转身、铁头抗火；三种飞龟（`$0e` 跳/`$0f` 红飞/`$10` 飞绿）的运动与「踩掉翅膀变行走龟」；岩浆泡（`$0c`）的出生位、首跳时机、上抛峰值、周期取自伪随机寄存器低位、不可踩/免疫火球；食人花（`$0d`）按管位生成、管口居中、升降 24px、玩家贴近不冒头、死亡下移 | `src/model/SelfTest.java` 的 `koopaVariants()` / `paratroopaVariants()` / `podoboo()` / `piranhaPlants()` 断言 |
| 火焰棒行为（`$1b`-`$1f`） | 短棒 5 球 / 长棒 11 球；转速 `$28`/`$38` 交替、`$1d`/`$1e` 反向；相位低字节累加进位进高字节；`timerControl` 非零时冻结；判定盒 0×0、真实危险区由 `overlapsPlayer` 逐球 8×8 判交；不可踩、免疫火球 | `SelfTest.firebar()`（`src/model/SelfTest.java:3986`）十余条：球数、`FirebarSpinSpdData`/`FirebarSpinDirData`、冻结、逐球判定、`createEnemy` 接线；`UiSelfTest.firebarDrawn()` 5 条：差集像素必须恰好落在 `ballPixelX/Y` 的 5 个 8×8 格内（渲染若走通用 `drawEnemyChr`，枢轴会冒出孤立精灵而火球一颗不画）。变异验证：注释掉 `Renderer.java:394` 的 `drawFirebar` → 「每颗火球都画到了像素」报红 `[0,0,0,0,0]` |
| 大升降台（`$26`/`$27`，`src/model/Platform.java`） | 原版这两号是**敌人对象**（asm:9166-9167 都指向 `MoveLargeLiftPlat`），故本作也放进 `enemies` 走对象流/占槽位，而非另造平台通道。竖直照 asm:10983-10994：`dummy += MoveForce` 的进位决定 `Y` 本帧是否多走 1px，净 `15/16` px/帧；`Y` 是 8 位存回 → `mod 256` 回绕（升出屏顶从底回、降到屏底从顶回），`$26` 上行（`MoveForce=$10/YSpeed=$ff`）、`$27` 下行（`$f0/$00`，asm:8958-8970）。`timerControl!=0` 整帧冻结（asm:10984）。台面 48×13（asm:12774），不参与战斗（`overlapsPlayer`/`stompable` 恒 false）；玩家站台由 `World.stepPlatformStand()` 单独做「脚底贴台面上沿 + 单向穿过」，容差 8px。**站台时必须同时置 `playerState = STATE_GROUND`**：跳跃判定读的是 `Player_State` 而非 `phys`（`Player.java:497` `if (playerState != STATE_GROUND) return`），而平台不是瓦片、`checkFeet` 永远不为它调 `land()`，只写 `phys=GROUND` 时按 A 会被那一行直接 return → 「台上跳不了、台下能跳」；也不能改调 `land()`（`y & 0xF0` 会把人吸到瓦片边界，台面 y 是任意像素，对齐会瞬移玩家）。**同时补上出屏回收** `World.eraseOffscreenEnemies()`（asm:11007 `OffscreenBoundsCheck` → `EraseEnemyObject`）：出屏敌人释放槽位，否则后台出屏敌人永久占满 `MAX_SLOTS`、对象流彻底停摆——1-2 终点前那四块台子（worldX 2224/2464）排在流末，正是因槽满从未被投放 | `SelfTest` 覆盖对象号对照（`enemyCoverage()` 已含 `$26`/`$27`）、`createEnemy` 接线、「非敌人清单不再含 `$26`/`$27`」；`World.shouldEraseOffscreen()` 边界两侧断言；`SelfTest.platform()` **21 条**锁住 id/不可踩/不伤人、`$10` 进位（16 帧净 15px）、Y `mod 256` 回绕、`timerControl` 冻结、站台吸附与地面态、**台上按 A 起跳（vy<0 且进 `STATE_JUMP`）**、持跳后脚底离开台面、走出边缘正常下落、出屏回收三向边界、飞青鱼例外（同位置游泳青鱼被擦 / 飞鱼保留的对照）。端到端探针 `PlatformAccept`：1-2 一直按右，平台在屏 363 帧（首帧 1674），插入平台后 `Renderer.render` 差集 624 像素 >0（证明真被画出）。**变异反证**：缺出屏回收时帧 1674、左界 1969，占槽 5=MAX_SLOTS、平台 0 → 「缺口没电梯」；把 `stepPlatformStand()` 的 `playerState = STATE_GROUND` 改回 `STATE_FALL` → 4 条报红（含 `vy=0`，正是「台上跳不了」的症状） |
| **已知缺口**：未实现的敌人对象号 | 实测已实现 `$06` Goomba、`$00` 绿龟、`$03` 红龟、`$02` 铁头、`$0e`/`$0f`/`$10` 三种飞龟、`$0c` 岩浆泡、`$07` 乌贼 Blooper、`$0a` 灰青鱼 / `$0b` 红青鱼、`$05` 锤子兄弟、`$11` 云龟 Lakitu、`$1b`-`$1e` 短火焰棒 / `$1f` 长火焰棒、`$26`/`$27` 大升降台（上行/下行，由 `Platform` 承载、走敌人槽位）、`$2d` 库巴（`$0d` 食人花不走对象流，由 `spawnPiranhaPlants` 按管位生成；`$15` 库巴火不是 `Enemy`，由 `spawnDueEnemies` 单独投放到 `bowserFlames`）；其余对象号在 `World.createEnemy` 走 `default -> null` **静默丢弃**。按 32 关对象流统计：敌人对象共 490 个，已实现 486，未实现 **4（0.8%）**；未实现号只剩 `$17` 狂暴 Frenzy(4)：这 4 处全是 `d6` 位对象（`EnemySpawner.java:283` 只在二次通关困难模式才投放，`1-3`/`5-3` 各 2 条），本作不实现困难模式，正常玩法不可达。`$17` 也不是实体：原版 `InitEnemyFrenzy`（asm:8830-8846）把它当控制命令写进 `EnemyFrenzyBuffer`，与行 13 的 `EnemyFrenzyQueue` 是两套通道——这条 buffer 通道本作未接；实测（`scratch/Id17Dbg.java`）常规模式扫完 32 关一条 `$17` 都不会被解出，所以不影响可玩内容 | `SelfTest.enemyCoverage()`（已进 `run.sh --test`）：把 `createEnemy` 实际实现的号与对照表比对，且断言「32 关出现的未实现号 = 已知缺口清单」，多一个少一个都报红；另交叉校验「未实现对象数 = 缺口清单各号出现次数之和」；离线诊断可用 `scratch/EnemyLossScan.java`。**注意**：`censusEnemyIds` 曾用 `ENEMY_ID_NAMES.containsKey(id)` 做「已知号」过滤，于是 `$1b`/`$1d`（55 处，全在城堡关）既不计数也不进缺口清单，「32 关只缺 `$17`」成了自证循环；现已改为未知号一律计入（`SelfTest.java:3501`） |
| 岩浆泡的视觉 | 16×16 点阵（`EnemyArt.PODOBOO`），子调色板 4（黑/红/橙/浅黄），无换帧动画——原版 `#Podoboo` 直接跳走，唯一的动效是火舌；渲染走常规敌人路径，出生时 y 在屏幕下沿之外靠页绕回自然入场 | `UiSelfTest` 的岩浆泡点阵断言 |
| 飞龟的视觉 | 已绘制带白色翅膀的 16×24 两帧点阵（`EnemyArt.PARATROOPA_A/B`），A 帧翅在 `y0..y3`、B 帧下压到 `y3..y6`，白点数各 27 但位置差三行，形成扑翼；绿/红飞龟分别用龟/红龟子调色板 | `UiSelfTest` 的「飞龟点阵与绿龟不同」「两相位不同」两条断言 |
| 云龟（`$11`）/ 刺猬（`$12`）/ 锤子兄弟（`$05`）的 CHR 偏移 | 三者都登记在 asm:13597 `EnemyGfxTableOffsets`：`$05`→`$a8`、`$11`→`$90`、`$12`→`$24`，每帧 6 字节、第 2 帧 `+$06`（asm:13552 表内）。子调色板按 asm:13603 `EnemyAttributeData`：`$05`→`$01`、`$11`→`$01`、`$12`→`$02`，即组 5/5/6（本项目口径「组号 = 4 + 属性值」）。**这三条分支曾经全都漏写**，`Renderer.enemyOffset` 落到 `-1`，真 CHR 下云龟/刺猬被静默画成 Goomba、锤子兄弟退回占位点阵 | `UiSelfTest.specialEnemyGfxRows()` 15 条：表内首字节、`enemyOffset`/`enemyPalette` 映射、三者互不相同且不落在 Goomba 的 `$54`、以及「盒高 16 的云龟/刺猬精灵顶越过盒顶 8px」这条只有 3 行 24px CHR 布局才成立的黑盒断言。变异验证：`Lakitu` 分支改 `-1` → 2 条失败；`Spiny` 改返回 `GOOMBA` → 2 条失败 |
| 库巴（`$2d`）与库巴火（`$15`）、锤子（misc 对象，槽状态 `$2a-$32` 共 9 个） | **数值与分段流程已逐条按 asm 重写**（`src/model/Bowser.java` 顶部把一帧拆成 `ChkMouth → FeetTmr → ResetMDr → B_FaceP → GetPRCmp → HammerChk → MakeBJump → ChkFireB` 七段，逐段带行号）：①血量 5 发（asm:8523-8524）、判断盒 32×24、不可踩；②竖向 `EnemyFrameTimer` 初值 `$20`（asm:8519-8520），归 1 起跳（`Y-1`、`Y_Speed=$fe`，asm:10239-10240），归 0 那一帧只跑一帧重力 `$0f`/上限 2px，且**只在那一刻 `Y>=$80` 时才**从 `PRandomRange`（17/65/49/33）重设计时器（asm:10227-10233），所以它只在 `y=$80` 附近小幅浮动；③横移只在 `FrameCounter&%11==0` 的帧生效（asm:10187-10189），出原点 ±`MaxRangeFromOrigin`（每次回原点时取 17/65/17/49，asm:10196-10200）就转向，屏幕 X `>=$c8` 或 `B_FaceP` 追玩家段把速度置 2 一路向右（asm:10181-10185）；④吐火只在世界 1-5 与 8（`cmp #World8 / beq` 后 `cmp #World6 / bcs` 跳过，6、7 不吐，asm:10245-10262），出生点 `X-14 / Y+8`、往左飞、撞地形或超时消亡；⑤**丢锤子**：世界 ≥6、`FrameCounter&%11==0`、恰好落在竖向计时器归零的那一帧（asm:10219-10225），出生 `X+2 / Y-10`，先举手 14 帧（`Misc_State $90→$02`，asm:6907-6952，举手期不判玩家碰撞）再以竖直 −2px/帧、水平 ±1px/帧（`HammerXSpdData` = `$10`/`$f0`，按 `Enemy_MovingDir` 选向，asm:6871-6873）、重力 `$10`/最大 4px 飞出去；两道门照 asm:6874-6906：投掷者 `Enemy_State` d3（`SetHSpd` 起飞那帧才清，asm:6925-6929，抬手期间不许再投）+ misc 槽 0-8 必须空（槽号取 `PseudoRandomBitReg+1 & %111`，为 0 时改用 d3）| `SelfTest.bowser()` **59 条**：血量/不可踩/入队结算、`firesInWorld` 8 档、世界 6/7 跑 300 帧不吐火、世界 8 首团火在第 255 帧（`$df+$20`）与两团间隔 `FlameTimerData[0]+$20`、火焰出生偏移/左飞/消亡三途；锤子：世界 5 跑 300 帧一把不丢、世界 6 首把落在**第 32 帧**（计时器 `$20` 归零的第一帧）、出生偏移 `+2/−10`、举手期 `holding()`、窗口开着也只丢一把（d3 门）、真跑 600 帧手上同时最多一把且共丢 2~8 把（实测第 32/228/360/572 帧——归零窗口与 4 帧门不整除，大部分窗口被滤掉，别照「每 4 帧一把」推算）；竖向计时器：初值 `$20`、30 帧不动、`f=31` 归 1 且 `Y-1` 速度为负、归零帧 `Y-2` 且重设值落在 `PRandomRange` 表内、`Y=$3c` 时窗口不关（计时器停在 0，重力每帧都加）、400 帧慢浮区间 `y∈[93,129]`；横移：200 帧只动 ≥20 次、只在 4 的倍数帧、单帧 ≤2px。渲染 `Renderer.drawEnemyChr` 走 `EnemyGfx` 的 `$2d/$15` 偏移（`UiSelfTest.specialEnemyGfxRows()` 已覆盖），锤子 `Renderer.drawHammers` | ①**只建一个对象**：原版 `InitBowser`（asm:8505）用 `DuplicateEnemyObj` 复制成前后两半各 16px，本作精灵单张 32px，故不复制；②不建模 `BowserFeetCounter`（只驱动脚下动画帧）、`Enemy_State` 的 d3/d5（用 `Hammer.owner()/holding()` 等价表达 d3）、misc 槽位表（原版槽号由 LSFR 选、槽空才投；本作用「holding + 全局存活 ≤9」近似，等价性：本作同一时刻最多一把在手上，槽位冲突只可能来自同屏锤子数，故上限 9 是唯一可观察约束）；③伪随机统一读 `PseudoRandomBitReg` 槽 0（本作敌人不持有槽号）；④保留「落进实心地形就吸附」的落地判定，原版 `RunBowser` 不做块碰撞，这条只为防合成关卡里库巴陷进地面。变异验证 5 项全部被捕获：`WORLD_HAMMER_FROM` 6→5（1 红）、`trySpawnHammer` 的 holding 门加 `&& false`（1 红）、丢锤去掉 4 帧门（1 红）、竖向重设条件去掉 `Y>=$80`（4 红）、藤的离屏门换成敌人那套 8 像素门（2 红） |
| 乌贼 Blooper（`$07`） | **已按 asm 逐条复刻**（此前本行写「数值为本项目给定值，非取自反汇编」，那是反汇编到位前回写的过时陈述）。分派在 asm:9094 表，主体 asm:9469 `MoveBloober` + asm:9521 `ProcSwimmingB`。三个旧近似值全被替掉：①**朝向不是每 32 帧准点掉头**，而是 `PseudoRandomBitReg+1` 与 `BlooberBitmasks`（asm:9466，普通模式 `%00111111`）相与为 0 才重算（约 1/64 帧，asm:9474-9476），重算时偶数槽用 `PlayerEnemyDiff`（asm:12636）符号、奇数槽抄 `Player_MovingDir`；②**纵向不是恒速 0.5px/帧**，而是 `BlooperMoveCounter` 三段状态机（asm:9521-9575）：段 0 每 8 帧 `MoveForce` +1、到 2 进段 1，段 1 每 8 帧 −1、到 0 进段 2 并把 `EnemyIntervalTimer` 设 2，段 2 停力改为每 2 帧下沉 1px，到期后按「敌人 +16px 是否仍小于玩家」决定继续沉还是回段 0（asm:9569-9572），所以一个上浮周期是 8×1+8×2+8×1 = 32px/24 帧的快慢交替锯齿；③**横向不是恒速 0.25px/帧**，asm:9536-9537（加速段）与 asm:9549-9550（减速段）各用**两条 `sta`** 把同一个累加器值写进 `Enemy_Y_MoveForce` 与 `BlooperMoveSpeed`，而 `BlooperMoveSpeed = $58` 与 `Enemy_X_Speed` 同址（asm:285 / asm:483），故**横向速度绝对值恒等于 `MoveForce`**（段 2 力为 0 时横移同步停住；asm:9496-9516 `SwimX`/`LeftSwim` 用它加减 `Enemy_X_Position`）。另有 asm:9493-9494 的 `cmp #$20 / bcc SwimX` 顶部钳位（越线不写回纵向位置、横向照走）、asm:9518-9519 `MoveDefeatedBloober → MoveEnemySlowVert`（被踩后不受本状态机管控）。`Floatdown` 的 `inc Enemy_Y_Position`（asm:9565）是 8 位自增，纵坐标在页内回绕是该指令的算术副作用而非独立机制。不受重力（`MoveBloober` 全程不调 `ImposeGravity`）、可被踩死（踩踏音效见 A5 行，`stomp` 发 `Sfx_EnemyStomp` 而非 `Sfx_Kick`） | `SelfTest.blooper()` **74 条**（组标题 `[Enemy] 乌贼（Blooper $07，asm:9469 MoveBloober）`）：三段推进次序、力不变的 8 帧节流、上浮出现力 2、进段 2 后力回 0、横移速度绝对值 == 纵向力 且 Δx 真的落到坐标上、段 2 隔帧下沉、玩家在下方时持续下沉、沉到玩家之上回段 0、$20 钳位「确实碰过线」、命中帧偶/奇槽两条定朝向分支。**18 项变异全被捕获**（首测 M9/M11/M17 三条假绿，补断言后修掉——M17 补的就是「横移真的落到坐标上」这条，只断言字段值会被"算了但没写回"绕过）。**缺口**：乌贼是 2-2/7-2 的敌人，而逐帧差分脚本目前只能进 1-1（见 §4；2-2 要先过管道换区，输入脚本尚不具备该能力），故这套数值只有 asm 层核准，没有 ROM 逐帧对照 |
| 青鱼 CheepCheep（`$0a`/`$0b`/`$14`） | 游动形态照 asm:9596 `MoveSwimmingCheepCheep`：恒定向左（灰 `$40` = 0.25px/帧，红 `$80` = 0.5px/帧），**只有槽位 ≥ 2 才上下摆动**（asm:9620 前两槽不摆），与出生点 `CheepCheepOrigYPos` 相差达 `$0f` 就翻 `CheepCheepMoveMFlag`（asm:9647-9662，8 帧/px）；判定盒 `$09` = (3,14)-(13,20) 即 10×6，可踩、不免疫火球。飞鱼 `$14` 照 asm:8420 `InitFlyingCheepCheep`：出生 Y 固定 `$f8`（画面下沿之下）、垂直初速 −5px/帧 + 重力 `$0d`、水平速度查 `FlyCheepCheepXSpeedData`（玩家快跑时用后 4 档）、出生 X 以**玩家**为基准按 d1 位加减、d1 且玩家静止时速度取反。渲染走 `EnemyGfx.CHEEP_F1`(`$48`)，红鱼第二帧 `+6`，子调色板 5 / 红鱼 6 | `SelfTest.cheepCheep()`：ID、判定盒 10×6、可踩、灰/红 8 帧位移 2px/4px、槽位 0 不摆 / 槽位 2 会摆且幅度 ≤15px、飞鱼初始 y=248 与 vy=−5、20 帧后小数累加进位到 −4px、槽位号≥3（近屏敌人数，见疯狂生成器行）时 `flying()` 返回 null、踩死与火球击碎；`UiSelfTest` 2 条：灰/红都落在 `CHEEP_F1` / `+6`。探针口径：`scratch/ProbeGaps.java` 的 `ENEMY_OK` 曾漏 `$0a`，把 2-3 / 7-3 各 1 条灰青鱼误报成「静默跳过」（同 `$1b`/`$1d` 那个坑，**该表与 `SelfTest.enemyCoverage()` 的对照表要一起改**），并补上 `$20-$36` 非敌人过滤。疯狂通道已接通（见下一行）；飞鱼与游动青鱼的速度表是照抄 asm 的，但游动青鱼的 Y 摆动上限/起点是照 asm 复刻而非像素级比对 |
| 疯狂生成器（行 13 的 `$14`/`$17`/`$18`） | 原版 asm:3524-3526 `AreaFrenzy` 把这三种对象写进 `EnemyFrenzyQueue`（**不占对象流字节**），由 asm:7873 `ChkEnemyFrenzy` 在「本帧要投一个敌人」时优先消费：队列非空就只走疯狂通道、本帧不再解对象流，而且即使被计时器或槽位上限拦下也照样清队列（原版的「白取一次」）。`Frenzy` 按相机右缘 `leftBound + 255` 逐条推进调度表（`AreaDecoder.Result.frenzySchedule` 存的是 `列<<4` 的世界像素）；`$18` 为停止（清队列、不出怪）。32 关共 21 个生成器：`$14` 5 个（2-3/7-3/8-4）、`$17` 5 个（2-2/7-2/6-3）、`$18` 11 个。**偏离**：原版 `$14` 的槽位判定看的是敌人缓冲区偏移（asm:8430-8435 `cpx $00`，≥3 就不投），本工程没有 6 槽缓冲，改用「近屏敌人数」顶替（见 `Frenzy.slotsInUse`）——绝不能拿 `enemies.size()` 当槽位号，8-4 场上常驻十几只敌人，那样飞鱼一次也投不出来 | `SelfTest.frenzy()` 26 条：右缘压线才入队、`$14` 当帧投飞鱼（y 仍在画面下沿之外）+ 回填 `FrenzyEnemyTimer`、计时器未归零时白取一次、`$17` 陆地投子弹比尔（x = 屏幕右缘 + 32）、水下投游泳青鱼、`$18` 不出怪、场上已有同号敌人则取消、槽位号到上限不投但计时器照填、以及「远处敌人不占槽位」的 8-4 回归。变异验证 4 项均被捕获：槽位口径退回 `enemies.size()` → 「远处敌人不占槽位」报红；去掉 `alreadyPresent` 取消 → 2 条报红；去掉 `$14` 计时器门控 → 「白取一次」报红；把水下判断改成 `false` → `$17` 两条报红 |
| 水域标志接线 | 水下关（`Level.Background.UNDERWATER`）构造与重生时把 `Player.swimming` 置 true。此前该字段**全代码库从未置位**，水下关实际跑陆地物理 | `SelfTest.underwaterFlag()`（2-2 为 true、1-1 为 false、重生后仍为 true） |
| 水下关水面夹紧 | 两处 `asm` 判据把玩家挡在水面附近，此前都缺：①asm:5937-5944 `ProcSwim`——泳态每帧重选力后**还要**覆盖一次：`Player_Y_Position < $14` 时 `VerticalForce = $18`（`Tuning.WATER_UP_FORCE` 早就有常量，但全仓无引用，是死常量）；②asm:6124-6134 `ProcJumping`——泳态且 `Y_Position < $14` 时把 `Player_Y_Speed` 清零（"keep player from swimming above water level"）。缺这两条时水下关上方没有瓦片，连按 A 可以一路游进地图外的空白区：实测 2-2 用 `scratch/WaterTopProbe` 升到 **y = -1426px**（约 -89 行）后向右漂，这才是当初「跑到第 281 列」的真正成因——玩家夹紧只做了水平方向，垂直方向没人管。顺带修掉 `Player.waterArea` 这个**从没被置 true** 的旁路字段：asm:6135-6139 判的就是 `AreaType == 0`，与 `SwimmingFlag` 同源，改用它后水关站在瓦片上时速度上限才走对档（陆地 24 / 水里 16） | `SelfTest.waterSurfaceClamp()` 7 条：2-2 连按 A 1500 帧 `minY >= -16`（修复前 −1222px）、深水按 A 拿到 −2、水面附近按 A 的 vy 被清零、水面每帧吃 `$18` 而深水吃 `$0a`、水/陆速度上限差一档。变异验证 3 项均被捕获：清速度那段改成 `false` → 「不会升出屏幕顶部」+「vy 清零」两条红（minY=−1222）；`$18` 覆盖改成 `false` → 「每帧按 $18 加力」红（expected=24 actual=10）；`waterArea→swimming` 那段退回 `false` → 「水里上限」红（expected=16 actual=24）。32 关 `Probe32Play` 3000 帧仍 ok=32 bad=0，2-2/7-2 玩家最远列 192（宽 208），不再越界 |
| 飞龟落地是否重长翅膀 / 踩踏音效（A5） | **两个疑问均已按 asm 定调**：①asm:11482-11500 `ChkForDemoteKoopa` 是**单向降级**（`and #%00000001` 把 `$09`/`$0e`/`$0f`/`$10` 变 `$00`/`$01`、`Enemy_State` 归零 → 落成行走龟而非缩壳），全反汇编**无任何回改路径**，故翅膀打掉即永久；②踩踏统一发 `Sfx_EnemyStomp`（asm:11444），飞龟此前漏发、乌贼 `stomp` 误发 `Sfx_Kick`，均已修 | `Paratroopa.stomp`（`src/model/Paratroopa.java:155`）、`Blooper.stomp`；`SelfTest.stompSoundsAndParatroopaDemote()` 12 条，变异 3 项全捕获 |
| 循环命令（行 13 索引 45，`$4b`）——4-4 / 7-4 / 8-4 的城堡回环 | 11 处对象：4-4 页 4/8、7-4 页 3/4/5/7/8/9、8-4 页 3/7/14（末处 `b1=$cb` 兼置 d7）。机制照 asm 逐段复刻：跳转表项 `LoopCmdE` 是空桩 `rts`（asm:3455），解析器只在 asm:3400-3404 置 `LoopCommand` 标志；结算在 `ProcLoopCommand`（asm:7827）——仅当「页首事件」发生时用「世界号 + 渲染器当前页 + `Player_Y_Position` **精确相等** + 站在地面」比 11 条表（`LoopCmdWorldNumber/PageNumber/YPosition`，asm:7788/7791/7794），页号不命中时**不清标志**（所以门控页≠对象页：4-4/7-4 是对象页 +1，8-4 是 +3/+4/+2）；判失败走 `ExecGameLoopback`（asm:7797-7825）：相机与玩家各减 4 页、`EnemyDataOffset`/`EnemyObjectPageSel`/`AreaObjectPageSel` 清零、`KillAllEnemies`；世界 7 另有 `MultiLoopPassCntr`/`MultiLoopCorrectCntr`（asm:7849-7866）——连过 3 处且 3 处都站对才放行，站错也算一次经过，只要有一次不对就回卷。**原先的推算口径已改为 ROM 实测**：本项目整关预解码、没有流式「渲染器当前页」，`World.parserPage()` 由「相机页 + 1」改为 `(相机左缘 + 374) >>> 8`，`parserColumn()` = `((相机左缘 + 374) & 255) >>> 4`。依据（`tools/oracle_parser_page.py`，走 `tools/oracle_frames.py` 同款 nes-py 通道跑 1-1「右跑+周期跳」6000 帧，逐帧读原版 RAM `CurrentPageLoc=$0725`、`CurrentColumnPos=$0726`、`ScreenLeft_PageLoc/$071a` + `ScreenLeft_X_Pos/$071c`）：`floor((camX+K)/256)` 拟合 K=374 命中 5999/6000 帧，唯一反例是 camX=394 那一帧（解析器落后一列后自纠）；实测跳变点是 camX=138 时页 1→2、camX=395 时页 2→3——即旧的「相机页 + 1」只在页内偏移 <138 像素时成立，之后差整 2 页，回环判定会晚大半个屏。结算时机也一并改对：旧代码用「页号发生跳变」代替 `CurrentColumnPos == 0`（每页最多判一次），实测相机静止时列号 0 会持续 39 帧，故改为直接判 `parserColumn() == 0`；标志在首次判中后由 `InitLCmd`（asm:7860）清除，不会重复回卷 | `SelfTest.loopCommand()` 68 条 + 变异验证：①5 项旧变异（门控页去掉 +1 / 去掉「只在页首结算」/ 世界 7 不比较站对次数 / Y 改 ±1 容差 / 回卷不移动相机）分别报红 4/3/2/4/1 条；②新增两项目标变异（`columnZero` 恒 true / 回卷不动相机）分别报红 3 条、4 条，其中各有 2 条落在 ⑯ 组。数据侧断言：32 关共 11 处、只有这三关有、三张表各 11 项、`AreaDataOfsLoopback` 首末项 `$12`/`$40`。位置口径侧 12 条：`PARSER_LEAD_PX==374`、camX=0/137/138/393/395 的页号、camX=138/154/1024 的列号、`8*256-374=1930` 才是「页 9 第 0 列」、相机页边界 `9*256` 处解析器已到第 10 页（门控窗口已过）。**端到端可观测（⑯ 组 10 条）**：不再只靠直接调 `stepLoopCommand`，而是摆好位置后走**正常 `World.step(Input.NONE)` 帧管线**——站对（y=`$b0`、解析器页 9 列 0）→ 不回卷且标志清除；站错（同页同列、y=`$40`）→ 回卷一次、玩家退 1024px、相机退到 906（解析器页 5）；列号非 0（相机 1946）→ 不判定、标志仍挂着。**真正的「机器人走进迷宫」仍不可行**：这三关用「只按右+遇阻就跳」的机器人最多到第 14-32 列（`scratch/LoopGateProbe` 门控命中 0 次），迷宫第一道墙就挡死；要靠它触发门控得先写「沿墙走」寻路，属另一件事 |
| 计分与经济 | 踩踏连锁、金币、1UP、顶块 | 同上 |
| 存档 / 续关（`SaveData` / `SaveStore`） | 原版只存一样东西：`ContinueWorld`（asm:224 `$07fd`），Game Over 且无人可接手时写当前 `WorldNumber`（asm:2982-2983），之后标题画面 **A+Start** 才读走（asm:1039-1041）→ `GoContinue` 只做 `WorldNumber = ContinueWorld`、`AreaNumber = 0`（asm:1057-1060），紧跟 `InitScores`（asm:1053-1055）清分数、命数由 `InitializeGame` 重给 3 条（asm:2723）。**所以续关不保留分数/金币/形态**，本作照抄这个取舍（换新 World 天然满足）。本作额外存 `TopScoreDisplay`：原版它在 `InitializeGame` 清内存时被清成 0，那是卡带 RAM 断电即丢的副作用，文件存档没有这个硬件理由。落盘格式为单行纯文本 `world=<0-8>;stage=<1-4>;topScore=<N>`（`stage` 为本作新增，见本节偏离列；旧版无该字段的存档照样能读，按第 1 关处理），路径 `$HOME/.mario-java-save`，可用 `-Dsmb.save=/path` 覆盖（自测靠它重定向到临时目录，避免污染玩家真实存档）。写盘时机是 Game Over（一次，含最高分取大）与**关窗收尾**，不逐帧刷；关窗只落最高分、**不落可续世界号**（原版 `ContinueWorld` 只在 Game Over 写，asm:2982-2983，中途关窗不该变成随时存档）；写入走「同目录 `.tmp` → 原子 move」，避免半行残缺文件 | `SelfTest.saveData()` 44 条（编码往返含 `stage`、`fresh` 无进度且关卡号为第 1 关、最高分只升不降且**取大不丢续关点**、`withContinuePoint` 同时改 world+stage、`withContinueWorld` 关卡号归 1、`MAX_STAGE` 与 `LevelLoader.STAGES` 同源、世界号 0-8 与关卡号 1-4 夹紧、**旧格式缺 `stage` 读作第 1 关且其余字段不受影响**、键顺序无关与未知键忽略、坏字段跳过/缺字段默认/`null` 与乱码退回 `fresh`、临时目录落盘往返（含读回 stage、覆盖写也换掉关卡号）、`.tmp` 已清理、坏文件与「目标是目录」都降级不抛）；`UiSelfTest.saveAndContinue()` 26 条，用**两个独立 MarioGame 实例模拟两次启动**：首次启动无进度 → Game Over（故意造在 **3-2**，不用 stage=1，否则整条链路漏存关卡号也测不出来）记下 world=3、stage=2 与最高分 7300 → 新实例读回 world+stage → 普通开局仍从 1-1（不被存档的世界号与关卡号带跑）→ A+Start 续到 3-2 且分数 0、命数满 → 无存档时 A+Start 退回 1-1（含关卡号）→ 后来低分不覆盖已存最高分 → **中途关窗把最高分落盘、且不偷记可续世界号与关卡号**（关窗实例故意造在 2-3，判据盯「不是 stage=3」而非「是 stage=1」，以免默认值变化后断言失效）→ 文件仍是可读单行。`continueWithinOneProcess()` 18 条：**不新建实例**，一路按键走完「Game Over 落盘（造在 **3-4**，含关卡号）→ 按 Enter 回标题 → 标题画面画出续关提示 → 只按住 A 不误续关 → A+Enter 续到 3-4 的 world **与 stage** 且分数归零 → **第二轮 Game Over（造在 5-2）再次落盘，world 与 stage 都换成新值（`gameOverSaved` 闸门已复位）→ 第二轮标题仍画提示 → 第二轮只按 Start 仍从 1-1 起（关卡号也归 1）**——存档跨进程读回有 `saveAndContinue` 覆盖，但「同一进程内按不动」是另一类故障（标题画面是唯一读存档的入口，那次读取的机会在启动时就用掉了），只有不重启的测法能暴露。隔离：`run.sh --test` 把 `-Dsmb.save` 指向一次性临时目录；`UiSelfTest.main` 起手在没有该参数时自行 `setProperty` 到临时文件（`isolateSaves()`），否则裸跑 `java ui.UiSelfTest` 会把自测造出的 Game Over 写进玩家真实的 `~/.mario-java-save`（实测被这么写坏过一次：`world=5` → `world=1`） | ①**偏离**：原版判 `SavedJoypad1Bits == $10`（只有 Start 按着）才开局，本作沿用既有的「按键沿」口径，A+Start 判的是「Start 按下沿 + A 当前按着」；②`TitleMenu.step(start, select)` 两参重载保留（等价 A 未按），老的调用点与自测不受影响；③存档是锦上添花：读失败一律当无存档、写失败只打一行日志，绝不让坏文件把游戏卡在启动阶段（`SaveStore` 的降级策略）；④**标题画面的续关提示是本作自创 UI**（原版 `A+Start` 是无手册可查的秘技，标题画面没有这行字）：文案取 `TitleScreen.CONTINUE_HINT`，画在第 26 行的空闲带，且**只在 `save.hasContinue()` 为真时才画**——无存档时标题帧与 ROM 版面逐像素相等，那两条基准断言的判据没被同时改掉。文案不用 `+`（字模表没有加号，`GlyphTiles.tileOf` 返回 -1、`Font.draw` 直接跳过那格，`A+START` 会画成挤成一坨的 `ASTART`），由 `titleScreenRendered()` 的字形断言守住；⑤**偏离**：续关起点多存一个关卡号（原版 `GoContinue` 把 `AreaNumber` 清 0，只续到那个世界的第一关），登记见 §6 |
| 背景/前景装饰 | `BSceneDataOffsets`/`BackSceneryData`/`BackSceneryMetatiles`/`FSceneDataOffsets`/`ForeSceneryData` 逐项抄入（asm:3082-3160） | `src/model/AreaDecoder.java` 的 `areaScenery` 自测 + `Renderer` 侧像素计数 |
| 暂停（S-07） | `PauseRoutine`（asm:852-883）+ 主循环冻结点（asm:783-843）：回车按下沿切换、`$2b` 去抖 43 帧、暂停时整段逻辑与计时器跳过、提示音占方波1 双音 42 帧（asm:15073-15088）、音乐指针冻结而非重置 | `UiSelfTest.pauseFreezesWorld()`（世界帧号冻结/恢复、去抖、曲目不换）+ `AudioSelfTest.pauseCueAndMusicFreeze()`（音高节奏、暂停期间输出为零但提示音有声、位置不动）；细节见 `docs/04-detailed-design.md` §7.1 |
| 背景 pattern table 偏移 | SMB1 初始化把 PPUCTRL 写成 `%00010000`（asm:678-679），bit4=1 → 背景 pattern table 在 $1000、精灵在 $0000。因此 asm 里所有背景 tile 号（`MetatileGraphics` 四表、`TopStatusBarLine` 文案字节）都是**相对 PT1** 的，8KB CHR 里要 +256 | `UiSelfTest.bgTileBase()`：用「前 256 块全透明、后 256 块全色号 3」的合成 CHR 断言偏移生效、换基址后缓存失效、占位表不受影响、越界报错 |
| 玩家精灵接 CHR | 玩家 tile 号来自 `PlayerGraphicsTable`（asm:14400），属**精灵表 PT0**，不能叠背景的 +256。`ChrSheet.spriteIndices` 恒按 PT0 解码、独立缓存；`drawSpriteTile` 在占位表上返回 `false` 让渲染回退到 `SpriteArt` | `UiSelfTest.bgTileBase()` 补 3 条：精灵恒读 PT0、与背景缓存互不污染、占位表回退 |
| HUD 接真实字形 | 状态栏 tile 号来自 `TopStatusBarLine`/`StatusBarData`（asm:1638/2520），属背景表（+256）。CHR 加载后 `Renderer.hudFont()` 返回 `ChrFont`，逐像素取 CHR 字形；否则 `BitmapFont` 手绘占位 | `UiSelfTest.realChrChangesScreen()`：占位与真实两张图状态栏带必须不同（证明切到 ChrFont），且两种来源都有字迹 |
| 关卡子调色板 | 四张 32 字节表：水面 asm:2239、地面 asm:2251、地下 asm:2263、城堡 asm:2275。`Renderer.render` 按 `Level.background()` 选表 | `UiSelfTest.areaPalettes()`：四表尺寸、水面精灵 4 组首色 `$22`（水里泛蓝）、换表改变取色 |
| 道具精灵接 CHR | 图块编排来自 `PowerUpGfxTable`（asm:13476，`src/ui/PowerUpGfx.java`）：四种道具 × 4 字节，上左/上右/下左/下右。**火焰花与星星的左右两格是同一个 tile 号**，原版靠 asm:13531 `FlipPUpRightSide` 给右列置 OAM 的 `$40` 做水平镜像，不是两张图。属性表 asm:13482 `PowerUpAttributes`=`$02,$01,$02,$01` 即子调色板下标 6/5/6/5，与 `ItemArt.PALETTE_*` 同口径。精灵仍走 PT0。**精灵顶与判定盒同顶**：原版 asm:13486-13489 的 sprite Y 是 `Enemy_Rel_YPos + 8`，但原版判定盒（`Enemy_BoundBoxCtrl=$03` → `BoundBoxCtrlData[3]` 的 y 偏移 `$09`、高 `$15`）比精灵更低更长；本项目把判定盒简化成 16×16 且落地按「盒底贴块顶」夹停（`Item.stepWalking`），照抄 +8 会让道具半埋进块里 | `UiSelfTest.itemSpritesUseChrTable()`：表长与逐行 tile 号、只有火焰花/星星镜像、以及用合成 CHR 的主对角线图块断言「16×16 掩码关于中线镜像对称且不关于 8 列平移重复」（少镜像即两条同时失败） |
| 火球与爆炸接 CHR | 火球图块 `tile = $64 ^ ((FrameCounter>>2)&1)`（asm:14243），即 `$64`/`$65` 每 4 帧换；属性写 `$02`，且 `(FrameCounter>>3)&1` 时 `ora %11000000`（asm:14247-14251）——**横竖同时翻 = 180° 旋转**，不是单方向镜像。爆炸 `ExplosionTiles = $68,$67,$66`（asm:14256）三帧，每帧只有**一个**图块号，asm:14268-14300 用 `DumpFourSpr` 把同一 tile 填进 4 个槽位、靠「不翻/竖翻/横翻/双翻」拼成 16×16，所以不是「4 张不同的图」。调色板按属性 `$02` 取第 6 组（`$0f,$16,$30,$27`，同火焰 Mario）——`FireballArt` 早先写 4 是误把「火焰配色」当成第 4 组，已统一到 `FireballGfx.PALETTE` | `UiSelfTest.fireballSpritesUseChrTable()`：图块号/爆炸帧表/调色板 6/8 帧翻转节拍，并用「左上一个点」的合成图块（主对角线在 180° 下自重合，检不出双翻）断言爆炸四个槽位的旋转关系。变异验证：去掉全部翻转位 → 3 条同时失败；爆炸三帧写成同一帧、`$65` 写成 `$66`、翻转恒 false，各被对应断言抓住 |
| 敌人对象号与侧向撞击（A6） | `Enemy.id()` 逐类返回 asm:596-625 的对象号（Goomba $06 / 绿龟 $00 / 铁头 $02 / 红龟 $03 / 锤子兄弟 $05 / Blooper $07 / Podoboo $0c / 食人花 $0d / 绿跳龟 $0e / 红飞龟 $0f / 飞绿龟 $10 / Lakitu $11 / Spiny $12 / 火棒 $1b-$1f / Bowser $2d）。**踩踏判定的 ID 分支**（asm:11377-11390）：下落（`vy>0`）无条件算踩；上升或静止时只有 ID ≥ $07 且 `Player_Y+12 < Enemy_Y` 才算踩——这条「从侧上方向碰大敌人也踩」的宽容判定此前写不出来，因为接口没有 ID。**侧向撞击**（asm:11393-11522）：玩家从侧面碰到敌人时，若敌人正背离玩家，先让它掉头再让玩家受伤；两条分支都以 `InjurePlayer` 收尾，唯一可见差异就是这一下转身。转身例外表照 asm:11683-11700 的**判定顺序**：食人花/Lakitu/锤子兄弟不转，Spiny($12)/绿跳龟($0e) 虽 ≥ $07 仍必须转，其余 ≥ $07 不转 | `SelfTest.enemyIdsAndSideCollision()` 33 条：16 个对象号逐项对表、转身例外表（含 Spiny/绿跳龟「虽 ≥ $07 仍转」）、`movingDir()` 由 `vx` 推导、`vy==0` 时 Blooper 偏上可踩而 Goomba 同位置仍受伤的对照、背离玩家时掉头。变异验证 5 项全部被捕获：`movingDir` 左右写反（2 条）、Spiny/绿跳龟从例外表移除（2 条）、去掉 ID ≥ $07 宽容分支（`defeated=false`）、把 `id<0` 之外也算大敌人（13 条，含既有的大 Mario 受伤降级断言）、侧向撞击不叫转身（2 条） | 逐帧对齐仍未做（§4 V2）；转身只改水平速度，不涉及 `Enemy_MovingDir` 的其余用途 |
| 敌人之间碰撞（A4） | 滑行壳撞死其它敌人 / 普通敌人互撞掉头，照 asm:11547-11605 `EnemiesCollision` + asm:11624-11685 `ProcEnemyCollisions`。**这段最容易读反**：判「谁是主动方」用的是 `Enemy_State >= $06`，而滑行壳的 state 是 `$03 \|\| d7 = $83`（asm:11352 踢壳时置 d7），静止壳 `$02`、行走 `$00` 都跨不过这条线——**是那条 d7 把滑行壳推进了「主动方」一侧**，把 $06 当成「缩壳」会得出「壳自己被撞死」的反向结论。已实现：滑行壳撞死敌人 + 按 `ShellChainCounter` 记 `$04+计数` 分（asm:11650）；两只滑行壳对撞先手记 1000 分后同归于尽（asm:11636-11642）；两只普通敌人互撞各掉头（走 `EnemyTurnAround` 例外表，与玩家侧撞同一条）；`Enemy_CollisionBits` 去抖（asm:11580-11598，滑行壳例外，每帧都吃）；入口过滤 ID ≥ `$15` / Lakitu / 食人花（asm:11556-11564）、水下关整段跳过（asm:11554）、`FrameCounter` 隔帧（asm:11550）。新增 `Enemy.shellDefeat()` 区分 `ShellOrBlockDefeat`(asm:11173) 与 `kill()`：行走态的龟被壳撞是**当场死**，不是缩壳 | `SelfTest.enemyVsEnemyCollision()` 19 条：滑行壳撞死 Goomba 且壳继续滑、连撞计数 +1（**计数在壳自己的槽里**：两颗滑行壳同帧各撞一个 Goomba，两朵连撞分都是 `$04`、各自计数各为 1，不串号——`ShellChainCounter,x` 是 per-enemy 的，早先用 World 全局字段在这种局面会给第二颗壳记成 `$05`）、互撞双向掉头、仍叠着不重复掉头、双滑行壳同归于尽、食人花不被撞、行走龟被撞当场死（对照断言先确认它在 WALKING）、水下关不判、扁掉的 Goomba 不参与。变异验证 8 项全部被捕获：主动方判反（3 条红）、去掉去抖（1 条红）、`shellDefeat` 退化成 `kill`（1 条红）、水下判断改种（7 条红）、食人花过滤移除（2 条红）、`incShellChain()` 空实现（3 条红：单颗壳 +1、甲壳、乙壳）、踢壳改用常量 +3 且不做计时器查表（2 条红）、复活倒计时去掉 `intervalTimerTick` 门、改成按帧减（7 条红） | ①`ShellChainCounter` 已改 per-shell（`Koopa.shellChainCount()`），这条偏离消除；②屏幕外过滤（`EnemyOffscrBitsMasked`）已在「敌人屏幕外冻结」一项里补上；③壳的复活计时器与 `KickedShellPtsData` 查表见下条 |
| 踩踏音效与飞龟降级（A5） | 澄清了台账里挂着的两个疑问。**①飞龟落地不会重长翅膀**：原版只有 `ChkForDemoteKoopa`（asm:11482-11500）一条单向降级——`and #%00000001` 把 ID `$09/$0e/$0f/$10` 变成 `$00/$01`，`sty Enemy_State,x` 把状态归零（落成「正常行走龟」，不是缩壳），再没有任何路径把 ID 改回去。**②踩踏音效**：asm:11444 `Sfx_EnemyStomp` 对**所有**可踩敌人都发，飞龟此前整个漏掉（踩上去无声）、乌贼 `stomp()` 直接调 `kill()` 发成了火球的 `Sfx_EnemySmack`。同一分支还补了：400 分（asm:11493 `lda #$03`）、`EnemyFacePlayer` 降级龟转身面对玩家 + `DemotedKoopaXSpdData`（asm:11291 `$08/$f8`）按朝向定速 | `SelfTest.stompSoundsAndParatroopaDemote()` 12 条：踩飞龟有 stomp 音、本体消失就地换 Koopa、降级成 `$00`、玩家在左→朝右、玩家在右→红龟朝左、400 分控制码 `$03`、连跑 120 帧 ID 仍是普通龟（锁死「不重长翅膀」）、踩乌贼发 stomp 不发 kick、火球打乌贼仍发 kick。变异验证 3 项全捕获：去掉飞龟 stomp 音（1 红）、乌贼音效退回 kick（2 红）、`EnemyFacePlayer` 恒不转身（1 红） | 玩家弹跳仍走 `World` 统一分支 `STOMP_BOUNCE_SPEED = -4`（asm:11498 `lda #$fc`），未在 `Paratroopa.stomp` 内单独赋值 |
| 壳的复活计时器（`EnemyIntervalTimer`） | 踩龟缩壳时写倒计时：asm:11497 `RevivalRateData: dc.b $10, $0b`（普通 / 困难模式），asm:11509-11511 `lda RevivalRateData,y / sta EnemyIntervalTimer,x`——**踩滑行壳重新变回静止壳也照样重写**（`HandleStompedShellE` 对 ID < $09 无条件执行，asm:11482-11486）。倒计时单位不是帧：`EnemyIntervalTimer = $0796` 属 `Timers`（$0780）下标 ≥ $15 的区间段，asm:790-800 要等 `IntervalTimerControl`（$077f）从 $14 数到 0 才整体减 1，即 **21 帧一次**；本作走既有的 `World.intervalTimerTick()`（与 Podoboo 同一套口径）。归零那帧走 asm:9339-9353 `ReviveStunned`：`sta Enemy_State,x` 把状态写回 0、方向 = `FrameCounter & 1`（0 → 朝右、1 → 朝左），速度查 asm:9211 `RevivedXSpeed: dc.b $08, $f8, $0c, $f4`（普通模式取前两项 = ±0.5 px/帧）。于是从缩壳到复活 = 16 × 21 = **336 帧**。本作 `Koopa` 站立盒 24px、壳盒 16px，复活时盒顶要抬回 8px（铁头两者都是 16，不动）。踢壳给分同时接上 asm:11326-11327 `KickedShellPtsData: dc.b $0a, $06, $04`：asm:11369-11373 先算 `$03 + StompChainCounter`，再 `cpy #$03 / bcs` 判壳的剩余倒计时——**小于 3 才改查表**（余 2 次 / 余 1 次 / 余 0 次分别给 `$0a/$06/$04` 档） | `SelfTest.shellReviveTimer()` 16 条：缩壳写入 `$10`、常量即 16、行走态没有倒计时、20 帧内不动 / 第 21 帧减 1（区间节奏）、归零那帧状态回 `WALKING`、从第 21 帧起再数 15 次恰在第 336 帧复活、复活帧速度符号与 `FrameCounter & 1` 一致、盒高回 24 且盒顶抬 8px（脚不动）、快复活（余 1 次）时踢壳取 `KickedShellPtsData[1] = $06` 而非「连踩计数 + 3」。变异验证 3 项全部被捕获（去掉 `intervalTimerTick` 门 → 7 条红；踢壳不做计时器查表 → 2 条红；`incShellChain()` 空实现 → 3 条红，见上条）。另 `./run.sh --oracle 3000`（只按右）仍 **1632 帧分叉 0**、`--oracle 460 stomp` 仍是 6 处 / 22 帧（与改动前逐字节相同），确认长跑里壳的复活没有破坏既有对齐 | ①困难模式的 `RevivalRateData[1] = $0b` 不适用（本作无困难模式，`PrimaryHardMode` 恒 0），`RevivedXSpeed` 后两项 `$0c/$f4` 同理；②原版扁掉的 Goomba 也共享这条计时器（asm:9340-9348 `ChkKillGoomba` 在 `EnemyIntervalTimer == $0e` 时 `EraseEnemyObject`），本作 `Goomba` 仍用逐帧的 `GOOMBA_FLAT_FRAMES = $0e`——扁脚怪可见时长 14 帧 vs 原版 42 帧，未对齐，属另一条线 |
| 隐藏 1-up 块（`Hidden1UpBlock`） | 原版 `Hidden1UpFlag`（`$075d`）为 0 时该对象**整块不落**（asm:4173-4177 `lda Hidden1UpFlag / beq ExitDecBlock`），此时既看不见也撞不到；为真时按 metatile `$60`（Palette1 第 32 项 `hidden block (1-up)`，四个 tile 全是 `$24` 空白）铺一格，肉眼看仍是空的。标志是**一次性**的：块一落下就清零（asm:4176-4177）。置位三途：开局 asm:1042（所以 1-1 有那个著名的块）、通关进 -4 时 asm:5856-5863、走传输区 asm:12322（`World.changeArea` 的 mode 0 分支强制置位，见本表「传输区入口（A11）」）。-4 的判据是 `CoinTallyFor1Ups`（`$0748`，**只增不减、满 100 不清零**）≥ `Hidden1UpCoinAmts[world-1]`，表值 `$15,$23,$16,$1b,$17,$18,$23,$63` 逐字节抄自 asm:5829 | `SelfTest.hiddenOneUp()` 25 条：表值逐项、标志真假对照解码出的 `$60` 格数（1 / 0）、`Level.hasHidden1UpBlock()`、块落下后标志清零与「无块可吃则保留」、世界 3/8 的门槛边界（22/21、99/98）、以及「HUD 金币满 100 归零而这份累计到 100」的两笔账对照。变异验证 4 项全部被捕获：`>=` 改 `>`（2 条）、去掉「标志假则不落块」（`expected=0 actual=1`）、去掉「块落下吃标志」、`addCoin` 漏自增（`expected=100 actual=99`）。32 关普查：每个世界的 -1 各含 1 个该对象（`scratch/Hid1UpCensus.java`） |
| 藤蔓与攀爬（A8） | 攀爬是「状态 3 + 藤 metatile `$26`」两件事：`CheckSideMTiles`（asm:12150-12157）侧向探点命中 `$26` 且 `Player_Y_Position >= $20` 时调 `PutPlayerOnVine`（asm:12205-12240）——只清 `Player_X_Speed`、按 `ClimbXPosAdder`（`$0e,$04,$fc,$f2`，朝右 `$f9`/朝左 `$07` 吸附）改 X、置 `Player_State=3`，**不碰** `Y_Speed`/`Y_MoveForce`/`Player_YMF_Dummy`/`ClimbSideTimer`。上下由 `ClimbingSub`（asm:5880-5905）按 `Climb_Y_SpeedData`（`$00,$ff,$01`）与 `Climb_Y_MForceData`（`$00,$20,$ff`）选档：上 −1px/帧且每 8 帧被 `$20` 进位抵掉 1px（8 帧上移 7px），下 +1px/帧（8 帧 15px），都不按原地不动；左右是**换朝向 + 沿藤吸附**，`ClimbSideTimer` 冷却 `$18`(24) 帧，冷却期内按键无效。藤 `$2f` 由 `VineBlock`→`Setup_Vine`（asm:6676）在顶 `$56`/`$5b` 时种下，每 2 帧（`FrameCounter` bit1）长 1px 至 `VineHeightData`（`$30`/`$60`），高 ≥ `$20` 后往「藤尖 +$10」那一行写 `$26`（该格非空则不写）；`Setup_Vine` **无同块去重**，每顶一次再种一根 | `SelfTest.vine()` 61 条（含 KillVine 逐档边界、藤高 <8 不回收、长满后贴左缘整片回收且 `$26` 留在地图里、死亡重进清藤且新局第一根回 `$30` 档）：顶 `$56`/`$5b` 各出一根且落在砖那一列、藤根 = 砖顶 y、同一块再顶 → 第二根（锁「原版无去重」）、普通块 `$c0` 不出藤、藤高 <32 不写 `$26`、长满 `$30` 后不再生长、长满后砖上两格都是 `$26` 且 `$26` 可穿透、`bit1=1` 的帧才长 1px、世界层 20 帧只长 9~11px（锁生长节奏）、左右抓藤的状态与吸附 X（`列×16∓7`）、抓藤清水平速度、余数 `$5/$a` 落在窗口外不抓、头顶探点碰 `$26` 不进攀爬、上/下/横移与换向冷却。变异验证 4 项全部被捕获：生长改读 bit0 + `stepVines()` 重复调用（2 条红）、`CLIMB_SNAP_X` 取反（2 条红）、`climbSub` 去掉 `collisionBits` 掩码（2 条红）、`grabVine` 多清 Y 速度/小数/`ClimbSideTimer`（5 条红）。端到端探针 `probe/VineProbe2.java`：顶砖→长满→抓藤→上爬 30 帧 y 48→21→下爬 10 帧 →41，全程 `state=3` | ①`KillVine`（asm:6736-6741）**已实现**：唯一入口是 `VineObjectHandler` 里「离屏位 `%00001100` 非零」那一支（asm:6728-6736，折算成「屏幕 X ≤0 或 ≥248」，比敌人碰撞用的 `%0100` 更早贴合边缘），且藤高 <8 时整段 `rts` 连离屏位都不算（asm:6721-6723）。清的是藤**对象**与 `VineFlagOffset`/`VineHeight`，**不擦**已写进名字表的 `$26`（早期注释把这条读成「瓦片也整片清掉」，已更正）；死亡重进与 `KillAllEnemies` 回卷也会清 `vines`（原版藤占敌人槽 5，asm:7353 `ldx #$05`）——本作的藤高表下标取 `vines.size()`，残留一根会让新局第一根藤错成 `$60` 档。**真偏离**：`$26` 写到 `TileMap` 而非原版块缓冲，所以藤「卷上去」时不会像原版那样在屏幕外顶出瓦片；②`$26` 写到 `TileMap` 而非原版块缓冲，故藤「卷上去」时不会像原版那样在屏幕外顶出瓦片；③`PlayerCollisionBits` 语义已按 asm 改成「位为 1 = 该方向空」（`ImpedePlayerMove` asm:12349-12351 `eor #$ff / and` 清位），早先是反的 |
| 背景配色控制（A10） | 原版 `BackgroundColorCtrl`（`$0744`）有两个来源：**区域头第一字节低 3 位 ≥ 4**（asm:4404-4412 `and #%00000111 / cmp #$04`，< 4 才是前景装饰）、**行 14 对象 b1 的 d6 置位**（asm:3553-3565 `Alter2`：低 3 位 ≥ 4 时写 ctrl 并把前景装饰清零；d6 清零则走 `Alter1` 只改地形/背景装饰）。它决定两件事：①`$3F00` 通用背景色 = `BackgroundColors[ctrl ? ctrl : AreaType]`（asm:1427 前 4 项 `$22,$22,$0f,$0f` 按 AreaType、后 4 项 `$0f,$22,$0f,$0f` 按 ctrl 4-7；原版经 `$3F10` **镜像**写入 `$3F00`，asm:1461-1470）；②整套调色板——`BGColorCtrl_Addr`（asm:1424 `$00,$09,$0a,$04`，索引 ctrl-4）按 ctrl 选：4→`$00` 不换、5→`$09` `DaySnowPaletteData`、6→`$0a` `NightSnowPaletteData`（这两张只覆盖 `$3F00-$3F03` 四字节，组 1-3 仍来自 AreaType）、7→`$04` `CastlePaletteData`（整 32 字节）。32 关解码结果：3-1/3-2=6（夜色）、3-3=4（黑天）、5-1/5-2/7-1=5（白天雪地）、6-1/6-2=4（夜）、6-3=7（城堡配色），其余为 0。此前这七类关全按「地面关蓝天」渲染 | `SelfTest.backgroundColorCtrl()` 52 条：两个来源分别覆盖（3-3 头 `$94`→4、5-1 头 `$95`→5、6-3 头 `$97`→7，3-1 靠行 14 对象 `$66`→6）、头部低 3 位 < 4 时归前景装饰、d6 清零的 `$07` 不动 ctrl、后出现的 ctrl 覆盖先出现的、32 关全表逐关对值；`UiSelfTest.backgroundByColorCtrl()` 13 条：`BackgroundColors` 8 项取值、ctrl=5/6 只换组 0 而组 1-3 不动、ctrl=7 整表换城堡、ctrl=4 不换且不改原表、`Renderer.skyNesIndex`、以及整帧渲染的天空像素。变异验证 4 项全部被捕获：头部 `>=4` 改 `>4`（5+1 条）、去掉行 14 来源（7 条）、ctrl=7 分支失效（2 条）、ctrl=5 不换组 0（2 条） | ①行 14 的 `Alter2`/`Alter1` 中途改写 `ForegroundScenery`/`BackgroundScenery` 已按列实现，见下一行「行 14 改写装饰（B1）」；②`$3F00` 在原版只在入场 palette 阶段写一次，本工程取「对象流最终值」整关一次，对现有数据等价（3 处 ctrl 对象都在 page 0）；③占位 CHR 下 `chr.isLoaded()` 为假、不应用子调色板，故无 ROM 时只有天空色变化可见 |
| 行 14 改写装饰（B1） | 行 14 对象（跳转表索引 `$2e` `AlterAreaAttributes`，asm:3536-3565）按 b1 的 d6 分两支，**只影响其后各列**：`Alter1`（d6 清零，asm:3539-3551）写 `TerrainControl = b1 & $0f` 与 `BackgroundScenery = (b1 & $30) >> 4`，不碰前景；`Alter2`（d6 置位，asm:3553-3565）取 `A = b1 & $07`，`A < 4` 时只写 `ForegroundScenery = A`，`A >= 4` 时写 `BackgroundColorCtrl = A` 并**把 `ForegroundScenery` 清 0**。生效列是对象所在列的**下一列**：`ProcessAreaData` 挂在 `AreaParserCore` 末尾（asm:3266 `RendBBuf`），且对象要等 `CurrentColumnPos` 等于 b0 高半字节才解码（asm:3459-3464 `BackColC`），故本列装饰早已铺完。同一个 `RenderSceneryTerrain` 里还有一处覆盖顺序：原版先写远景（asm:3198-3206 `SceLoop1`）、再写前景（asm:3207-3212），**前景同格覆盖远景**；此前本工程按「两者都只填空格」处理，远景反而压住了前景。32 关普查：`Alter1` 221 例、`Alter2` 低 3 位 < 4 共 24 例、≥ 4 共 3 例。对照改动前后的解码指纹，本项改变 13 关（3-3、8-3、4-1、3-1、1-4/5-3、2-4/7-4、2-1、4-4、6-3、6-1、8-1、7-1、5-4），其中「前景压远景」单独影响 4 关（3-3、8-3、1-4/5-3、2-4/7-4） | `SelfTest.alteredScenery()` 36 条：合成关覆盖 `Alter1` 改背景（生效列前一列仍是云、生效首列即山）、`Alter2` 低 3 位 2 只改前景且不动 ctrl/背景、低 3 位 4 写 ctrl 并把前景清 0（改前有墙 / 改后无墙 / 头部字段仍记初值）、前景压远景（同格有、无前景对照）、前景墙的行范围（第 5-10 行）且不挡人；实数关对照 3-3 第 153/154 列（云 → 墙）、8-1 第 6/7 列（有墙 → 无墙）、6-1 第 6/7 列（行 14 `$44` 归零前景）。变异验证 4 项全部被抓：生效列少 `+1`（4 条红）、`Alter2` ≥ 4 只改 ctrl 不归零前景（3 条红，含 6-1 实数关）、`Alter1` 的 d5-d4 取错位（4 条红）、改回「前景只填空格」（4 条红） | ①32 关里每处 `Alter1` 的 d5-d4 取值都恰好等于当时的背景装饰值（如 3-3 的 `$10` 对头部 `$11`、8-3 的 `$31` 对 `$b1`），所以「背景装饰逐列改写」在现有数据上没有可见差异，做成逐列是为语义正确；②`BackgroundColorCtrl` 仍是整关单值（`$3F00` 原版只在入场 palette 阶段写一次，见上一行 ②）；③装饰仍只填「地形与对象没占到的格」，与原版「先装饰、后地形/对象」等价；但原版装饰也参与块缓冲下限过滤（asm:3268 `ChkMTLow`），本工程未复刻——32 关里没有会被这道过滤清零的装饰 metatile，故无差异 |
| 开场横管 `IntroPipe` | 行 13 对象的跳转表下标 **34**（`IDX_ROW13 + 0`，asm:3516 `dc.w IntroPipe`；asm:3786 实现）。此前**未实现**，导致 `$29`「管道过场区」一解码就抛「未实现的对象」——世界 1/2/4/7 各有一个该区（1-2/2-2/4-2/7-2 的入场过场），所以 `LevelLoader.load(w, stage)` 一直刻意跳过 area 1。几何是「出口管 + 常量的行号」：长度被 `ldy #$03 / jsr ChkLrgObjFixedLength`（asm:3788）钉成 3（**覆盖 b1 低 4 位**，1-2 的 b1 是 `$40`）→ 共 4 列；`ldy #$0a` 交给 `RenderSidewaysPipe`（asm:3819）后 `dey dey` 得 `$05=8`、管口行 `x=$05+1=9`，于是竖直段从第 0 行铺 8 行、管口落在第 9/10 行（出口管是 `x=b1&$0f-1`，其余 metatile 表 `SidePipeShaftData/SidePipeTopPart/SidePipeBottomPart` 完全共用）。返回后 carry 未置位（只在前两列，`SidePipeShaftData[$03]/[$02]` 都是 `$00`），就把第 **0-6 行无条件刷空**、第 7 行写竖管口——asm:3792 的注释写明了理由："because otherwise it will look like exit pipe"。这个竖管口的取值是 `lda VerticalPipeData,y` 用 `y=$08` 越过 8 项表读出来的，实际读到紧跟表后的 `VerticalPipe` 首指令字节 **`$20`**（`INTRO_PIPE_SHAFT_END`） | `SelfTest.introPipeArea()` 30 条：世界 1/2/4/7 四处 `$29` 的 ptr / 宽 32 / 入场方式 7，`(world, stage)` 表仍把 1-2 落到 `$c0` 而非过场区，管口 4 列第 9/10 行的 8 个 metatile（`$1c/$1d/$1e/$15`、`$1f/$20/$21/$15`），竖管口只出现在第 12/13 列第 7 行、第 8 行空，竖井第 0/6 行被刷空，以及世界 3 没有该区。变异验证 2 项全捕获：把清空循环上限改 0 → 「竖井行 0/6 被清空」报红（`actual=$14`）；不写竖管口 → 第 7 行两条报红（`actual=$14/$15`） | ①原版这两列是「先画竖井、后无条件刷空」，本工程同样先 `renderUnder` 再直接 `buf[r][col]=0`（不复刻 `ChkMTLow` 的块缓冲下限过滤，32 关数据里无影响）；②`$29` 的「从管道走出」过场动画本身仍属管道进入子系统（台账 `t_efb78164`），本行只解决「该区能解码 + 图形正确」 |
| 藤/食人花槽位（A12） | 澄清 asm:8004 `CheckFrenzyBuffer` 真实语义（原文 `tools/ref/smbdis.asm:8004-8017`）：先看 `EnemyFrenzyBuffer`（$06cb，与行 13 的 `EnemyFrenzyQueue` $06cd 是**两套独立单元**），非空就写进 `Enemy_ID,x`；为空时**仅当 `VineFlagOffset == 1`** 才把 `VineObject`($2f) 写进槽位。**它完全不处理食人花**——食人花走 `VerticalPipe`（asm:3859）`jsr FindEmptyEnemySlot`，槽满 `bcs DrawPipe` 跳过生成。**本作无需复刻，是模型等价而非遗漏**：①藤永不与敌人抢槽——`VineBlock` 是 `ldx #$05`（asm:7353）硬编码末槽，`FindEmptyEnemySlot` 只扫槽 0-4（asm:3903 `cpx #$05`），两者调用域不相交；本作用 `Vine` 独立列表承载，行为等价。②食人花由 `World.spawnPiranhaPlants`（World.java:668）按 `pipes()` 一次放完，差异只在「原版槽满可能少一只」，而本作无 6 槽上限，该容量语义在 `Frenzy.slotsInUse` 以「近屏敌人数」近似保留。③`EnemyFrenzyBuffer` 通道的其它用户（Lakitu 投 Spiny $12、Bowser 吐火 $15、烟花 $16）本作各自由 `Lakitu`/`bowserFlames`/烟花逻辑直接投放，不占缓冲 | `SelfTest.vine()` 补 2 条（⑮）：顶出 3 根藤后 `enemies.size()` 不变（藤不占敌人槽）、3 次顶块得到 3 个独立 `Vine`。变异验证：让 `spawnVine` 同时 `enemies.add(new Goomba(...))` → 「藤不占敌人槽」立即报红（`expected=0 actual=3`） | ①原版「藤占槽 5」这一特殊槽本作不存在（槽 5 本来就不给普通敌人），对本作可玩内容无可观测影响；②食人花「槽满不生成」的上限未复刻，见上；③台账原表述「`CheckFrenzyBuffer` 的藤蔓/食人花槽位逻辑」把两条不相干的通道并成一句，已订正 `EnemySpawner.java:20-52` 类注释 |
| 传输区入口（A11） | 对象索引 39 的 `ScrollLockObject_Warp`（asm:3567-3580，原文 `tools/ref/smbdis.asm`）比 40/41 多两件事。**① 定 `WarpZoneControl`**（$06d6）：`ldx #$04` 起，`WorldNumber != 0` 加一次、`AreaType == 1`（地面）再加一次→ 世界 1 = 4、世界 > 1 非地面 = 5、世界 > 1 地面 = 6。**② `lda #PiranhaPlant / jsr KillEnemies`**——把食人花全部失效。之后照常翻转 `ScrollLock`（本条本作早已按 40/41 同处理）。32 关实测只有**两处**：`1-2` 列 198（地下关、世界 1 → 4）、`4-2` 列 230（地下关、世界 4 → 5）。世界 > 1 地面档（6）在原版表里是 `$08,$07,$06` 数据残留，实际关卡不可达。**③ 真跳关**（asm:12285-12327 `WarpZoneObject`）：传输区里的竖管按 ↓ 时 `WarpZoneControl != 0` 就改走跳关分支——`(control&3)<<2` 取 `WarpZoneNumbers`（`World.java:243`）行基址，玩家 X `< $60` 左管、`$60-$9f` 中管、`≥ $a0` 右管，取到的世界号即目标世界，再去 `FindAreaPointer(world, 0)` 拿该世界第 1 区；入口页 0、`AltEntranceControl` 0、强制 `inc Hidden1UpFlag`（asm:12322） | `SelfTest.warpZone()`：32 关对象普查（两处、列号、`areaType`）、开局 `warpZoneControl == 0`、相机未到该列时「值仍为 0 且食人花一只未死」、越过 1-2 列 198 后 `== 4` 且 4 只食人花全灭、越过 4-2 列 230 后 `== 5` 且 2 只全灭、合成关卡覆盖三档编号（4 / 5 / 6）；**⑦ 真跳关 20 条**（`warpJump` 在合成关卡里铺真管口 `$10/$11`，按 ↓ 走完整换区计时器）：左/中/右管分别 → 4-1 `$22` / 3-1 `$24` / 2-1 `$28`，`stage=1`、页 0、alt 0、`Hidden1UpFlag` 为真；4-2 左管（表项 `$24`）判不通并交还 `SUB_PLAYER_CTRL`、中管（`$05`）→ 世界 5；**⑧ 选管按屏幕坐标 6 条**（相机 leftBound 钉在 2817，复现真实 1-2 传输区三根管 col 178/182/186 的屏幕 X = 39/103/167）：分别选中 4 / 3 / 2，以及「同一根管仅把相机右移 40px 就从世界 3 变世界 4」。这一组是**回归性质**——修 `applyWarpZone` 之前它 4 条红（`actual=2`），见右列 ③。变异验证 3 项全部被捕获：编号映射坍塌成恒 4（3 条红）、去掉杀食人花（2 条红，1-2 与 4-2 各一条）、忽略相机页无脑触发（2 条红：「值仍为 0」「食人花一只未死」都翻成 actual=4/0）；另新断言对「去掉 `- camera.leftBound()`」捕获 4 条 | ①**已知偏离**：`WarpZoneNumbers` 里的 `$24` 是原版 minus world 的数据残留，本工程世界号只有 1-8，取到表外值就当「这根管不通」（原版会跳进 `$24` 世界）；实际影响 4-2 传输区的左右两根，只剩中管有效；②**横幅已实现（2026-12-07）**：`WriteGameText`（打印「WELCOME TO WARP ZONE」与三个世界号）由渲染层照抄原版 tile 序列，见下条「传输区横幅」；③**已修的 bug（2026-12-07）**：`applyWarpZone` 原先把 `Fixed.px(player.x)`（**世界**坐标，`Player.java:23`）直接和原版屏幕内门限 `$60/$a0` 比较。合成自测把管放首屏（世界=屏幕），掩盖了这点；实测 1-2 传输区三根管世界坐标 2856/2920/2984 全部 `≥ $a0` → **三根管全跳世界 2**，左管去 4、中管去 3 永远进不去。asm:12298 读的是 `Player_X_Position`（屏幕内），故改为 `Fixed.px(player.x) - camera.leftBound()` |
| 传输区横幅（`WriteGameText`） | 原版 asm:1669-1676 `WarpZoneWelcome` 把正文写进 name table `$25,$84`（= **行 12 列 4**）起 21 个 tile，逐字节 `$20 $0e $15 $0c $18 $16 $0e $24 $1d $18 $24 $20 $0a $1b $19 $24 $23 $18 $17 $0e $2b`，即「WELCOME TO WARP ZONE!」；asm:1760-1770 `PrintWarpZoneNumbers` 再把 `WarpZoneNumbers` 的 3 个字节写进 `$26,$25` / `$26,$2d` / `$26,$35`（= **行 17 列 5 / 13 / 21**）。**这 3 个字节一物两用**：`$04` 既是字形 '4' 也是世界 4（`GetWNum` 用 `dey` 换成世界号），`$24` 既是空格 tile 也是 minus world 37，故 4-2 横幅只看得见中间那个数字、左右两格天生是空的。本作按屏幕坐标画（`Renderer.java:259` `drawWarpZoneBanner`）：触发它的 `ScrollLockObject_Warp` 同帧就翻转 `ScrollLock` 钉住相机，name table 的固定地址与屏幕固定位置等价；状态栏占顶部 4 行（32px），故「name table 行 r」在屏幕上就是 `y = 8r`，正文落在 `y=96..103`、世界号落在 `y=136..143` | `UiSelfTest.warpZoneBannerDrawn()` **22 条**：拿一对**只差 `warpZoneColumns`** 的同形世界（入口列 4 落在第 0 页 → 首帧即触发，另一份不带入口）做逐像素差分，断言横幅确实出现（`diffBox != null`）、纵向 `y=96..143`、横向不出 `x=32..199`；再逐格核 `'W'` 在列 4、`'!'` 在列 24、列 3/25 干净，三个世界号在行 17 的列 5/13/21、列 9/17 是空档；另验 4-2 档（`WarpZoneControl = 5`）tile 为 `$24/$05/$24`，左右占位**照原版数据不画**、只有中间画 '5'。变异：注掉 `render()` 里的 `drawWarpZoneBanner(img, world)` → **8 条红**（「横幅确实画了」+ 两个首尾格 + 三个世界号 + 4-2 的文字行与中管）；把 `WARP_ZONE_NUM_COLS` 的第三个列 21 改成 20（整体只挪一格）→ 1 条红（「世界号 2 在行 17 列 21」） | ①字体仍是占位点阵：接 ROM 后 `hudFont()` 自动换成真实 CHR 字形，位置/tile 号不变；②「只显示一个数字」是原版 minus world 的数据残留，不是漏画 |

| 标题画面与菜单（`TitleScreen` / `TitleMenu`） | 原版 `OperMode=0` 的 `TitleScreenMode`（asm:958-1060）与 `DrawTitleScreen`（asm:1588-1634）。**版面数据在 CHR ROM 尾部**：`TitleScreenDataOffset = $1ec0`（asm:645），`DrawTitleScreen` 从 PPU `$1ec0` 顺序读 314 字节（asm:1600-1611 双退出条件 `cpy #$3a` / `cmp #$04`，落到 `$0300-$0439`）再交给 `WriteBufferToScreen`。格式即原版通用 VRAM 缓冲：`addr_hi, addr_lo, ctl, data...`；ctl 的 d7=1 逐列（PPU 增量 1）否则逐行（增量 32），d6=1 重复同一 tile（长度 = `ctl & $3f`），`$00` 结束。首项 `$20,$a6,$54,$24` 就是「行 5 列 6 起 20 个空格」。本机 ROM 解出的版面：行 18 列 11「1 PLAYER GAME」、行 20 列 11「2 PLAYER GAME」、行 23 列 12「TOP-」，属性表 `$23c9` 起 22 个 `$55`（四象限全 palette 1）。菜单状态机 `GameMenuRoutine`（asm:975-1060）：Start → `ChkContinue` 开局；Select → `SelectBLogic` 切 1/2 玩家并重画蘑菇图标（`NumberOfPlayers ^= 1`、`DemoTimer = $18`、`SelectTimer = $10` 冷却）。蘑菇图标 tile `$ce` 落在**行 18 或行 20 的第 9 列**（asm:1066 `MushroomIconData = $07,$22,$49,$83,$ce,$24,$24,$00` → `$2249` 起竖写 3 格；2 玩家时把 +3 换成空格、+5 换成 `$ce`）。最高分 6 位数字在**行 23 列 16**（asm:2520 `StatusBarData` 首项 `$f0,$06` 是「标题画面的最高分」档，`cpy #$00` 走 `$22xx`）。`DemoTimer` 每「间隔计时器周期」减 1：`DecTimers`（asm:787-800）每帧 `dec IntervalTimerControl`，结果为正只减帧计时器，下溢时重装 `$14` 并减 `$0794-$07a3` 区间——`DemoTimer` = `$07a2` 正在其中，故**上电首帧就减一次、之后每 21 帧减一次**。计时器归零后进入**吸引力演示**：`DemoEngine`（asm:1095-1110）按 `DemoActionData`（21 字节按键位串，asm:1085-1089）与 `DemoTimingData`（22 字节帧数，asm:1090-1093，末字节 `$00` 是「演示结束」哨兵）逐段给出 `SavedJoypad1Bits`——原版的状态机是「计时器非零就一直用当前动作，归零才 `inc DemoAction` 换下一段」，所以每段恰好持续 `DemoTimingData[i]` 帧，总长 1119 帧（`$9b+$10+$18+$05+$2c+$20+$24+$15+$5a+$10+$20+$28+$30+$20+$10+$80+$20+$30+$30+$01+$ff`）。本作 `model.DemoEngine` 逐字节照抄这两张表与状态机，`toInput(bits)` 按 asm:651-658 的位定义转成 `Input`（`$01`=右、`$02`=左、`$04`=下、`$08`=上、`$40`=B、`$80`=A）；`MarioGame.startDemo()` 现造一局 `LevelLoader.load(1,1)` 喂这些按键跑真物理（等价于原版「标题初始化时已经把 1-1 解析进名字表，演示只是跑引擎」），演示期间不消费声音事件（静音） | `UiSelfTest.titleScreenLayout()` 15 条（全部用**自造脚本**，不含任何 ROM 字节：行写/竖写、d6 重复、`$23c0` 属性区、`$00` 终止、8KB CHR 走真实脚本偏移、4KB 只剩背景表时偏移退到 `$ec0`、无 CHR 回退内置版面）；`titleMenuInteraction()` 10 条（`DemoTimer` 初值 `$18`、首帧即减一次、第 22 / 43 帧再减、Select 切玩家与 `SelectTimer` 冷却、Start 置开局）；`titleScreenRendered()` 15 条（尺寸、状态栏 MARIO 与 1-1 在位、第 18/20 行菜单文字、蘑菇光标落在 1P 行 / 2P 行且另一行为空、最高分 6 位右对齐与最高位 0 留空、菜单文字不随分数变、**续关提示：字符都在字模表内 / 落在 32×30 版面内 / 不传提示时该行整行无墨迹 / 每个可见字符都真的落笔**）；`titleModeGate()` 10 条（带标题构造时停在标题、标题下世界帧号不动、回车换 World 并开始推进、TAB 切 2 玩家、**Tab 未被焦点遍历键吞掉**、默认构造不经过标题）；`titleAttractDemo()` 34 条（第 483/484 帧的开演时机、演示帧 = 渲染器直画该局且 ≠ 标题版面、脚本确实把马里奥推向右、播满 1119 帧仍在演、读完哨兵回标题且菜单计时器复位 `$18`、演示那一局被丢掉、演示中回车直接开局 / TAB 回标题、到期那一帧按 Start 是重放标题；**新增 14 条守「按任意键退出」**：未映射键能退出、退出丢掉那一局、回标题后重复按下不被当成开局、第二次自动开演、不按键演示继续推进、开演前按过键仍能开演且不被误退、同一键松手后再按仍能退出、按住不放（模拟 OS 自动重复）不会在下一帧误退）。变异验证 12 项全捕获：注掉蘑菇绘制（2 条红）、d6 恒假（3 条红）、去掉标题门控（4 条红）、把渲染门控写成 `if (onTitle)`（2 条红：演示帧与标题版面差 0 像素）、演示期间不跑引擎（1 条红：x 40→40）、`demoExpired()` 恒真（12 条红）、`DemoTimingData[0]` 由 `$9b` 改 `$10`（逻辑层 5 条红）、**Game Over 改回就地重开（3 条红）、提示恒不画（1 条红，且只有「基准未被污染」那条抓得到——正是它防恒真的意义）、接线写成 `!hasContinue()`（3 条红）、三参版本默认也画提示（3 条红：即「基准与被测同时改变 → 假绿」的经典形态）、文案含字模没有的 `+`（2 条红）、提示行越界到第 30 行（2 条红）** | ①**本机 ROM（小霸王改版）把 logo 区刷空了**：行 4-14、列 5-26 整片是 `$24`，解码出来只有三行菜单文字。这是 ROM 数据而非本作缺陷——解码器只读 ROM，换原版 ROM 会自动显示 logo；②**吸引力演示已实现，有两处故意偏离**（`GameMenuRoutine` asm:972-988 的判定顺序，演示进行中即 `DemoTimer == 0`）：原版**按 `Start` 会回标题而不开局**——asm:976-977 命中后跳 `ChkContinue`，而 asm:1035-1036 `ldy DemoTimer / beq ResetTitle` 在计时器已归零时直接回标题；按 `Select` 同理（asm:994-995 `beq ResetTitle`）；其余键落到 asm:988 `jmp RunDemo` 继续跑，因为 `DemoEngine` 每帧把脚本位直写 `SavedJoypad1Bits`（asm:1105-1106）盖掉玩家输入。本作的偏离是：**(a) 演示中按 Enter 直接开局**（原版回标题），否则「按回车开局」在挂机后要多按一次；**(b) 任意键都能退回标题**（原版只有 Start/Select 能），见 §6。其余照抄：演示期间 `OperMode` 仍是 0（故 `GetAreaMusic` 早退、演示静音，asm:2794-2796），演示一进掉命子程序（`GameEngineSubroutine == $06`）就 `ResetTitle`（asm:1026-1028），播完回标题时相当于 `InitializeGame` 重开一局（清内存 + `DemoTimer = $18`）；③状态栏是初值 0 分 / 0 币 / 1-1 / 000；最高分不再恒 0——上电从存档读入、每帧对分数取大、Game Over 时落盘，见下条「存档 / 续关」；④`$55` 属性未参与着色：`Font` 是单色通道，而该屏四象限同为 palette 1，等价 |
| HUD 倒计时初值与递减相位 | 原版 `Entrance_GameTimerSetup`（asm:2868-2873）把 `GameTimerDisplay`（`$07f8`）写成 [4,0,1]＝**401**，而 `GameTimerCtrlTimer`（`$0787`）RAM 初值是 0；于是开局锚点帧是 401/ctrl=0，下一帧 `RunGameTimer`（asm:6437-6469）立刻减到 400 并置 ctrl=`$18`(24)，此后每 24 帧减 1（t=25→399）。本作 `timeLimit=400` + `gameTimerCtrl` 初值 `Tuning.GAME_TIMER_CTRL`=24：t=0 即 400/24、t=24→399。**两端锚点差 1 帧**（原版 t 对文本作 t+1，`tools/diff_frames.py` 就是这么配的），对齐后递减帧完全同相，**数值无需改动** | `.tmp/nesenv/bin/python tools/oracle_timer.py --frames 28` 看原版前 28 帧的 timer/ctrl/player_x；本作侧由 `SelfTest.timerFreeze()` 的「72 帧减 3」锁定 | 将来若把 `timeLeft` 加进 diff 四列，原版锚点帧 401 vs 本作 400 会产生 1 帧假分叉，需按段尾边界快照处理 |

自测现状（`sh run.sh --test`）：

```
逻辑内核 1710 / 差分比对器 25 / 渲染 549 / 音乐层 294     失败 0
```

> 渲染层 549 条中含 `UiSelfTest.itemSpritesUseChrTable()` 8 条（道具 CHR 图块表、右列镜像、以及「镜像真的发生」的反向证据）。镜像那条做过变异验证：把 `PowerUpGfx.rightMirrored()` 临时改为恒 `false`，3 条断言立即失败（左右不对称像素 32、平移重叠像素 16）。 之后火球/爆炸加了 `UiSelfTest.fireballSpritesUseChrTable()` 10 条，同样做过变异验证（去掉翻转位 3 条失败、爆炸三帧退化成同帧被抓住）。旗帜（7 条）、库巴与乌贼（26 条）、云龟/刺猬点阵（7 条）之后，又补了 `specialEnemyGfxRows()` 15 条专门锁「云龟/刺猬/锤子兄弟走各自 CHR 偏移」这张映射表。背景配色（A10）再加 `backgroundByColorCtrl()` 13 条，锁 `BackgroundColors` 8 项取值与 `BGColorCtrl_Addr` 选表（ctrl=5/6 只换组 0、7 整表换城堡、4 不换表），变异 4 项全捕获。青鱼再加 2 条（灰鱼 `enemyOffset` = `$48`、红鱼 = `$48+6`）。管道过场区（`IntroPipe`）再加 `introPipeArea()` 30 条，锁 `$29` 的入场方式 7 与 4 列管口/竖管口几何，变异 2 项全捕获；行 14 改写装饰（B1）加 `alteredScenery()` 36 条，锁 `Alter1`/`Alter2` 的逐列生效与「前景压远景」，变异 4 项全捕获。传输区横幅（`WriteGameText`）再加 `warpZoneBannerDrawn()` 22 条，锁 asm:1669-1676 的行列与三个世界号，变异（注掉渲染调用）8 条红。标题画面再加 44 条（`titleScreenLayout` 15 / `titleMenuInteraction` 10 / `titleScreenRendered` 14 / `titleModeGate` 5），吸引力演示再加 19 条（`UiSelfTest.titleAttractDemo()`）与逻辑层 29 条（`SelfTest.demoScript()`：两张数据表逐字节、总长 1119、分段边界、哨兵幂等、位→`Input` 映射），见上表「标题画面与菜单」行。存档再加渲染 21 条（`saveAndContinue()`，跨实例落盘往返与 A+Start 续关）与逻辑层 30 条（`saveData()`，编码宽容性与「坏文件绝不让游戏起不来」），见上表「存档 / 续关」行。

---

## 3. 未核准（必须 ROM 才能补）

| # | 缺什么 | 现状（file:line） | 补齐步骤 | 不补的后果 |
| --- | --- | --- | --- | --- |
| V1 | **CHR 图块位图** | **背景层 + 玩家 + 敌人 + 道具 + HUD 已可接真实 CHR**：`./run.sh -Dsmb.chr=xxx.nes` 即可，`ChrSheet.fromBytes` 按 iNES 头切出 CHR 段。背景走 PT1（+256，见 §2 末行）；**玩家**（`PlayerGraphicsTable`，asm:14400）、**敌人**（`EnemyGraphicsTable` + `EnemyGfxTableOffsets`，asm:13552/13597，`src/ui/EnemyGfx.java`）、**道具**（`PowerUpGfxTable`，asm:13476，`src/ui/PowerUpGfx.java`）都走 PT0（`ChrSheet.spriteIndices`，**不叠** +256）；**HUD 字形走 `ChrFont`**（`Renderer.hudFont()`）。**火球与火球爆炸已接入**（`ExplosionTiles` + `DrawFirebar` 翻转位，asm:14237-14300，`src/ui/FireballGfx.java`）。**烟花爆炸已接入**（与火球爆炸同一套 `ExplosionTiles = $68,$67,$66`，asm:14256，`Renderer.drawFireworks`）。**砖块碎片已接入**（`DrawBrickChunks`，tile `$84`/palette `$03`，翻转位取 `FrameCounter` 的 bit2/bit3，asm:14163-14182，`src/ui/BrickChunkGfx.java`）。**两面旗帜已接入**：杆上三角旗（`FlagpoleFlagObject`，3 sprite `$7e/$7f/$7e` 调色板 1，asm:3984/13260）与城堡星旗（`StarFlagObject`，4 sprite `$54-$57` 调色板 2，asm:3748-3764/10444-10554），均走 PT0。`Tuning.ROM_ASSETS_APPROVED` 仍为 `false`（`Tuning.java:38`） | 上述已接入的部分：直接给 `.nes`。砖块碎片：已搬 `DrawBrickChunks` 的 tile/palette/翻转（`UiSelfTest.brickChunkSpritesUseChrTable()` 覆盖四种翻转组合）。敌人 CHR 路径（`Renderer.drawEnemyChr`）现有 `UiSelfTest.specialEnemyGfxRows()` 覆盖「偏移映射 + 3 行 24px 纵向对齐」；**云龟 `$90`/刺猬 `$24`/锤子兄弟 `$a8` 已接通**（此前漏接，会被静默画成 Goomba/占位） | **碎砖已是原版像素**（与旗帜、烟花同路径，见左） |
| V2 | **差分测试基准 CSV** | **已补齐**：不再依赖 FCEUX+Lua，改由 `nes-py`（纯 Python 后端的 NES 模拟器，可直接读 2KB RAM）真跑 ROM 导出基准表——`tools/oracle_frames.py`（原版）+ `probe/FrameTable.java`（本作）+ `tools/diff_frames.py`（分段比对），一条命令 `./run.sh --oracle [N]` 跑完三段（`run.sh:66` `run_oracle_diff`）。**1-1 一直按右跑 3000 帧：3 段共 1632 帧逐帧一致，分叉 0** | 复现：`./run.sh --oracle 3000`，退出码 0 即通过。需一次性装 nes-py（`python3 -m venv .tmp/nesenv && .tmp/nesenv/bin/pip install nes-py`）——**只此子命令需要**，编译/自测/游戏本体都不碰 | 已覆盖 1-1 的「右跑 + 三次死亡重进」；跳跃另有 `jumpright` 脚本（§4.1：第 1 段 726 帧 0 分叉；第 2 段剩 208 帧，根因是原版 `PlayerEnemyCollision` 的 `FrameCounter` 隔帧门叠上原版掉帧相位，**未修**，另见该节末「死亡停点的隔帧门」）；主动踩敌人另有 `stomp` 脚本（§4.2：修掉「撞到哪一侧 ≠ 玩家朝哪走」后分叉从 228 降到 22，剩余 22 帧是同一个 `FrameCounter` 隔帧门，**未修**）；进管另有 `pipe` 脚本（§4.3：修掉「方向位作废早于起跳」后 901 帧分叉 795→773，**未收敛**，首个根因是本作缺开局 `PlayerEntrance` 帧）；**未覆盖**其余 31 关 |
| V3 | **RAM 探测地址** | **已补齐**：地址表在 `tools/oracle_frames.py:42-61` 的 `ADDR`（`player_x=$86`、`player_y=$CE`、`player_y_high=$B5`、`player_page=$6D`、`screen_left_page=$71A`、`screen_left_x=$71C`、`oper_mode=$770`、`saved_joy1=$6FC`、`player_state=$1D`、`world_number=$75F`、`level_number=$75C`，另加 `player_x_sub=$705`、`player_y_sub=$433`、`player_x_speed=$57`、`player_y_speed=$9F`、`frame_counter=$09` 五个键，与 `docs/01` R2.1 的量表一一对应；速度两个是 `read()` 原样返回的 0..255，取符号要自己减 256），已由 3000 帧 + 301 帧实测证明可用（两侧列格式一致、分叉 0）。`docs/04` §9.2 的 5 处 `【待 ROM 核准】` 已全部填实 | 已无需补齐；新增导出量时在同一 `ADDR` 表加键即可 | — |
| V4 | **ROM SHA-1** | `Tuning.ROM_SHA1 = ""`（`Tuning.java:44`） | 用户提供 ROM 后填入，防止用错版本基线 | 换了 ROM 版本做基线会得到假分叉 |
| V5 | **ctrl 值到姿态的映射** | **已定调**：`BBOX_CTRL_SMALL=1` / `BIG=0` / `BIG_CROUCH=2` 三者由 asm:5592-5599 `SizeChk` 的分支结构直接确定（`PlayerSize` 非零 = 小，见 asm:2721，另有三处同极性佐证 asm:14682/14701/6136），原「【映射待 ROM 实测确认】」标记已在 `Tuning.java` 撤掉 | 无需补齐；若将来实机抓 `$0200-$02xx` 走到相反结论，`SelfTest.ctrl` 组的 3 条 bbox 断言会先报红 | 逻辑不受影响（盒高只影响碰撞边界 1~2 帧） |

> V1 与 V2 都**仍需要用户自己合法持有的 ROM**（仓库不含、也不下载任何版权数据）。
> 区别是 V2 不再需要用户另外提供一份「原版跑出来的基准表」——那份表现在由本仓库的
> `tools/oracle_frames.py` 直接从 ROM 现跑，见 §4。

---

## 4. 逐帧差分是怎么跑起来的（V2 已补，一条命令）

以前这条链路缺「原版基准表」，只能比两份自产帧表。现在改成三段式，全部由本仓库工具产出：

| 段 | 工具 | 产出 |
| --- | --- | --- |
| ① 原版基准 | `tools/oracle_frames.py`（nes-py 真跑 ROM，直读 2KB RAM） | `frame,playerXpx,playerYpx,cameraLeft` |
| ② 本作帧表 | `probe/FrameTable.java`（同一个四列口径） | 同上 |
| ③ 分段比对 | `tools/diff_frames.py` | 逐段 `比对数/分叉/边界`，退出码 0/1 |

```
./run.sh --oracle 3000
# 依赖（只此子命令需要，编译/自测/游戏本体都不碰）：
#   python3 -m venv .tmp/nesenv && .tmp/nesenv/bin/pip install nes-py
# 退出码：0 逐帧一致 / 1 有分叉 / 2 装不上或找不到 ROM
```

**实测结论（1-1，一直按右，3000 帧）**：3 段共 1632 帧逐帧一致，分叉 0。

口径细节（两侧都按此对齐，改之前先读代码注释）：

- `playerXpx` 用**世界坐标**（原版 `Player_PageLoc<<8 | Player_X_Position`）——原版 X 是屏幕内坐标，
  不补页号会和本作的 `Player.x` 差出相机量；
- `playerYpx` 用 `Player_Y_Position + (max(0,Y_HighPos-1)<<8)`——`Player_Y_HighPos` 是**状态标记**
  （1=屏内 / 2=已掉出下沿），死亡下坠时低字节会按 8 位回绕成 3、7、12…；
- 起点 t=0 取「玩家位于 $(40,176) 且 OperMode=1 的连续第二帧」，本作取「世界建好、尚未 step」。

**为什么比对要分段**：两侧都会在关卡重进时把坐标清零（原版 `InitializeArea`，本作 reload 流水线），
这些全零行没有信息量，但**段边界有**——它断言两边在同一帧开始重进。分段后逐段配对，
另外两条已实测确认的例外：①段尾一帧的「半清零中间态」只记边界快照不计分叉
（原版先清 Y 低字节、下一帧才清 `Y_HighPos`，合成 y 会读成 768）；②原版第 3 条命用完会清零回标题
并自己跑演示画面，本作停在 game over 冻结态，故基准多出的尾段不参与比对。

验收门槛沿用 `04-detailed-design.md` §9.3：**1-1 跑 3000 帧逐帧完全相同**（已达成）。
但「一直按右」只走了右跑与死亡重进这条路径，**其余 31 关仍是空白**（跳跃见 §4.1、
踩敌见 §4.2、进管见 §4.3，三节各留一小段未收敛）——扩覆盖面时按「同一按键脚本喂两侧」的方式加，
不要靠肉眼。

### 4.1 跳跃覆盖（右侧新增 `jumpright` 脚本，2026-12-08）

两侧同一脚本：**始终按右，从 t=1 起每 60 帧的前 12 帧按住 A**
（`tools/oracle_frames.py` 的 `JUMP_PERIOD/JUMP_HOLD` 与 `probe.FrameTable` 的同名常量必须逐字一致；
按键只能由**帧号**决定，不能用「一落地就跳」这类事件驱动，否则落地帧差一帧就永久错相）。

```
./run.sh --oracle 3000 jumpright        # 同一入口，第二参数切脚本
```

**实测结论（1-1 + 跳跃，3000 帧，2026-12-09 复测）**：

| 段 | 比对数 | 分叉 | 说明 |
| --- | --- | --- | --- |
| 1（第 1 条命） | 726 | **0** | 逐帧全同，含 3 次满跳与撞 Goomba 后的停点 |
| 2（第 2 条命） | 725 | 103 | 首分叉基准 f1397：基准 `x=695` / 本作 `x=697`（原版 f1395/f1396 掉帧、同一 `FrameCounter` 连续两帧），见下文「死亡停点的隔帧门」 |
| 3（第 3 条命） | 1141 | 1 | 仅 f2901 重进前的半清零中间态（原版先清 Y 低字节、下一帧才清 `Y_HighPos`） |

历史上这段曾有三层分叉，均已修复或已定性，现行基线测不出前两层：

1. **跳跃相位差 1 帧**（原版「A 按下那一帧不做垂直位移」，`ProcJumping` 当帧置 `Player_Y_Speed=$fc`，
   随后经 `JumpSwimSub` 同帧 `MovePlayerVertically`，而 `ImposeGravity` 是先位移后加力，asm:7716-7720；
   静态读 asm 推不出这个差，以 ROM 实测为准）。
   **不是物理差异，是两侧驱动口径差异**：现在由 `probe.FrameTable.dumpJumpSegmented()` 统一吸收——
   本作第 `f` 步取脚本第 `f-1` 帧的按键（`shift + 1`，见 `FrameTable.java:109`），
   等价于复刻「原版按键在 NMI 里由 `ReadJoypads` 写入、下一帧 `GameCoreRoutine` 才消费」（asm:780）。
   **没有改本作物理**——全局给输入加一帧延迟会连带改掉水平手感，而水平方向实测零分叉，不能一刀切。
2. **撞墙当帧的滚动差 1px**（旧「帧 199 起 `cameraLeft` 差 1」）：原版 `asm:5592 PlayerMovementSubs`（移动）
   → `asm:5606 PlayerSubs: jsr ScrollHandler`（滚动）→ `asm:5610 PlayerBGCollision`（碰撞），
   撞墙置 `SideCollisionTimer=$10` 的 `ImpedePlayerMove`（asm:12319-12335）只由 `PlayerBGCollision` 调用
   （asm:11831/12015/12117 三处），所以原版撞墙当帧的滚动判定看不到这个计时器；本作原先滚动排在玩家物理之后
   → 晚滚 1px。修法：滚动段抽成 `World.stepScrollPhase()`（`camera.update` + `clampPlayerToScreenEdges`），
   由 `Player.step` 在 `resolveCollisions` **之前**调用；`World.stepCamera()` 退化为「帧末记录
   `Player_Pos_ForScroll`」＋「本帧没跑到滚动段时的兜底」（管道过场 / 滑杆 / 受伤闪烁 / 变身等早退路径）。
   自测 `SelfTest.frameOrder()` 3 条（帧 198 相机 194 / 帧 199 撞墙当帧仍滚到 195 / 计时器当帧已置 `$10`），
   变异「删掉 `Player.step` 里的调用」→ `expected=195 actual=194` 报红。
3. **旧「帧 213 差 1px」**（撞墙后速度恢复首帧）：已随 `impedePlayerMove` 只清 `Player_X_Speed`
   高字节、**不碰** `Player_X_MoveForce`（asm:12337 `sty Player_X_Speed`，见 `Player.java:1241` 附近注释）
   而消失——段 1 现在 726 帧 0 分叉，撞墙后恢复出发与满速行走全部对齐。

#### 死亡停点的隔帧门（段2 的 208 帧根因，2026-12-09 取证，**未修**）

段 2 的 208 帧分叉全部来自同一个机制：**撞 Goomba 判定的当帧相位**。

- 原版 `PlayerEnemyCollision` 入口有隔帧门 `asm:11295-11297`：`lda FrameCounter / lsr / bcs NoPUp`
  ——`FrameCounter` 的 d0 置位（奇数帧）就整段跳过玩家×敌人判定。
- ROM 实测（`jumpright` 脚本，基准表 + 同法读 `$6d/$86/$cf/$09` 导出的敌人坐标表）：
  **同一只 Goomba、同一位置，两条命的停点不同**——
  第 1 条命原版停 `x=697`（f515 `FrameCounter=$a1` 奇数帧照旧走过去，f516 才判撞）；
  第 2 条命原版停 `x=695`（f1396/f1397 的 `FrameCounter=$9e` **连续两帧同为偶数**，判撞提前一帧）。
- 本作 `frame` **严格 +1**，原版却会掉帧，于是两条命本作都停 `697`：与第 1 条命一致、与第 2 条命差 2px。

**2026-12-09 已修（部分）**：`stepEnemyCollision` 现在套同一道隔帧门
（`World.shouldResolveEnemyCollision()` → `enemyCollisionOnFrame`，与敌人×敌人共用）。
关键是**先修 Goomba 盒几何、再套门**：此前盒顶比原版高 6px（取整 16 高盒 `[y,y+16]`），
玩家盒底提前 2 帧就压到盒顶，单套门只是把错位从「早 2 帧」缩成「早 1 帧」，
所以当年试完看见「段 2 一点没减少」就撤回了。盒改成 `[y+6,y+12]`（`Goomba.hitboxTop()`，
即原版 ctrl 9 行的 `$cf+14/$cf+20` 减去本作 `y` 与原版 `$cf` 的 8px 差）之后：

| 场景 | 修前 | 修后 |
| --- | --- | --- |
| `--oracle 1500 jumpright` 段 2 | 208 分叉 | **103**（段 1 仍 0） |
| `--oracle 460 stomp` | 6 处 / 22 帧 | **0**（461 帧全同） |
| `--oracle 3000`（只按右） | 0 | **0**（未回归） |

同一批还修掉两条逻辑内核红（`踢壳后变成滑行壳` / `踢壳新增一个浮空数字`）：那些用例原先任意相位
驱动，被隔帧门挡掉；现在先 `while (!enemyCollisionOnFrame(w.frame()+1)) step()` 对齐再迈步。

**剩下的 103 帧仍是 `FrameCounter` 掉帧语义**：原版 f1395/f1396 的 `FrameCounter` 都是 `$9e`
（连续两帧同值），本作 `frame` 严格 +1，于是同一位置的判撞帧落点差 1 帧（停点 695 vs 697）。
要把这层也啃下来必须搬真的帧计数器——**不能再拿 `frame & 1` 硬凑**，理由见上。
本作需要一个独立于严格递增 `frame` 的 `FrameCounter` 字段，并让自测用例按该字段相位驱动。
在那之前**不要**再加 `frame & 1` 这类「假隔帧门」：它既修不好段 2，又会连带打坏踢壳路径。

**2026-12-10 又排除一条路：对齐 `IntervalTimerControl` 相位会修好段 2、但打坏只按右的主基准。**

- 现象定位（新探针 `probe.ReloadTrace`）：本作重进流水线比原版短 1 帧——中间屏等待在 f=859
  读到 `ScreenTimer` 归零、摆位行 880；原版 860 归零、摆位 881。1 帧差把段 2 整条时间轴错开，
  而隔帧门按帧号奇偶开合，于是「贴边判撞」落在门的关闭帧上：原版 f1396 `FrameCounter=$9e`（偶）
  当帧玩家盒 `[120,130]` 与敌盒 `[130,140]` 贴边即判撞（`cbits=$01`），本作同位置被跳过、走到 697 才判。
- 试过的修法：`IntervalTimerControl`（`$077f`）初值由 `$14` 改 0（原版进关卡那一帧实测就是 0：
  nes-py 读 `$077f` 得 t=0 为 0、t=1 为 20，此后 t≡1 (mod 21) 才是区间节拍），并让死亡重进不再重置它。
  摆位行因此 880→881，与原版对齐。
- **实测取舍（不可两全）**：

  | 场景 | HEAD（初值 `$14`） | 相位改 0 |
  | --- | --- | --- |
  | `--oracle 1700 jumpright` 段 2 | 208 分叉 | **0** |
  | `--oracle 3000`（只按右，3 段 1632 帧） | **0** | 209 分叉（段 2 自帧 759 起停点 297 vs 295） |
  | `--oracle 460 stomp` | 0 | 0 |

  原因：`right` 段 2 原来那 1 帧段偏移（本作 566 / 原版 567）恰好把隔帧门相位抵消掉了；
  `jumpright` 段 2 则因为中途原版掉帧次数为奇数，反过来要求「对齐且奇偶相反」。
  同一份全局帧号奇偶**无法同时满足两个脚本**——这就是上一段「必须搬真 `FrameCounter`」的量化证据。
- 结论：保留 `$14` 相位（主基准优先），`jumpright` 段 2 的 208 帧残差留给真帧计数器。
  别再用「挪 1 帧」去凑某个脚本：`RELOAD_SCREEN_HOLD_START` 的注释里已有同一教训。

包内 API 也可直接调用（与 CLI 共用同一实现，`probe.DiffCli.compareTexts`）：

```java
DiffRunner.Csv baseline = DiffRunner.parse(baselineText);
DiffRunner.Csv actual   = DiffRunner.parse(actualText);
DiffRunner.Result r = DiffRunner.compare(baseline.header, baseline.rows, actual.rows);
// r.identical / r.firstDivergentFrame / r.field / r.expected / r.actual
```

> 表头不一致时 CLI 直接判分叉并报 `<表头>`——不拿基准表头去贴本作数据，
> 否则「首个分叉字段」这个结论本身就是错的。

两份现成帧表也可以用通用比对器直接比（逐行、不分段，`/run.sh --diff`）：
`./run.sh --diff A.csv B.csv`，退出码 0 一致 / 1 分叉 / 2 用法或读文件失败。

### 4.2 踩敌脚本 `stomp`：撞到哪一侧 ≠ 玩家朝哪走（2026-12-08）

两侧跑同一脚本：**始终按右，只在 t ∈ [160, 172) 按住 A**（一次满跳，落点正好踩到 1-1
首屏那只 Goomba）。入口 `./run.sh --oracle 460 stomp`。

这一段抓到并修掉一个**真 bug**：`Player.impedePlayerMove` 用「玩家朝哪走」冒充「撞到哪一侧」。
是本项目继「碰撞位语义反了」之后第二处同类错误——**方向相关的量要分清是谁的方向**。

#### 4.2.1 症状

分叉起点帧 172：基准 `267,135,155` / 本作 `266,135,155`，其后本作 **x 每帧减 1**
（266→265→264→263→261，同时相机卡在 155 不动），基准继续右进（267→268→270→271→273）。
修复前累计 228 帧分叉。

`.tmp/oracle_state_stomp.py`（nes-py 直读原版 RAM 的一次性探针，未入库）在 t=170~174 逐帧取证，
原版同一时刻：

| 量 | 原版 | 含义 |
| --- | --- | --- |
| `Player_CollisionBits` | `$ff → $fd` | 确实**撞到了**左侧（清掉 bit1） |
| `SideCollisionTimer` | `$00` 全程 | **没**进回推分支 |
| `Player_X_Speed` | `$18`（24）不变 | 速度没被清零 |
| `Player_X_Position` | 267 → 268 | 位置没被推回 |

同一次 dump 出的原版块缓冲 `Block_Buffer_1 = $0500`（13×16，行 r = 世界 y 32+16r）里
r11/r12 全是 `$54`（地面），与我们 `TileMap` 的行列**完全对齐**；行 7 整行为 `$00`——
即这一刻玩家**左缘**（探点 `x+2 = 268` → 列 16）擦到的是自己**身后**的方块角，
右缘（`x+13 = 279` → 列 17）是空的。

#### 4.2.2 根因

旧实现按 `movingDir` 决定「往哪推」以及「这是不是背面」：

```java
if (movingDir == MOVING_RIGHT) { if (vx < 0) return; push = -1; }   // 旧：朝右就当成右侧有墙
```

原版 `ImpedePlayerMove`（asm:12321-12351）**根本不读 `Player_MovingDir`**，它读 `$00`
——调用方塞进来的「撞到哪个探点」：

| `$00` | 来源 | 含义 | `Player_X_Speed` | 结果 |
| --- | --- | --- | --- | --- |
| `2` | 侧检第 1 轮（`lda #$02`，asm:12033） | 左缘 | `>= 1` | `bpl ExIPM`：**只清位，不清速不推位** |
| `2` | 同上 | 左缘 | `<= 0` | 推**右** `+1` |
| `1` | 侧检第 2 轮（`dec $00`） | 右缘 | `< 0` | `bmi ExIPM`：只清位 |
| `1` | 同上 | 右缘 | `>= 0` | 推**左** `-1` |

判据是「**速度是否在远离那一侧**」：跑动中左缘蹭到身后方块，`vx = +24` 正在远离左侧，
所以只清位。唯一的例外是脚部路径（asm:12013-12016 `lda Player_MovingDir / sta $00 /
jmp ImpedePlayerMove`）——落地贴到方块侧边时，按移动方向把障碍当作在前进侧。

顺带对齐了探点序列：原版两次循环里 `BHalf` 用 `ldy $eb / iny` **不回写 `$eb`**，
真实探点是 `adder+3, adder+4, adder+4, adder+5`——大马里奥的 `adder+6`（右下角）
**从不探测**。现在 `checkSides` 只走 `adder+3/4/5` 三个下标（`src/model/Player.java:1143`），
等价于原版去重后的集合。

#### 4.2.3 改法与验证

`checkSides` 把**命中的探点下标**传进 `impedePlayerMove(side)`，`SIDE_LEFT = 0x02` /
`SIDE_RIGHT = 0x01` 直接沿用原版 `$00` 的取值（`src/model/Player.java:258-260`）；
`impedePlayerMove` 只用 `vx` 判「有没有在远离」，两种分支都照 `ExIPM` 清对应那一位。

| 验收 | 命令 | 结果 |
| --- | --- | --- |
| 修复前 | `./run.sh --oracle 460 stomp` | 分叉 228，首分叉帧 172 |
| 修复后 | 同左 | 分叉 **22**，首分叉帧 **195** |
| 帧 17x 已归零 | `./run.sh --oracle 460 stomp 2>&1 \| grep -c '帧 17[0-9]：'` | `0` |
| 无回归 | `./run.sh --test` | 通过 294 / 失败 0 |

**剩下的 22 帧（帧 195 起）已清零（2026-12-09）**，461 帧逐帧全同。它其实是两层叠出来的：

1. **Goomba 盒几何错**：本作原先用取整 16 高盒 `[y,y+16]`，盒顶比原版高 6px。
   原版 `Enemy_Y_Position`（`$cf`）=184、盒 `[198,204]`、玩家盒底 194 未判、199 才判（`tools/oracle_bbox.py
   --input stomp` 实测）；本作同位置 `y`=192，故盒应为 `[y+6,y+12]`（`Goomba.hitboxTop/hitboxBottom`）。
2. **缺 `FrameCounter` 隔帧门**（asm:11295-11297）：`stepEnemyCollision` 现在也走
   `enemyCollisionOnFrame`（与敌人×敌人同一个入口），只在偶数帧解算。

另有一处连带修：踩踏反弹只写 `Player_Y_Speed`（asm:11512），**不清 `Player_Y_MoveForce`**——
本作原先顺手 `vyFraction = 0`，导致上升第一帧就少 1px、到帧 202 累积成 3px。
三处都归零后本段才真正逐帧一致。

---

### 4.3 进管脚本 `pipe`：方向位作废的时机（2026-12-09）

`pipe` 脚本是「右 + B + ↓ 常按，A 按周期脉冲」（`tools/oracle_frames.py` 的 `PIPE_PERIOD/HOLD/PHASE`
与 `probe.FrameTable.pipe` 必须逐字一致）。常按 ↓ 意味着**地面上方向位会被作废**（蹲下锁左右），
所以玩家的水平加速只在起跳后的空中帧发生——这让「作废判定读的是哪一帧的 `Player_State`」变得可观测。

**修复的 bug**：`Player.step` 里先跑 `playerPhysicsSub`（起跳，会把 `Player_State` 置 1），
再算 `lastLRButtons`。而原版作废段 asm:5583-5590 在 asm:5591 `jsr PlayerMovementSubs`
**之前**，那时 `Player_State` 还是 $00，作废成立。顺序颠倒后起跳当帧 state 已是 1 →
作废失效 → 蹲着起跳那一帧多施加一次水平加速。修法：把 `lr` 提前到起跳前算好，
经 `updateHorizontal(in, lr)` 传入（单参重载保留给自测直调，两者在无起跳时等价）。

| 验收 | 命令 | 结果 |
| --- | --- | --- |
| 起跳帧亚分数 | `.tmp/oracle_xsub.py` 与本作探针同列对齐 | 修复前本作帧 2 的 `Player_X_MoveForce` 被推成 152，原版停在 **0** |
| pipe 分叉数 | `./run.sh --oracle 900 pipe` | 修复前 795 → 修复后 **773** |
| 无回归 | `./run.sh --test` | 通过 1710 / 25 / 549 / 294，失败 **0** |
| 右跑仍满分 | `./run.sh --oracle 600 right` | 第 1 段 403 帧 **0 分叉** |

**修复只做了一半，剩下的是另一层，不要再用「多加速一次」去凑**：修复后 pipe 的首处差分
从帧 81 前移到**帧 9**（x 少 1px）。原因是原版帧 3 一次性施加 **+304**（= FrictionData
$98 左移一位的 SKID 双倍，因为 `PlayerFacingDir(1) != Player_MovingDir(0)`），本作只施加 152。
而本作 `Player_MovingDir` 在那一刻已是 1 —— 因为 **ROM 开局有一帧 `PlayerEntrance`**
（RAM 实测：pipe 脚本 f=0 `GameEngineSubroutine=7`、f=1 的 `FrictionAdderLow=0` 说明
`X_Physics` 根本没跑），本作 `World` 构造即 `SUB_PLAYER_CTRL`（`World.java:330`），
第 1 帧就跑完整 step，`getPlayerAnimSpeed` 走 ProcSkid 把 `movingDir` 从 0 置成 1。

**第二层（同日第二轮）：开局入场帧 + `movingDir` 初值，两者必须一起改**

第一层修完后首分叉从帧 81 前移到帧 9，形态是「本作 x 恒少 1px」。用
`.tmp/probe_start.py`（原版，nes-py 读 `$86`/`$705`/`$57`/`$45`/`$33`/`$0e`）与
`.tmp/StartXsubProbe.java`（本作同列）逐帧对照，得到：

| 帧 | 原版 xsub / speed / movingDir / ges | 本作（修前）xsub / speed / movingDir |
| --- | --- | --- |
| 0 | 0 / 0 / 0 / **7** | 0 / 0 / 1 |
| 1 | 0 / 0 / 0 / 8 | **152** / 0 / 1 |
| 2 | 0 / 0 / 0 / 8 | 48 / 1 / 1 |
| 3 | **48** / 1 / 1 / 8 | 200 / 1 / 1 |
| 4 | 200 / 1 / 1 / 8 | 96 / 2 / 1 |

两处偏差同源：关卡第一帧原版跑的是 `GameEngineSubroutine=$07`（`PlayerEntrance`，
asm:5494），走到 `PlayerRdy` 只做「子程序置 $08、朝向置 1、清三个控制位」，**那一帧不跑玩家物理**；
于是 `Player_MovingDir`（BSS，asm:280，全反汇编只在 asm:5605/6218 写）还停在初值 **0**。
到第一次真正跑 `X_Physics` 时 `PlayerFacingDir(1) != Player_MovingDir(0)`，
asm:6186-6188 的 `asl/rol` 把摩擦档翻倍成 `$0130`(304)，所以原版首帧增量是 304 而不是 152。

修法两条，缺一不可：
1. `World.gameEngineSubroutine` 初值 `SUB_PLAYER_ENTRANCE`（`src/model/World.java:344`）；
2. `Player.movingDir` 初值改回 **0**（`src/model/Player.java:112`）。

为什么不能只改一条：只加入场帧 → 首帧不动了，但第二帧是单倍 152（原版 304），
`right` 脚本从帧 8 起恒落后 1px；只改 `movingDir` → 首帧就吃到双倍，比原版**早**一帧，
`right` 同样分叉（实测 `SelfTest` 的相机制动断言报 `expected=194 actual=195`）。
两条一起改后 `right` 3000 帧重新回到 1632 帧 0 分叉。

入场帧的代价是「构造后首帧不可控」，14 处自测因此失败（金币拾取、全关金币、HUD 金币满百、
计时器门控、踩敌宽容判定、侧向撞击、屏幕外冻结等）。这些用例测的不是入场时序，
统一在构造后调 `World.skipEntranceFrame()`（包内可见，只把子程序置回 `$08`）跳过那一帧；
真游戏流程不调它。

| 验收 | 命令 | 结果 |
| --- | --- | --- |
| 全量自测 | `./run.sh --test` | 1710 / 25 / 549 / 294，失败 **0** |
| 右跑无回归 | `./run.sh --oracle 3000 right` | 1632 帧 0 分叉 |
| pipe 收敛 | `./run.sh --oracle 900 pipe` | 773 → **221** 帧分叉，首分叉从帧 9 后移到 **680** |
| jumpright 段2 | `./run.sh --oracle 1500 jumpright` | 98 帧分叉（第 2 段，首帧 1397） |
| stomp | `./run.sh --oracle 460 stomp` | 23 帧分叉（首帧 195） |

`pipe` 剩余首分叉在帧 680（原版 `917,112` / 本作 `916,113`），落在进管过场段，是下一层的议题。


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
| 吸引力演示期间按键 | `GameMenuRoutine`（`asm:972-988`）在**演示进行中**（`DemoTimer == 0`）只认两个键，且**两者都是退回标题**：`Start` 经 asm:976-977 → `ChkContinue`，而 `ChkContinue` 开头就是 `ldy DemoTimer / beq ResetTitle`（asm:1035-1036），所以演示中按 Start 是回标题**而非开局**（`ChkContinue` 里 asm:1037-1040 的 `A+Start` 续关分支同样被 asm:1036 提前拦掉）；`Select` 经 asm:981-982 → `SelectBLogic`，开头也是 `lda DemoTimer / beq ResetTitle`（asm:994-995）。其余键落到 asm:988 `jmp RunDemo` 继续跑游戏引擎——因为 `DemoEngine` 每帧把脚本位直写 `SavedJoypad1Bits`（asm:1105-1106）盖掉玩家输入，玩家按键对演示画面**毫无影响**，只能等 1119 帧（≈18.6 秒）脚本播完。 | 演示中除 `Enter`（= Start，**直接开局**）、`Tab`（= Select，回标题，与原版一致）之外，**按任意键一律退回标题画面**。任意键判定用 `keyPresses` 计数快照：`startDemo()` 记下开演那一刻的值，`stepDemo()` 见其变化即 `resetTitle()`。按下沿由 `heldKeys` 集合过滤，故 OS 的自动重复不算新按键、同一个键松手后还能再次生效。 | `MarioGame.startDemo()` / `stepDemo()` / `setKey()`，字段 `keyPresses`、`demoKeyPressBaseline`、`heldKeys` |
| 续关回到「关卡」而非「世界首关」 | `ChkContinue` 读走 `ContinueWorld` 后调 `GoContinue`，而 `GoContinue` 只做两件事：`WorldNumber = ContinueWorld`、`AreaNumber = 0`（asm:1057-1060）——原版**不存关卡号**，续关一律回到那个世界的第 1 关；`ContinueWorld` 本身也只在 Game Over 那一刻写（asm:2982-2983）。 | 存档额外记 Game Over 那一刻的关卡号，续关直接开在 `world-stage`。理由：本作换世界要连打 3 个 -1/-2/-3 才到第 4 关，只存世界号等于把玩家踢回一整段已经打过的内容，而关卡号是同一时刻已知的数据，多存一个字段不增加任何落盘次数。**落盘时机仍与原版一致**：只有 Game Over 写 `world`+`stage`，中途关窗不更新续关点（否则续关退化成随时存档）。这是可用性取舍，不是移植错误——**复核时不要按原版把它「修回去」**。 | `model/SaveData.continueStage` / `withContinuePoint`、`MarioGame.restartGame(int,int)`、Game Over 分支 `withContinuePoint(world.level.world(), world.level.stage())` |

**为什么放宽到任意键**：本作是桌面窗口，标题画面在无人操作时会自动循环播放演示，一局就是 18.6 秒。原版玩家手里只有手柄的四五个键，按 Start/Select 总能脱身；桌面键盘上玩家按下的第一个键很可能是方向键或字母键，画面继续自顾自跑，只会被当成程序卡死。这是可用性取舍，不是移植错误——**复核时不要按原版把它「修回去」**。

**验证**：`UiSelfTest.titleAttractDemo()` 新增 14 条断言（渲染层 535 → 549）。
变异测试 4 项全部捕获：去掉任意键判定 → 2 红；开演时不打基线 → 1 红
（自动开演那一帧被「触发开演的那次按键」立刻退出，形成退→挂→退死循环）；
不过滤自动重复 → 1 红（按住不放时下一帧误退）；松手不清 `heldKeys` → 1 红
（同一个键第二次按下失效）。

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

