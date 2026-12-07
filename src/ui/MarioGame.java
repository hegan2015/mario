package ui;

import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.awt.image.BufferedImage;
import java.util.List;

import javax.swing.JFrame;
import javax.swing.JPanel;
import javax.swing.Timer;

import model.Level;

import model.FrameClock;
import model.Input;
import model.LevelLoader;
import model.Tuning;
import model.World;

/**
 * 桌面入口：窗口 + 定时器 + 补帧 + 渲染（02-architecture.md §3）。
 *
 * <p><b>当前诚实状态：</b>窗口、键盘采样、{@link FrameClock} 补帧、{@link Renderer}
 * 渲染都已接好，{@link World#step} 也按已核准的物理常量真实推进——关卡来自
 * {@link LevelLoader#load(int, int)} 解码的真实 1-1 数据（需求 L-02）。
 *
 * <p>画面构成（不隐瞒）：图块与角色是 {@link TileArt} / {@link SpriteArt} 手绘的点阵，
 * 颜色取自 {@link NesPalette} 的真实调色板，<b>不是</b> ROM 的 CHR 图块——CHR 属于版权数据，
 * 本仓库不打包也不下载。HUD 用的是 {@link BitmapFont} 内置点阵（有真实字形，非色带）。
 * 真实像素只需用户提供自己 dump 的 CHR，无需改代码：
 * {@code ./run.sh -Dsmb.chr=/path/to/self-dumped.chr}（见 docs/01-requirements.md §0 决策 D3，仓库不分发）。
 */
public final class MarioGame extends JPanel {

    private static final long serialVersionUID = 1L;

    /**
     * 窗口必须由本类持有强引用。
     *
     * <p>此前 {@code main} 里只有一个局部变量 {@code f}：lambda 返回后 {@code JFrame}
     * 不再有强引用，一旦 GC 回收 Window 及其实例（peer），窗口就消失，EDT 随之结束，
     * JVM 以 0 退出——表现是「启动后窗口闪一下就没了，日志里没有任何异常」。
     * 静态字段让窗口活到 {@code EXIT_ON_CLOSE} 为止。
     */
    private static JFrame window;

    private final FrameClock clock = new FrameClock();
    private final Renderer renderer;
    private World world;

    /**
     * 背景音乐。按关卡类型自动选曲：地面关 33 段循环，地下/城堡/水下关播各自的区域曲。
     *
     * <p>播放器在独立 daemon 线程里出音；没有声卡时会自动打印一行并停下，不影响游戏。
     */
    private audio.MusicPlayer music;

    /** 已消费到的事件序号，避免同一事件被重复触发配乐。 */
    private int eventCursor;

    /** 最近一条 VictoryMode 文案号（{@code $0c}-{@code $12}），{@code -1} 表示没有。 */
    private volatile int victoryMessageNo = -1;

    /** 键盘采样结果，由 UI 线程写、逻辑线程读。 */
    private volatile boolean left, right, up, down, run, jump;

    /**
     * 「确认」键（回车），对应原版 Start 键：Game Over 后重开、游戏中暂停/取消暂停。
     * 不参与物理。
     */
    private volatile boolean confirm;

    /** 上一次定时器回调的时间戳（纳秒）。 */
    private long lastTickNanos = System.nanoTime();

    /** 上一帧是否按着「确认键」（Game Over 后重开用，取按下沿避免连发）。 */
    private boolean prevConfirm;

    /**
     * 暂停标志（需求 S-07），对应原版 {@code GamePauseStatus} 的 bit0。
     *
     * <p>置位时 {@link #tick} 不再推进 World——原版是主循环跳过
     * {@code OperModeExecutionTree}（asm:840-843），且连计时器递减那一段也一起跳过
     * （asm:783-785），所以暂停时敌人、地形动画、倒计时全部停住。
     */
    private boolean paused;

    /** 暂停去抖计数，对应原版 {@code GamePauseTimer}（asm:861-872）。 */
    private int pauseTimer;

    /**
     * asm:871 {@code lda #$2b}：按下暂停键后 43 帧内不再响应。
     *
     * <p>没有这一条，按住 Start 不放会每帧翻一次暂停状态。
     */
    private static final int PAUSE_DEBOUNCE = 0x2b;

    /** 若逻辑曾抛出未核准异常，记下消息，用于在画面上显示。 */
    private volatile String blockedReason;

    /**
     * 显示放大倍数。
     *
     * <p><b>为什么要放大</b>：游戏逻辑分辨率固定为 NES 原生的 256×240（需求 P-02），
     * 直接按原尺寸开窗，在 Retina 屏上只占 128×120 个逻辑点，小得看不清。
     * 放大只发生在显示层：{@link Renderer} 仍然渲染 256×240，逻辑坐标、像素单位、
     * 碰撞检测都不受影响——这是「按原分辨率模拟、按整数倍显示」的标准做法。
     */
    private final int scale = pickScale();

    /** 256×240 的离屏画面：先按原生分辨率画满，再整体放大，保证像素边缘锐利。 */
    private final BufferedImage canvas =
            new BufferedImage(Renderer.SCREEN_W, Renderer.SCREEN_H, BufferedImage.TYPE_INT_ARGB);

    /**
     * 取放大倍数：优先 {@code -Dmario.scale=N}，否则按屏幕可用高度自动选整数倍。
     *
     * <p>无头环境（{@code UiSelfTest} 会构造本类）拿不到屏幕尺寸，回退到 3——
     * 自测只调用 {@code advanceWorld}，不依赖这个值。
     */
    private static int pickScale() {
        String prop = System.getProperty("mario.scale");
        if (prop != null) {
            try {
                int s = Integer.parseInt(prop.trim());
                if (s >= 1 && s <= 8) {
                    return s;
                }
            } catch (NumberFormatException ignored) {
                // 落到自动探测
            }
        }
        try {
            java.awt.Rectangle usable = java.awt.GraphicsEnvironment
                    .getLocalGraphicsEnvironment().getMaximumWindowBounds();
            int byH = usable.height / Renderer.SCREEN_H;
            int byW = usable.width / Renderer.SCREEN_W;
            return Math.max(1, Math.min(4, Math.min(byW, byH)));
        } catch (Exception e) {
            return 3;                      // 无头：给个合法值即可
        }
    }

    public MarioGame() {
        this(resolveChrSheet());
    }

    /**
     * 用指定的图块表建游戏。
     *
     * @param chr 已加载的真实 CHR，或 {@link ChrSheet#placeholder} 的手绘占位表
     */
    public MarioGame(ChrSheet chr) {
        setPreferredSize(new Dimension(Renderer.SCREEN_W * scale, Renderer.SCREEN_H * scale));
        setFocusable(true);
        this.renderer = new Renderer(chr);
        this.world = new World(LevelLoader.load(1, 1));
        this.music = audio.MusicPlayer.forSong(areaSongOf(world.level));
        installKeyBindings();
    }

    /**
     * 按关卡背景选 BGM，对照 {@code asm:15896-15900} 的 AreaMusicOffsets 分流。
     *
     * <p>地面关走 33 段循环的那一套，其余三种各一首区域曲。之前只有地面关 BGM，
     * 所以地下关、城堡关、水下关全在放地面音乐。
     */
    static audio.MusicPlayer.Song areaSongOf(Level level) {
        return switch (level.background()) {
            case UNDERGROUND -> audio.MusicPlayer.Song.AREA_UNDERGROUND;
            case CASTLE -> audio.MusicPlayer.Song.AREA_CASTLE;
            case UNDERWATER -> audio.MusicPlayer.Song.AREA_WATER;
            default -> audio.MusicPlayer.Song.AREA_GROUND;
        };
    }

    /**
     * 决定用真实 CHR 还是手绘占位表。
     *
     * <p>只读用户自己指定的路径（{@code -Dsmb.chr=<路径>}），仓库不含任何版权像素。
     * 读不到或读失败就退回手绘并<b>打印原因</b>——不静默降级，否则用户会以为
     * 已经用上了真图块。
     *
     * <p><b>背景表偏移必须在真实图块上启用</b>：SMB1 的 PPU 控制字是
     * {@code %00010000}（asm:678-679），背景 pattern table = $1000、精灵 = $0000，
     * 而 {@link MetatileGraphics} 与状态栏文案里的 tile 号都是相对背景表的。
     * 8KB 完整转储（512 块）要 +256；若只有 4KB（单表 dump）说明用户 dump 的
     * 就是背景表本身，不能再加偏移。
     */
    private static ChrSheet resolveChrSheet() {
        String path = System.getProperty("smb.chr");
        if (path == null || path.trim().isEmpty()) {
            System.out.println("[CHR] 未指定 -Dsmb.chr，使用手绘占位图块（非原版像素）");
            return ChrSheet.placeholder(256);
        }
        try {
            ChrSheet chr = ChrSheet.fromFile(java.nio.file.Paths.get(path.trim()));
            if (chr.tileCount() >= ChrSheet.BG_TILE_BASE_FULL) {
                chr.withBgTileBase(ChrSheet.BG_TILE_BASE_FULL);
                System.out.println("[CHR] 已加载自有 dump：" + chr.tileCount()
                        + " 个图块，背景表基址 +" + chr.bgTileBase());
            } else {
                System.out.println("[CHR] 已加载自有 dump：" + chr.tileCount()
                        + " 个图块，不足两张 pattern table，按单表（背景表本身）使用，不偏移");
            }
            return chr;
        } catch (Exception e) {
            System.out.println("[CHR] 读取失败，退回手绘占位图块：" + e.getMessage());
            return ChrSheet.placeholder(256);
        }
    }

    private void installKeyBindings() {
        addKeyListener(new KeyAdapter() {
            @Override
            public void keyPressed(KeyEvent e) { setKey(e.getKeyCode(), true); }

            @Override
            public void keyReleased(KeyEvent e) { setKey(e.getKeyCode(), false); }
        });
    }

    /**
     * 按键状态注入。包内可见是为了让 {@link UiSelfTest} 能模拟「按键 → tick → 重开」
     * 的完整链路；只放宽可见性，不改行为。
     */
    void setKey(int code, boolean pressed) {
        switch (code) {
            case KeyEvent.VK_LEFT -> left = pressed;
            case KeyEvent.VK_RIGHT -> right = pressed;
            // 上方向键同时算跳跃：原版跳跃是 A 键、上键只用于进水管，但玩家到这里
            // 会下意识按上，之前按上不跳 → 撞到水管就以为「走不了了」。两键并存。
            case KeyEvent.VK_UP -> {
                up = pressed;
                jump = pressed;
            }
            case KeyEvent.VK_DOWN -> down = pressed;
            case KeyEvent.VK_SHIFT -> run = pressed;
            // Z 或空格为跳跃
            case KeyEvent.VK_Z, KeyEvent.VK_SPACE -> jump = pressed;
            // 回车 = 原版 Start 键：Game Over 后重开（asm:2978），游戏中暂停/取消暂停
            // （asm:865-879 读的就是 Start_Button）
            case KeyEvent.VK_ENTER -> confirm = pressed;
            default -> { }
        }
    }

    /** 启动定时器。逻辑步长由 {@link FrameClock} 保证恒为 1/60。 */
    public void start() {
        // 16ms 定时器 = 约 60Hz；即便实际频率偏差，FrameClock 也会把逻辑步长拉回 1/60
        music.start();
        new Timer(16, e -> tick()).start();
    }

    /** 停止背景音乐（窗口关闭时调用，否则 daemon 线程会在退出前继续占着声卡）。 */
    public void stopMusic() {
        music.stop();
    }

    /** 当前局面（包内可见，供 UiSelfTest 验证重开是否真的换了实例）。 */
    World currentWorld() {
        return world;
    }

    /** 当前音乐播放器（包内可见，供 UiSelfTest 核对死亡后有没有换回区域曲）。 */
    audio.MusicPlayer music() {
        return music;
    }

    /**
     * Game Over 后从头重开一局。
     *
     * <p>对应 asm:2985 {@code TerminateGame} → 回标题画面那一步（本移植没有标题画面，
     * 直接重进 World 1-1）。重建 World 而不是就地复位，是因为 World 里还有敌人队列、
     * 瓦片改动、事件历史等一堆状态，逐字段复位容易漏；换新对象最省事也最难写错。
     *
     * <p>三处必须一起重置，否则会串台：
     * <ul>
     *   <li>{@code eventCursor} 归零——新 World 的事件表是空的，游标留着会指向越界下标；</li>
     *   <li>{@code victoryMessageNo} 清掉——上一局的通关文案不该带到新一局；</li>
     *   <li>换曲并重启音乐线程——旧曲目的位置不能沿用到新关。</li>
     * </ul>
     */
    void restartGame() {
        // asm:1042-1043：开局把 Hidden1UpFlag 置位（连同屏幕外的那个），
        // 所以 1-1 有那个「顶出 1-up」的隐藏块；它一旦落下就被清零，不会带到 1-2。
        world = new World(LevelLoader.load(1, 1, true), true);
        eventCursor = 0;
        victoryMessageNo = -1;
        clock.reset();
        music.stop();
        music = audio.MusicPlayer.forSong(areaSongOf(world.level));
        music.start();
        repaint();
    }

    /**
     * 过关后加载下一关，{@link World#nextWorld}/{@link World#nextStage} 由
     * {@code World#stepNextArea} 算好（asm:5852 {@code RdyNextA}）。
     *
     * <p><b>为什么在这里做而不是在 World 里</b>：World 刻意不做自我重建
     * （见 {@code stepNextArea} 注释），换关要连带处理事件游标、配乐线程这些
     * 只有 UI 层才有的东西。
     *
     * <p>三样状态必须跨关继承，否则玩家会发现「过关反而变穷」：命数、分数、金币。
     * 第四样是<b>形态</b>：原版过关不会把火球/大马里奥打回小马里奥，
     * 新关卡的玩家对象默认是 {@link Player.Form#SMALL}，不显式继承就会「过关变小」。
     * 另外两样是隐藏 1-up 的输入：标志 {@link World#hidden1UpFlag} 与累计金币
     * {@link World#coinTallyFor1Ups}（asm:5861 判据），漏了它们「金币达标才给 1-up」
     * 就永远不成立。其余（敌人队列、瓦片改动、事件历史）都属于上一关，换新对象自然清掉。
     *
     * <p>不处理 {@code gameComplete}（打通 8 世界）：那条路径的 next 指回本关，
     * 切了会原地重开同一关。通关画面由 {@code tick} 停住，见那里的注释。
     */
    void loadNextArea() {
        World prev = world;
        // 隐藏 1-up 标志：asm:4173-4177 的块是「一次性」的，值必须从上一关带过来，
        // 否则「通关进 -4 时金币达标」置的那个标志到不了下一世界的 -1。
        boolean pendingHidden1Up = prev.hidden1UpFlag;
        World next = new World(
                LevelLoader.load(prev.nextWorld, prev.nextStage, pendingHidden1Up),
                pendingHidden1Up);
        adoptCarriedState(prev, next);
        installArea(next);
    }

    /**
     * 管道进入触发的换区（奖励区、横管出口、竖管下行），照 asm:5709-5717 {@code ChgAreaMode}。
     *
     * <p>与 {@link #loadNextArea} 的区别只在「目标怎么算」：过关是 {@code AreaNumber+1}
     * 的固定推进，换区则是按 {@code AreaPointer} 取区、并按 {@code AltEntranceControl}
     * 决定玩家在哪一屏、以什么姿态出现（asm:2851-2860 / asm:2669-2673）。
     *
     * <p>奖励区之所以不需要任何特判，是因为「从哪来回哪去」由奖励区自己敌人流里的
     * 行 $0e 写进 {@code AreaPointer}/{@code EntrancePage}（asm:8022-8040）——
     * 这里拿到的就是原版那一刻的同一组值。
     */
    void loadChangedArea(World.AreaChange change) {
        World prev = world;
        boolean pendingHidden1Up = change.hidden1UpFlag;
        World next = new World(
                LevelLoader.loadByPointer(change.world - 1, change.areaPointer,
                        change.stage, pendingHidden1Up),
                pendingHidden1Up, change.altEntranceControl, change.entrancePage);
        adoptCarriedState(prev, next);
        installArea(next);
    }

    /**
     * 三样必须跨区继承的状态：命数、分数、金币，外加形态、隐藏 1-up 的累计金币。
     * 见 {@link #loadNextArea} 注释里的逐条理由。
     */
    private void adoptCarriedState(World prev, World next) {
        next.lives = prev.lives;
        next.score = prev.score;
        next.coins = prev.coins;
        // 隐藏 1-up 的累计金币（原版 CoinTallyFor1Ups，$0748）跨关不清零，
        // 它是 asm:5861 判据的输入。
        next.coinTallyFor1Ups = prev.coinTallyFor1Ups;
        // 形态跨关继承：原版过关演出不降级，火球马里奥进下一关仍是火球马里奥。
        // 新 World 的玩家对象默认 SMALL（见 Player#reset 一族的初始化），必须显式带上。
        next.player.form = prev.player.form;
    }

    /** 换上新的 World，并把随关卡走的 UI 侧状态（事件游标、配乐、帧钟）重置。 */
    private void installArea(World next) {
        world = next;
        eventCursor = 0;
        victoryMessageNo = -1;
        clock.reset();
        music.stop();
        music = audio.MusicPlayer.forSong(areaSongOf(world.level));
        music.start();
    }

    /** 一帧推进。包内可见供 {@link UiSelfTest} 驱动「按键 → tick → 重开」链路。 */
    void tick() {
        long now = System.nanoTime();
        long elapsed = now - lastTickNanos;
        lastTickNanos = now;
        tickWithElapsed(elapsed);
    }

    /**
     * {@link #tick} 的主体，流逝时间由参数给出。
     *
     * <p>单独拆出来是为了自测：{@code tick()} 的帧数来自真实时钟，测试里连续调用
     * 往往一步都推不动；显式给纳秒才能稳定地验「暂停时世界真的停住」。
     */
    void tickWithElapsed(long elapsed) {
        // Game Over 之后 World 自己停住（见 World#step），这里只等一次回车再重开。
        // gameComplete（打通 8 世界）不算——那条路径停在通关画面上，不重开。
        if (world.gameOver && !world.gameComplete) {
            if (confirm && !prevConfirm) {
                restartGame();
            }
            prevConfirm = confirm;
            repaint();
            return;
        }

        // 暂停：原版 PauseRoutine（asm:852-883）每帧在游戏逻辑之前跑，
        // 置位后本帧起就不再执行 OperModeExecutionTree（asm:840-843）。
        // 这里同样在推进 World 之前返回，并且丢掉已累积的时间片：原版没有补帧，
        // 停住就是停住；不清累加器的话，取消暂停的瞬间会一次性补跑一大段。
        stepPause(confirm && !prevConfirm);
        prevConfirm = confirm;
        if (paused) {
            clock.reset();
            repaint();
            return;
        }


        int steps = clock.advance(elapsed);
        Input in = new Input(left, right, up, down, run, jump);
        advanceWorld(world, steps, in);
        playPendingEvents();
        // 过关（旗杆/斧头演出全部走完）→ 自动进下一关。gameComplete 是打通 8 世界，
        // 停在通关画面上不切，理由见 loadNextArea 注释。
        if (world.pendingAreaChange != null) {
            loadChangedArea(world.pendingAreaChange);
        } else if (world.areaComplete && !world.gameComplete) {
            loadNextArea();
        }
        repaint();
    }

    /**
     * 暂停状态机，对照 asm:852-883 {@code PauseRoutine}。
     *
     * <p>两个不能省的细节：
     * <ul>
     *   <li><b>去抖</b>：按下 Start 后 {@code GamePauseTimer=$2b}（43 帧），
     *       这段时间内再按无效（asm:861-864）；</li>
     *   <li><b>按下沿</b>：原版靠 {@code GamePauseStatus} 的 d7 位记住「这一下已处理过」，
     *       d7 只在 Start 松开时清（asm:880-881），效果等价于按下沿触发。</li>
     * </ul>
     *
     * @param edge 本帧是否为 Start 键的按下沿
     */
    void stepPause(boolean edge) {
        if (pauseTimer > 0) {
            pauseTimer--;
            return;
        }
        if (!edge) {
            return;
        }
        pauseTimer = PAUSE_DEBOUNCE;
        paused = !paused;
        // asm:875-876：进/出暂停都排一发暂停提示音，音高与长度取自 asm:15073-15088。
        music.sfx().stop();             // asm:15066-15070 先清空其余音效缓冲
        music.sfx().play("pause");
        music.setPaused(paused);
    }

    /** 是否暂停（自测用）。 */
    boolean paused() {
        return paused;
    }

    /**
     * 把 World 本帧产生的声音事件翻成配乐/音效。
     *
     * <p>只消费新增事件（{@link #eventCursor} 之后的），否则同一个 "die" 会在
     * 死亡动画的每一帧重放一遍。事件是 {@code World.events} 里追加的，永不清理，
     * 所以游标必须是单调递增的绝对下标——不能用「清空列表」那种做法，
     * 那会连带丢掉自测依赖的事件历史。
     */
    void playPendingEvents() {
        List<World.Event> evs = world.events;
        while (eventCursor < evs.size()) {
            World.Event e = evs.get(eventCursor++);
            if (e.type == World.Event.Type.SOUND) {
                applySound(e.detail);
            } else if (e.type == World.Event.Type.HUD
                    && e.detail.startsWith(HUD_VICTORY_PREFIX)) {
                victoryMessageNo = Integer.parseInt(
                        e.detail.substring(HUD_VICTORY_PREFIX.length()));
            }
        }
    }

    /** World 用这个前缀上报 VictoryMode 文案号，见 {@code World#stepVictoryMessages}。 */
    private static final String HUD_VICTORY_PREFIX = "victoryMessage=";

    /** 声音事件 → 配乐/音效。曲子走 {@code music.play}，短音效走 {@code music.sfx()}。 */
    private void applySound(String detail) {
        switch (detail) {
            case "die" -> music.play(audio.MusicPlayer.Song.DIE);
            case "gameover" -> music.play(audio.MusicPlayer.Song.GAME_OVER);
            // 复活后把区域 BGM 换回来：死亡曲只播一次，不接这一条就永久静音。
            case "respawn" -> music.play(areaSongOf(world.level));
            case "levelComplete", "gameComplete" ->
                    music.play(audio.MusicPlayer.Song.LEVEL_COMPLETE);
            case "timeup" -> music.play(audio.MusicPlayer.Song.TIME_UP);
            case "starpower" -> music.play(audio.MusicPlayer.Song.AREA_STAR);
            // asm:5340-5346：星无敌快结束（计时到 $04）时 GetAreaMusic 重取区域曲。
            // 不接这一条，星曲会一直压在区域 BGM 上（区域曲已改成循环，见 MusicPlayer）。
            case "starmusicend" -> music.play(areaSongOf(world.level));
            case "victory" -> music.play(audio.MusicPlayer.Song.VICTORY);
            // asm:1139-1140 EndOfCastleMusic：斧头塌桥后进 VictoryMode 时播的曲子。
            case "winCastle" -> music.play(audio.MusicPlayer.Song.WIN_CASTLE);
            // asm:10087 SetM2 的静音：停曲不停线程，后面的 WIN_CASTLE 还能接着播。
            case "silence" -> music.silence();
            // 其余都是短音效（金币、踩敌、碎砖、1-up…）：交给 Sfx 占用它本该占的那条
            // 通道，配乐在别的通道照常走——这正是原版 Sfx_* 塞 SoundQueue 的语义。
            // 1-up 也走这里：asm:1302/7098 是 Sfx_ExtraLife 占方波2，不是换曲，BGM 不中断。
            default -> music.sfx().play(detail);
        }
    }

    /**
     * 推进 {@code steps} 帧；若逻辑因未核准数值抛异常，记录原因并停止本批推进。
     *
     * <p>包级可见以便自测：这条容错分支是「异常不被吞掉、也不伪造运行」的关键，
     * 若它悄悄失效，程序会看似在跑而实际什么都没算。
     *
     * @return 实际成功推进的帧数
     */
    int advanceWorld(World w, int steps, Input in) {
        int done = 0;
        for (int i = 0; i < steps; i++) {
            try {
                w.step(in);
                done++;
            } catch (IllegalStateException | UnsupportedOperationException ex) {
                // 未核准数值：停止推进并记录原因，不吞掉、不伪造
                blockedReason = ex.getMessage();
                clock.reset();
                break;
            }
        }
        return done;
    }

    /** 供自测读取当前阻塞原因。 */
    String blockedReason() {
        return blockedReason;
    }

    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);

        // 先在 256×240 的离屏画布上按原生分辨率画完整一帧（含覆盖文字），
        // 再整体整数倍放大——这样文字和像素画同样锐利，不会出现「字很小、画面很大」。
        Graphics2D bg = canvas.createGraphics();
        try {
            bg.drawImage(renderer.render(world, victoryMessageNo), 0, 0, null);
            String reason = blockedReason;
            if (reason == null && !Tuning.PHYSICS_READY) {
                // 世界从未成功推进过：说明数值未核准
                reason = "Tuning 数值未从 ROM 核准，物理逻辑未启用（需求 R7.3）";
            }
            if (reason != null) {
                bg.setColor(java.awt.Color.BLACK);
                bg.fillRect(0, 100, Renderer.SCREEN_W, 40);
                bg.setColor(java.awt.Color.WHITE);
                bg.drawString("P0 骨架 · 逻辑未启用", 8, 118);
                bg.drawString("原因：数值待 ROM 核准", 8, 134);
            }
        } finally {
            bg.dispose();
        }

        Graphics2D g2 = (Graphics2D) g.create();
        try {
            // 最近邻放大：像素风必须保持硬边，双线性会把图块糊成色块
            g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION,
                    RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
            g2.drawImage(canvas, 0, 0, getWidth(), getHeight(), null);
        } finally {
            g2.dispose();
        }
    }

    public static void main(String[] args) {
        javax.swing.SwingUtilities.invokeLater(() -> {
            window = new JFrame("SMB · ←→移动  Z/空格/↑跳跃  Shift跑  回车暂停  音乐:地面关");
            JFrame f = window;
            MarioGame game = new MarioGame();
            f.setContentPane(game);
            f.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
            f.addWindowListener(new java.awt.event.WindowAdapter() {
                @Override
                public void windowClosing(java.awt.event.WindowEvent e) {
                    game.stopMusic();
                }
            });
            f.pack();
            f.setResizable(false);
            f.setLocationRelativeTo(null);
            f.setVisible(true);
            game.requestFocusInWindow();
            game.start();
        });
    }
}
