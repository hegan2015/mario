# SMB1 物理参考（来自公开反汇编）

**来源**：`tools/ref/smbdis.asm`，即 doppelganger 的 *SMBDIS.ASM - A COMPREHENSIVE SUPER MARIO BROS. DISASSEMBLY*。
取自公开仓库 `github.com/abnuo/smbdis-dasm`，16352 行，带逐行注释。

**性质说明**：这是技术社区对 ROM 的逆向分析文档，属公开知识。
本文件记录的是**该反汇编中的事实**，行号可逐条复核。

> **它不能替代 ROM 验证**。反汇编给出"代码写了什么"，但要证明"我的实现与之逐帧一致"，
> 仍需用 ROM 跑模拟器抓 RAM 快照做差分测试（见 `04-detailed-design.md` §9）。
> 反汇编把"数值从哪来"这件事解决了；"是否真的一致"仍要靠差分测试证明。

---

## 1. 水平移动：速度与位置各用一个字节

`MoveObjectHorizontally`（`smbdis.asm:7542`；玩家走 `MovePlayerHorizontally` `:7539`）：

```
$01 = (X_Speed & $0F) << 4          ; 低半字节移到高位
$00 = X_Speed >> 4，>=8 时再 or $F0  ; 符号扩展成二补字节
X_MoveForce += $01；进位记作 c
X_Position  += $00 + c
PageLoc     += ($00 为负 ? $FF : $00) + 进位
```

水平位置与速度是 **4.4 定点**（1 像素 = 16 单位），与本项目 `Fixed.java` 的 1/16 精度一致。

### 易错点：`X_MoveForce` 有两个不同地址，不能合并

| 符号 | 地址 | 用途 |
| --- | --- | --- |
| `Player_X_MoveForce` | `$0705`（`asm:387`） | 摩擦/加速度累加器，只参与 16 位「速度:亚分数」加减 |
| `SprObject_X_MoveForce` | `$0400`（`asm:353`，对象槽 0 = 玩家） | 位置亚像素进位累加器 |

反汇编把 `$0705` 注释成 "dummy variable"（`:6221`），那是没认出来，并不表示可以忽略。
用算术即可判定必须分开：

- **分开** → `MaxRightXSpdData[1]` = 24/16 = **1.5 像素/帧**（走），`[0]` = 40/16 = **2.5 像素/帧**（跑），与公认值吻合。
- **合并** → 摩擦值 152 每帧同时落进位置亚像素，满速行走变成约 **2.09 像素/帧**，明显错误。

依据已落到 `Player.java` 的 `xMoveForce` / `xSubPixel` 两个字段与自测第 2、3 条。

## 2. 最大速度表与加速度表

| 表 | 值（hex） | 解读 | 位置 |
| --- | --- | --- | --- |
| `MaxLeftXSpdData` | `d8, e8, f0` | **有符号** −40, −24, −16 | `:6027` |
| `MaxRightXSpdData` | `28, 18, 10, 0c` | 有符号 +40, +24, +16, +12 | `:6030` |
| `FrictionData` | `e4, 98, d0` | **无符号** 228, 152, 208 | `:6034` |

两处符号约定**相反**，这是最容易写错的地方：

- 速度表用**有符号比较**（`cmp` + `bmi`/`bpl`，`:6245-6261`）夹上下限。
- `FrictionData` 是**无符号加数**，`High=0` 拼成 16 位后 `ADC`/`SBC`；
  朝向≠运动方向时整 16 位左移一位（`asl FrictionAdderLow` / `rol FrictionAdderHigh`，`:6187-6188`）即翻倍。

**下标有两套，不能混用**：`y` 查速度表，`$00`（temp）查加速度表（`asm:6121-6166`）：

| 情形 | y（速度表） | temp（加速度） | 结果 |
| --- | --- | --- | --- |
| 地面、方向键=运动方向、按 B | 0 | 0 | 40 = 2.5 px/帧，加速 228 |
| 地面、方向键=运动方向、`RunningTimer≠0` | 0 | 0 | 同上 |
| 地面、以上都不满足 | 1 | 1 | 24 = 1.5 px/帧，加速 152 |
| 地面、`runningSpeed≠0` 或 `abs≥$21` | 1 | 2 | 24，减速 208 |
| 水中 | 2 | 1 或 2 | 16 = 1.0 px/帧 |
| 空中、`abs≥$19` | 0 | 0 | 40 |
| 空中、`abs<$19` | 1 | 1 或 2 | 24 |
| `GameEngineSubroutine==$07`（入场） | 右表改用 3 | 不受影响 | 12 |

要点：`ChkRFast` 里 `iny` 与 `inc $00` 各一次，而 `FastXSp` 路径**只 `inc $00`、不再 `iny`**
（`:6149-6166`）。所以「已有跑步动量或已超速」时速度上限停在 1.5 档而加速度/减速度走 208 档 ——
这正是松开 B 之后速度会从 2.5 掉回 1.5 的机制，且掉回过程受 `RunningTimer`（10 帧）延迟。

## 3. 跳跃与重力

| 表 | 值（hex） | 位置 |
| --- | --- | --- |
| `JumpMForceData` | `20, 20, 1e, 28, 28, 0d, 04` | `:6015` |
| `FallMForceData` | `70, 70, 60, 90, 90, 0a, 09` | `:6018` |
| `PlayerYSpdData` | `fc, fc, fc, fb, fb, fe, ff` | `:6021` |
| `InitMForceData` | `00, 00, 00, 00, 00, 80, 00` | `:6024` |

下标 `y` 由起跳瞬间的水平速度决定（`:6096-6108`）：

| 条件 | y |
| --- | --- |
| `XSpeedAbsolute < $09` | 0 |
| `>= $09` | 1 |
| `>= $10` | 2 |
| `>= $19` | 3 |
| `>= $1c` | 4 |
| 游泳 | 5 |
| 游泳 + 漩涡 | 6 |

- `JumpMForceData[y]` → `VerticalForce`（上升重力）
- `FallMForceData[y]` → `VerticalForceDown`（下落重力）
- `PlayerYSpdData[y]` → `Player_Y_Speed`（初速，**负数=上升**）
- `InitMForceData[y]` → `Player_Y_MoveForce`（初速的小数部分；y=5 时为 `$80`）

## 4. 垂直方向：8.8 定点（1/256 像素）

`ImposeGravity`（`:7705`）：

```
YMF_Dummy += Y_MoveForce              ; 小数累加，进位决定像素
Y_Position += Y_Speed + 进位
Y_MoveForce += 重力
Y_Speed    += 上一步的进位
if Y_Speed >= 最大速度: Y_Speed = 最大速度; Y_MoveForce = 0
```

**结论**：垂直是 **8.8 定点**，与水平的 4.4 **不同**。这是 SMB 的真实结构，
不能统一。

**实现落点**（`Player.java`）：位置的真实精度也是 **1/256**，不是 `Fixed` 名义上的 1/16。
原版位置 = 整像素 + `YMF_Dummy`(1/256)。代码里对应：

| 原版 | 代码字段 | 精度 |
| --- | --- | --- |
| `Y_Speed` | `Player.vy` | 整像素/帧（有符号） |
| `Y_MoveForce` | `Player.vyFraction` | 1/256 像素/帧 |
| `YMF_Dummy` | `Player.yDummy` | 1/256 像素（位置余数） |
| `Y_Position` | `Player.y` | 1/16 定点，但**只承载整像素**（亚像素位恒 0） |

`x`/`xSubPixel` 在水平侧是同一套模型，不要以为位置只有 1/16。

**顺序陷阱**：`ImposeGravity` 先用「本帧加速前」的 `Y_Speed` 移动位置，之后才加重力。
两步调换会让上升/下落各差一帧速度，轨迹整体分叉。

**入口初值**：关卡入口把 `VerticalForceDown` 置 `$28`（`:2835-2837`），`Player_State` 置 0（`:2840`）。
少了这个初值，没起跳过、直接走出平台坠落的玩家重力为 0，会悬空不动。

## 5. 其它关键常量

| 量 | 值 | 位置 |
| --- | --- | --- |
| 玩家最大下落速度 | `$04` | `:7595` |
| `JumpSwimTimer`（可变跳跃窗口） | `$20` = 32 帧 | `:6085` |
| `DiffToHaltJump` | `$01` | `:6109` |
| 水中 `VerticalForce`（水面以上） | `$18` | `:5943` |
| 水面门限（`Player_Y_Position` 低位） | `$14`：低于它换 `$18` 重力，且按 A 不再给上升速度 | `:5941`、`:6127` |
| 管道进入 `VerticalForce` | `$28` | `:5956` |
| 跑步计时器 | `$0a` | `:6169` |
| 跑步判定速度阈值 | `$21` | `:6165` |
| 动画计时表 `PlayerAnimTmrData` | `02, 04, 07` | `:6193` |
| 受伤无敌计时 `InjuryTimer` 初值 | `$08`（区间计时器，每 21 帧减 1 → 约 168 帧） | `:11410`（值）、`:11411`（存入 `InjuryTimer`） |
| 受伤时主计时控制 `TimerControl` | `$ff`，减到 `$c8` 收尾（共 55 帧） | `:11420`（置 `$ff`）、`:5749`（`$c8` 收尾） |
| 区间计时器控制重置值 `IntervalTimerControl` | `$14` | `:790`、`:793` |

## 6. 跳跃状态机（`:6065-6139`）

```
按下 A 且上一帧未按下 → ProcJumping
  若 Player_State == 0（在地面）→ InitJS
  若在水中且 JumpSwimTimer != 0 → InitJS
  若在水中且仍在上升 → 不跳（防二段跳）
InitJS:
  JumpSwimTimer = $20
  Y_MoveForce = 0；记录起跳点 JumpOrigin_Y
  Player_State = 1（跳跃）
  按水平速度查 y → 载入四张表
  若在水中且 Y_Position < $14 → Y_Speed = 0（不许游出水面）
```

**可变跳跃高度的真实机制**（`:5923-5936`，`JumpSwimSub`）：

```
若 Y_Speed < 0（仍在上升）且 A 仍按住且上一帧也按住 → 继续用 VerticalForce（JumpMForce）
否则 → 换成 VerticalForceDown（FallMForce）
若 (起跳点Y - 当前Y) < DiffToHaltJump → 也提前转入下落
```

即：**松手即切换成下落重力**，这是"短按跳得矮"的根源。

**水面另有一段，且不被上面短路**（`:5937-5944`）：`ProcSwim` 是 `DumpFall`/`ProcSwim`
两支汇合后的落点，所以选完重力还要再走一遍：

```
若 SwimmingFlag（水关）:
  GetPlayerAnimSpeed          → 泳姿的动画计时
  若 Y_Position < $14 → VerticalForce = $18（水面重力，比下落力 $0a 大）
```

这两处是水下关唯一的上界约束——**地图上方没有瓦片，也没有其它出界判定**。
调试时若发现"水下关一直往上飘"，先查这两条，不要去改水平的屏幕夹紧。

## 7. 瓦片碰撞（`:11903 PlayerBGCollision`、`:12319 ImpedePlayerMove`）

### 7.1 探测点由查表给出，不是碰撞盒

背景碰撞**不用** `BoundBoxCtrlData`（那张表是精灵互撞用的），而是用
`BlockBuffer_X_Adder` / `BlockBuffer_Y_Adder`（`:13031-13042`）两张 28 字节的表。
下标 = `BlockBufferAdderData`（`:13028` `$00,$07,$0e`）+ 组内偏移。

组的选取（`:11930-11945`，**按指令而非注释**）：

| 条件 | 组下标 | adder |
| --- | --- | --- |
| 蹲下 | 2 | `$0e` |
| `PlayerSize != 0`（大） | 2 | `$0e` |
| 小 + 水中 | 1 | `$07` |
| 小 + 非水中 | 0 | `$00` |

组内偏移：

| 探测 | 下标 | 返回坐标 |
| --- | --- | --- |
| 头 | `adder` | 纵向（`:13046` 传 A=0） |
| 脚左 | `adder+1` | 纵向 |
| 脚右 | `adder+2` | 纵向 |
| 侧 ×4 | `adder+3..+6` | 横向（`:13050` 传 A=1） |

**坐标换算**：`BlockBufferCollision`（`:13054`）算出
`行 = ((y + yAdder) & $f0 - $20) >> 4`，即**块缓冲第 0 行 = 屏幕 y=32**，
那 32 像素是状态栏、不属于地块。本作 `TileMap` 因此约定 **row 0 = 世界 y 32**。
折算进玩家坐标就是 `ty = (px(y) + yAdder - 32) >> 4`。

### 7.2 响应

```
脚部（先左后右）命中实心/单向：
    若 px(y) & $0f < 5 → 落地：y 吸附瓦片边界、Y_Speed=0、Y_MoveForce=0、State=0
    否则           → ImpedePlayerMove（推回）
头部命中实心且 Y_Speed < 0 且 (px(y) & $0f) >= 4 且 px(y) >= UpperExtent：
    Y_Speed = $01（停止上升）
侧面命中实心 → ImpedePlayerMove
```

`ImpedePlayerMove`（`:12319`）：把 `X_Speed` 清零，并按运动方向把玩家**推回 1 像素**，
再置 `SideCollisionTimer = $10`。

**先水平后垂直不可换**：否则「贴墙跳」这类边界帧结果会不同（`:11831`）。

### 7.3 待 ROM 实测确认的一处

`PlayerSize` 约定已由 `:5591-5596` 锁定：`!=0` 为大（对应 `BBOX_CTRL_BIG=1`，盒高 32），
`==0` 为小。但**小组（adder `$00`）的探测偏移**——脚在 `Y+$20`、侧壁在 `Y+$08`/`Y+$18`——
与「小 Mario 只有 16 像素高」对不上。表中的字节本身是确定的，
但组与大小的对应关系需用 ROM 实测（观察小 Mario 站在方块边缘的落地行为）才能定论。
实现照表搬，未自行"修正"。

### 7.4 攀爬与藤蔓（`:5508`、`:5667`、`:5880`、`:12150`、`:6706`）

攀爬是**状态机 + 瓦片**两件事拼起来的，缺任何一半都动不了：状态 `Player_State = 3`
只决定「走哪套物理」，能不能上下爬则取决于脚下探点是不是藤的 metatile `$26`。

**抓藤在碰撞例程里，不在状态机里。** `CheckSideMTiles`（`:12150`）先取侧向探点的块内容，
若为 `$26` 且 `Player_Y_Position >= $20`（避开状态栏），就调 `PutPlayerOnVine`：

```
VineCollision: cmp #$26 / bcs PutPlayerOnVine   ;不是藤就走普通挡人分支
PutPlayerOnVine:
  Player_X_Speed = 0
  按 PlayerFacingDir 取 ClimbXPosAdder → 吸附 X（朝右 $f9、朝左 $07）
  Player_State = 3
```

关键点：**`PutPlayerOnVine` 不碰 `Y_Speed`、`Y_MoveForce`、`Player_YMF_Dummy`、
`ClimbSideTimer`**。抓藤只改 X 与状态。所以：

- 抓上藤的那一帧，垂直速度仍是跳上来的那一份，`ClimbingSub` 的亚像素累加不被清零；
- `ClimbSideTimer` 也不清零——爬着的每一帧侧面探点仍命中 `$26`，会反复走 `PutPlayerOnVine`。
  若在那里清 Y 速度或冷却，爬藤就变成「每帧重新吸附」，上爬速度与左右换向冷却全被抹掉。
- 顶部的 `$26` 不参与抓取：`ChkFlagpoleYPosLoop` 之外的 `cmp #$20 / bcs` 只保证
  状态栏区域不抓，**「藤尖」与「藤身」是同一个 metatile**，没有「到头了」的判定。

**上/下与左右换向（`ClimbingSub` `:5880`）**：用 `JoypadOverride`/上行键选档：

| 按键 | `Climb_Y_Speed` | `Climb_Y_MForce` | 结果 |
| --- | --- | --- | --- |
| 上 | `$ff`（−1） | `$20` | 每帧 −1px，每 8 帧被 `$20` 进位抵掉 1px → 实测 8 帧上移 7px |
| 下 | `$01`（+1） | `$ff` | 每帧 +1px，每 256 帧才抵 1px → 8 帧下移 15px（首帧只补小数） |
| 都不按 | `$00` | `$00` | 原地不动（`beq ProcClimb` → y=0 档） |

左右不是「横向移动」，而是**换朝向并沿藤吸附**：`ClimbSideTimer` 冷却 `$18`(24) 帧，
冷却期内按键无效（`ClimbSideTimer != 0` 直接跳走）；只有真的按下左右才走到
`ClimbXPosAdder`（`$0e,$04,$fc,$f2`）那一步，横移一次 14px 并翻转朝向。

**爬行输入过滤**：爬态下 `Player_State == 3` 时 `PlayerPhysicsSub` 提前 `rts`（`:6046`），
水平加速/摩擦/转向整段被跳过——所以爬藤时**不能用普通水平物理**。
这也意味着爬态不会被 `ChkOnScr`/`SetFallS` 降级成下落（`cmp #$03` 那条）。

**藤本身（`VineObjectHandler` `:6706`）**：

```
每 2 帧（FrameCounter bit1）长 1 像素，直到 VineHeightData[idx]（$30 或 $60）
高 >= $20 后，往「藤尖 +$10」那一行写 $26（该格非空则不写）
```

`Setup_Vine`（`:6676`）由 `VineBlock` 在顶砖时调用，**没有「同一块只出一根」的去重**——
原版每次顶 `$56`/`$5b` 都会再种一根。藤的 `$2f` 对象占敌人槽 5（最后一槽），
槽满时 `Setup_Vine` 不执行。

## 8. 摄像机与滚动（`:5379 ScrollHandler`）

已搬入 `Camera.update` / `Camera.scrollAmount`。阈值 `$50`=80px（开始跟随）、
`$70`=112px（全速跟随）；位移 `$01` 原样用、`>= $02` 减 1；向左/静止/顶墙计时器未到期
均不滚；摄像机永不回退。滚动量取自 `Player_X_Scroll`（`:5911`/`:5952`）。

`stepScroll` 在本移植是空操作：`TileMap` 持整关数组，碰撞按世界坐标直接查表，
没有原版 `Block_Buffer_1/2` 的逐列填装；缓冲只影响「哪些列已载入」，不影响物理结果。

## 9. 尚未提取的部分

> 本节原列「敌人行为 / 关卡数据 / CHR 与音频」三项，现已全部落实，逐项交代去向，
> 免得被当成待办重做（2026-12-08 更新）：

| 原列项 | 现状 | 出处 |
| --- | --- | --- |
| 敌人行为（各 `Proc*` 例程） | **已提取**：Goomba/Koopa/Paratroopa/Buzzy、火焰棒 `$1b-$1f`、库巴 `$2d`、Blooper、青鱼、Lakitu/Spiny/HammerBro、疯狂生成器 `$14/$17/$18`、敌人互撞、侧向撞击 | `docs/06` §2 的「敌人行为」「敌人之间碰撞」「火焰棒行为」等行，逐条带 `asm:行号`；对照实现 `src/model/*.java` |
| 关卡数据 | **已提取且已与真实 ROM 对表**：34 area 关卡流 + 34 area 敌人流共 3372 + 1088 字节 | `tools/gen_area_data.py --check` + `tools/check_levels_against_rom.py`（搜进 PRG 逐字节命中） |
| 音频 | **已提取**：20 header + 1349 字节字节池 + 8/8/33 索引表 | `tools/gen_songs.py` |
| CHR 图块 | **位图本体不在反汇编里**（汇编器声明需要 character ROM），但**图块号表已全部提取并接线**：背景 `MetatileGraphics`、玩家 `PlayerGraphicsTable`、敌人 `EnemyGraphicsTable`/`EnemyGfxTableOffsets`、道具 `PowerUpGfxTable`、火球/爆炸 `ExplosionTiles`、碎砖 `$84`/palette `$03`（`BrickChunkGfx`，asm:14163 `DrawBrickChunks`）、两面旗、HUD 字形 `TopStatusBarLine`/`StatusBarData` | 位图由 `./run.sh -Dsmb.chr=xxx.nes` 从用户的 iNES 文件读（`ChrSheet`）；表侧见 `docs/06` §2 与 §3 V1 行 |

**列表内的项都已无遗留**——连原先挂着的「库巴丢锤子」也补完了（2026-12-08）：
`SpawnHammerObj`（asm:6874-6906，d3 + 杂项槽两道门）与 `ProcHammerObj`（asm:6907-6952，
举手 14 帧 `$90→$02`、`SetHSpd` 起跳 −2px/帧、重力 `$10`/最大 4px）落在
`src/model/Hammer.java`，投掷时机在 `Bowser.stepVerticalAndHammer`（`FrameCounter&%11==0`
且竖向计时器归零那一帧，asm:10219-10225）。

仍有一处「同一张表、另一条分支」不接线：`DrawBrickChunks` 在关底例程
（`GameEngineSubroutine == $05`）时改用 tile `$75`/palette `$02` 画塌桥掉块
（asm:14166-14168），本作塌桥目前只逐块移除瓦片、还没有掉块对象，
已在 `BrickChunkGfx` 类注释里登记。
另：`Tuning.ROM_ASSETS_APPROVED` 仍是 `false`、`Tuning.ROM_SHA1` 仍为空，等用户给 ROM 后填。
