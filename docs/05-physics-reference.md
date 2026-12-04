# SMB1 物理参考（来自公开反汇编）

**来源**：`tools/ref/smbdis.asm`，即 doppelganger 的 *SMBDIS.ASM - A COMPREHENSIVE SUPER MARIO BROS. DISASSEMBLY*。
取自公开仓库 `github.com/abnuo/smbdis-dasm`，16352 行，带逐行注释。

**性质说明**：这是技术社区对 ROM 的逆向分析文档，属公开知识。
本文件记录的是**该反汇编中的事实**，行号可逐条复核。

> **它不能替代 ROM 验证**。反汇编给出"代码写了什么"，但要证明"我的实现与之逐帧一致"，
> 仍需用 ROM 跑模拟器抓 RAM 快照做差分测试（见 `04-detailed-design.md` §9）。
> 反汇编把"数值从哪来"这件事解决了；"是否真的一致"仍要靠差分测试证明。

---

## 1. 水平速度：4.4 定点（1/16 像素）

`MoveObjectHorizontally`（`smbdis.asm:7542`）把 `X_Speed` 拆成高/低半字节：

```
低半字节 ×16 → 累加进 X_MoveForce（亚像素累加器）
高半字节     → 符号扩展后加进 X_Position
```

**结论**：水平位置与速度是 **4.4 定点**，即 1 像素 = 16 单位。
这与本项目 `Fixed.java` 的 1/16 精度**完全一致**，无需换算。

## 2. 最大速度表

| 表 | 值（hex） | 值（有符号十进制） | 位置 |
| --- | --- | --- | --- |
| `MaxLeftXSpdData` | `d8, e8, f0` | −40, −24, −16 | `:6027` |
| `MaxRightXSpdData` | `28, 18, 10, 0c` | +40, +24, +16, +12 | `:6030` |
| `FrictionData` | `e4, 98, d0` | −28, −104, −48 | `:6034` |

下标含义由 `PlayerPhysicsSub`（`:6140-6180`）决定：

- `y` = 0：地面行走（`Player_State == 0` 且非水中）
- `y` = 1：跑步（B 键按住 / `RunningTimer` 非零 / 速度 ≥ $21）
- `y` = 2：空中且 `XSpeedAbsolute < $19`
- `y` = 3：空中且 `XSpeedAbsolute >= $19`；也是管道进入用的 `$0c`
- `FrictionData` 的 `y`（`:6179-6180`）用的是**另一个变量** `$00`，取值 0/1/2

> 注意：`MaxLeft` 与 `MaxRight` 用同一个 `y`，但下标 3 只在
> `GameEngineSubroutine == $07`（管道进入）时使用（`:6173-6178`）。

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
不能统一。`Fixed` 的 1/16 精度够用于水平，垂直需要 1/256。

## 5. 其它关键常量

| 量 | 值 | 位置 |
| --- | --- | --- |
| 玩家最大下落速度 | `$04` | `:7595` |
| `JumpSwimTimer`（可变跳跃窗口） | `$20` = 32 帧 | `:6085` |
| `DiffToHaltJump` | `$01` | `:6109` |
| 水中 `VerticalForce`（水面以上） | `$18` | `:5943` |
| 管道进入 `VerticalForce` | `$28` | `:5956` |
| 跑步计时器 | `$0a` | `:6169` |
| 跑步判定速度阈值 | `$21` | `:6165` |
| 动画计时表 `PlayerAnimTmrData` | `02, 04, 07` | `:6193` |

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
```

**可变跳跃高度的真实机制**（`:5923-5936`，`JumpSwimSub`）：

```
若 Y_Speed < 0（仍在上升）且 A 仍按住且上一帧也按住 → 继续用 VerticalForce（JumpMForce）
否则 → 换成 VerticalForceDown（FallMForce）
若 (起跳点Y - 当前Y) < DiffToHaltJump → 也提前转入下落
```

即：**松手即切换成下落重力**，这是"短按跳得矮"的根源。

## 7. 尚未提取的部分

以下仍需继续从 `smbdis.asm` 提取，未在上面列出：

- 瓦片碰撞（`PlayerBGCollision` `:11903`、`ImpedePlayerMove` `:12319`）
- 摄像机/滚动（`Player_X_Scroll`、页面锁定）
- 敌人行为（各 `Proc*` 例程）
- 关卡数据（不在本反汇编内，需另外的对象表格式文档）
- CHR 图块与音频（本反汇编明确声明需要"character rom data"，不含图块）
