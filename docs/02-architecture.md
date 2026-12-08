# 超级马里奥兄弟 · 架构文档

本文讲「谁负责什么」以及依赖方向。具体算法下沉到 `04-detailed-design.md`，
所有数值的唯一出处是 `src/model/Tuning.java`（本文不复制成第二份可调参数）。

---

## 1. 设计总原则

### 1.1 确定性优先

帧级复刻要求「同一串输入 → 逐帧相同的状态」。由此推出三条硬约束：

1. **逻辑与渲染彻底解耦**：逻辑固定 60 Hz 推进，渲染可任意帧率。
2. **逻辑层无随机**：原版的「随机」来自 RAM 计数器，本作以同构方式复刻（见 §5），
   绝不使用 `java.util.Random`（不可跨平台保证序列）。
3. **逻辑层不依赖 AWT/Swing**，保证可在无头环境做差分测试。

### 1.2 定点运算

全部位置/速度/加速度用 `int`，**1 像素 = 16 亚像素**。
理由见需求 §2.2：浮点累积误差在原理上无法满足逐帧一致。

### 1.3 照抄结构，不照抄代码

原版是 6502 汇编状态机。本作**照抄其状态划分与控制流结构**，
但不逐条翻译指令——目标是行为一致，不是指令级等价。

---

## 2. 分层与依赖方向

```
        ┌──────────────────────────────────────┐
        │                ui                     │
        │  Renderer / MarioGame / ChrSheet     │
        └───────────┬──────────────▲───────────┘
          只读查询  │              │  Input（值对象）
                    ▼              │
        ┌──────────────────────────────────────┐
        │              model                    │
        │  World / Player / Camera / TileMap   │
        │  Level / Enemy 各型 / Tuning          │
        └───────────┬──────────────▲───────────┘
          事件队列  │              │  提取产物（JSON）
                    ▼              │
        ┌──────────────────────────────────────┐
        │              audio                    │
        │  APU 复刻 / 音序器                    │
        └──────────────────────────────────────┘

        assets/  ◀── tools/（ROM 反解析，离线，不入运行时）
```

**依赖规则（由自测强制）：**

| 规则 | 检查方式 |
| --- | --- |
| `model` 不得 import `java.awt` / `javax.swing` | 自测遍历源文件断言 |
| `ui` 不得反向写 `model` 实体 | 代码审查 + 只暴露查询方法 |
| `model` 不直接调用音频设备 | 只发事件，`ui` 每帧消费 |
| `tools` 只在离线运行，不参与编译进 `out/` | `run.sh` 构建范围排除 |

---

## 3. 帧循环

```
ui 定时器（16ms） ──▶ 累加器补帧 ──▶ 逻辑 step(1/60) × N ──▶ 渲染 1 次
```

**关键点：逻辑步长恒为 1/60，与显示器刷新率无关。**
120 Hz 显示器上每渲染帧的逻辑步数可能为 0，60 Hz 下为 1 —— 但**逻辑轨迹完全相同**。

单帧 `World.step()` 的处理顺序（顺序即语义，不可随意调整）：

```
1. 读输入（Input 为不可变值对象）
2. 玩家状态机推进（物理积分 → 碰撞解算 → 状态转移）
3. 摄像机跟随与锁屏
4. 瓦片地图滚动（按摄像机边界裁切）
5. 敌人逐只推进（各自计时器）
6. 敌人碰撞判定 —— 注意：隔帧生效（需求 R3.2）
7. 道具/特效推进
8. 实体间碰撞（玩家×敌人、玩家×道具、火球×敌人）
9. 事件入队（音效、计分、HUD 变更）
10. 帧计数 +1
```

> **为什么顺序不能改**：原版中「先移动再判定」与「先判定再移动」在某些边界帧结果不同。
> 差分测试会暴露这类偏差，届时以原版为准调整。

---

## 4. 核心类型

### 4.1 `Fixed` —— 定点数

```java
/** 1 像素 = 16 亚像素。位置、速度、加速度全部用 int 承载。 */
public final class Fixed {
    public static final int PIXEL = 16;      // 一个像素 16 个亚像素
    public static final int HALF  = 8;       // 半像素
    public static int pixel(int fixed)  { return fixed >> 4; }
    public static int subpixel(int fixed) { return fixed & 0xF; }
}
```

**不做成对象**：原版就是裸整数运算，包装成类会引入额外语义（不可变？可空？），
且无法避免装箱开销。直接用 `int` + 静态工具方法，与汇编语义最近。

### 4.2 位置与速度的表示

| 概念 | 类型 | 说明 |
| --- | --- | --- |
| x, y | `int`（定点） | 世界坐标，单位 1/16 像素 |
| vx, vy | `int`（定点/帧） | 每帧增量 |
| 加速度 | `int`（定点/帧²） | 查表，常数放 `Tuning` |

### 4.3 玩家状态机

**两级状态**，与原版结构对应：

```
形态 (Form):    SMALL | BIG | FIRE
物理 (Phys):    GROUND | JUMP | FALL | SKID | CROUCH | CLIMB | SWIM
生命 (Life):    ALIVE | DYING | TRANSFORMING | INVULNERABLE
```

> 形态与物理**正交**：大 Mario 也能跳、小 Mario 也能滑行。
> 把三者合成一个 enum 是常见错误，会导致状态数爆炸（3×7×4=84 种）。

### 4.4 敌人

**每种敌人独立类，各自独立计时器**（需求 R3.1）：

```
enemy/Goomba.java      enemy/Koopa.java     enemy/Shell.java
enemy/Piranha.java     enemy/BulletBill.java enemy/HammerBro.java
enemy/Lakitu.java      enemy/Spiny.java     enemy/Buzzy.java
enemy/CheepCheep.java  enemy/Blooper.java    enemy/Bowser.java
```

不抽公共基类的原因：原版各敌人行为差异极大（有的受重力、有的不受，
有的能踩、有的不能，有的计时器独立），强行抽象会让公共基类充满
「这个字段只对某几种有效」的开关，反而更难对齐原版。

**共用的只有数据结构**（位置、速度、存活标志），用接口或简单字段承载。

### 4.5 摄像机

原版摄像机行为不是简单的「跟随玩家」：

- 只允许向右滚动（常规关）
- 8 种不同的**锁屏**规则，各关不同
- 某些关卡（地下、城堡）行为特殊

```
Camera {
    leftBound;          // 当前左边界（像素）
    scrollLockType;     // 锁屏类型枚举
    void update(Player p, TileMap map, int frame);
}
```

### 4.6 瓦片地图

```
TileMap {
    // 内存中只保留「当前屏 + 前后各一屏」，不加载整关
    // 原版就是这么做的：只有 2~3 屏的瓦片缓冲
    int[] tiles;        // 瓦片索引
    boolean[] collision; // 碰撞属性（实心/可穿/单向/可破坏）
}
```

**要求**：缓冲大小与原版一致，否则敌人/道具在缓冲外被裁掉的行为会对不上。

---

## 5. 确定性随机

原版的「伪随机」来自 RAM 中的计数器（如帧计数、玩家位置等派生），
**不是** LCG。因此：

**本作不得使用 `java.util.Random` 或任何自带 PRNG。**
必须找到原版随机值的来源，用同构方式复刻（例如读取某帧计数器按位组合）。

> **已核准**：原版随机源是 RAM 中的 8 字节 LFSR `PseudoRandomBitReg = $07a7`
> （asm:259），NMI 每帧整体右移一位、移入位取 `bytes[0].d1 XOR bytes[1].d1`
> （asm:803-816），种子 `$a5` 写在 `bytes[0]`（asm:694-702）。本作照此实现在
> `World.pseudoRandom`（`src/model/World.java:678` 起），取用方式是「按索引读某个字节的
> 某几位」（如 `Podoboo` 用 `and #%00001111`，asm:9195）。
> 下文「随机相关代码不得实现」的旧约束已解除。

**为什么自写 LCG 也不行**（与 cannon-bee 不同）：cannon-bee 是原创游戏，
随机只要「看起来随机」即可；本项目要求逐帧一致，PRNG 序列必须与原版**完全相同**，
否则敌人行为在第 N 帧就分叉。

---

## 6. 资源管线（ROM 提取）

```
                ┌─────────────┐
   ROM (.nes) ──▶│ tools/      │──▶ assets/chr/*.png    （图块）
                │  反解析器    │──▶ assets/levels/*.json（关卡）
                │  (Python)   │──▶ assets/audio/*.json （音乐/音效）
                └─────────────┘──▶ tools/rom.sha1      （校验和）
                       │
                       ▼  离线产物，入库
                ┌─────────────┐
                │ 运行时       │  只读 assets/，绝不读 ROM
                └─────────────┘
```

**为什么离线提取**：运行时读 ROM 会让程序变成「ROM 加载器」，
既不便调试也无法脱离 ROM 测试。提取产物入库后，运行时不依赖 ROM。

**版权边界（必须知道）**：
- `tools/rom/` 与 `.nes` 文件 → `.gitignore`，**绝不入库**
- 提取产物（图块/关卡/音乐）→ 属任天堂版权物，仓库**只能自用，不得公开分发**

---

## 7. 测试体系

| 层 | 工具 | 覆盖 |
| --- | --- | --- |
| 单元 | `model.SelfTest` | 定点运算、状态机转移、碰撞解算 |
| 集成 | `model.SelfTest` | 1-1 通关、敌人行为、计分 |
| 渲染 | `ui.UiSelfTest`（无头） | 版面、图块映射、HUD |
| **差分** | `probe/DiffRunner` | **逐帧 RAM 比对（核心验收）** |
| 探针 | `probe/*` | 单项度量（跳跃高度曲线、滚动边界等） |

**差分测试是唯一能证明「完全一致」的手段**（需求 R2.1~R2.3）。

---

## 8. 目录结构

```
mario/
├── run.sh                  # --test / --probe / --trace / --clean
├── .gitignore              # 排除 tools/rom/ 与 ROM 文件
├── docs/                   # 本文档体系
├── src/
│   ├── model/              # 纯逻辑（无 AWT）
│   │   ├── Fixed.java
│   │   ├── Tuning.java     # 全部数值 + ROM 出处注释
│   │   ├── World.java
│   │   ├── Player.java
│   │   ├── Camera.java
│   │   ├── TileMap.java
│   │   ├── Level.java
│   │   ├── enemy/          # 每种敌人独立类
│   │   └── SelfTest.java
│   ├── ui/                 # 渲染与窗口
│   │   ├── Renderer.java
│   │   ├── ChrSheet.java
│   │   ├── SpriteArt.java       # 玩家点阵（图块号 → 8×8）
│   │   ├── EnemyArt.java        # 敌人点阵（Goomba/Koopa）
│   │   ├── ItemArt.java         # 道具点阵（蘑菇/火之花/星星/1UP）
│   │   ├── MarioGame.java
│   │   └── UiSelfTest.java
│   └── audio/              # APU 复刻
├── probe/                  # 差分与度量
├── tools/                  # ROM 反解析（Python，离线）
│   └── rom/                # ROM 放这里（gitignore）
└── assets/                 # 提取产物（版权物，勿公开分发）
    ├── chr/
    ├── levels/
    └── audio/
```

---

## 9. 与既有项目的关系

沿用 `cannon-bee` / `tetris` 已验证的工程实践：

| 实践 | 来源 | 本项目是否沿用 |
| --- | --- | --- |
| 固定步长 1/60 + 累加器 | cannon-bee | ✅ 沿用 |
| `model` 无 AWT 依赖（自测强制） | cannon-bee | ✅ 沿用 |
| `Tuning.java` 单一数值出处 | cannon-bee | ✅ 沿用 |
| `SelfTest` + `probe/` 验收 | cannon-bee | ✅ 沿用并强化为差分测试 |
| 自写 LCG PRNG | cannon-bee | ❌ **不沿用**（见 §5） |
| 浮点物理 | cannon-bee | ❌ **不沿用**（见 §1.2） |

---

## 10. 当前阻塞

**无 ROM → 以下无法开始**（详见需求 §7）：

- 图块提取、关卡解析、音乐提取
- 物理常量核准
- 差分测试基线

**可先做**：P0 骨架（定点数、帧循环、`Tuning` 结构、`run.sh`、自测框架）。
