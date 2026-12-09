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

    /**
     * 开场过渡黑屏的状态机；{@code null} 表示没有过渡、关卡正常在跑。
     *
     * <p>非空期间 {@link #tickWithElapsed} 不推进 {@link World}——
     * 原版这一阶段 {@code OperMode_Task} 还是 1，{@code GameCoreRoutine}（asm:5302）不被调用。
     */
    private model.IntermediateScreen intermediate;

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
     * 标题画面模式（原版 {@code OperMode = 0}）。
     *
     * <p>只有 {@link #main} 打开的窗口从标题画面起步；无头自测与回归走的构造器
     * 直接进关卡（见 {@link #MarioGame(ChrSheet, boolean)}），这样既保留既有断言的
     * 「构造完就能 tick 出结果」，又让真机启动与原版一致。
     */
    private boolean onTitle;

    /** 标题画面静态版面（从 CHR 解出，无 ROM 时是内置占位版面）。 */
    private TitleScreen titleLayout;

    /** 标题菜单状态机（原版 {@code GameMenuRoutine}）。 */
    private final model.TitleMenu menu = new model.TitleMenu();

    /**
     * 吸引力演示的状态机（原版 {@code DemoEngine}），{@code null} = 当前不在演示中。
     *
     * <p>非 {@code null} 时 {@link #stepTitleScreen} 走演示分支：每帧从脚本取按键位喂给
     * 真实 World，播完（或玩家中断）再回标题。
     */
    private model.DemoEngine demo;

    /** Select 键（切单人/双人），对应原版 {@code Select_Button}。 */
    private volatile boolean select;

    /**
     * 累计「新按下」的次数，供演示期间「按任意键退出」使用。
     *
     * <p>只在按下沿（该键此前未被记为按下）递增，松手不增、按住不放也不增，
     * 因此等价于「玩家一共做了几次有效按键动作」。用计数快照而不是时间戳比较：
     * 不依赖 {@code System.nanoTime()} 的分辨率，也不会因为「开演前刚按过键」
     * 在自动开演的那一帧被误判成退出（那会形成退→挂→退的死循环）。
     */
    private volatile int keyPresses;

    /** 本帧被记为按下过的键，用于从 {@code keyPressed} 的自动重复里滤出按下沿。 */
    private final java.util.Set<Integer> heldKeys =
            java.util.concurrent.ConcurrentHashMap.newKeySet();

    /** 演示开演那一刻的 {@link #keyPresses} 快照；不相等即说明开演后有按键。 */
    private int demoKeyPressBaseline;

    /** 上一帧是否按着 Select（取按下沿）。 */
    private boolean prevSelect;

    /** 最高分（原版 {@code TopScoreDisplay}）。启动时从存档读入，见 {@link #save}。 */
    private int topScore;

    /**
     * 存档内容（原版 {@code ContinueWorld} + {@code TopScoreDisplay}）。
     *
     * <p>写盘时机只有两处：Game Over（原版 asm:2982-2983 把 {@code WorldNumber} 写进
     * {@code ContinueWorld}）和最高分刷新时。每帧写文件既没必要又会把磁盘刷坏。
     */
    private model.SaveData save = model.SaveData.fresh();

    /** 存档文件路径（{@code -Dsmb.save} 可覆盖，见 {@link model.SaveStore}）。 */
    private java.nio.file.Path savePath = model.SaveStore.defaultPath();

    /**
     * 暂停标志（需求 S-07），对应原版 {@code GamePauseStatus} 的 bit0。
     *
     * <p>置位时 {@link #tick} 不再推进 World——原版是主循环跳过
     * {@code OperModeExecutionTree}（asm:840-843），且连计时器递减那一段也一起跳过
     * （asm:783-785），所以暂停时敌人、地形动画、倒计时全部停住。
     */
    private boolean paused;

    /** Game Over 的 ContinueWorld 是否已经写过盘（每局只写一次，见 {@link #tickWithElapsed}）。 */
    private boolean gameOverSaved;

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
        this(chr, false);
    }

    /**
     * 用指定的图块表建游戏，并决定是否从标题画面起步。
     *
     * <p>{@code withTitle=false} 时构造完就是可玩局面，{@link #tick} 立刻推进 World——
     * 无头自测与回归脚本都依赖这一点，所以默认值取 false；真机启动走 {@link #main}，
     * 那里显式传 true，与原版「上电先进标题画面，按 Start 才开局」一致。
     *
     * @param chr       图块表
     * @param withTitle true = 先进标题画面（原版 {@code OperMode=0}）
     */
    public MarioGame(ChrSheet chr, boolean withTitle) {
        setPreferredSize(new Dimension(Renderer.SCREEN_W * scale, Renderer.SCREEN_H * scale));
        setFocusable(true);
        // 必须关掉焦点遍历键，否则真机上按 Tab 完全没有反应。
        //
        // JPanel 的默认 FORWARD_TRAVERSAL_KEYS 就是 {pressed TAB, ctrl pressed TAB}，
        // KeyboardFocusManager 在把事件交给组件之前会先拿它去切焦点并吞掉该事件，
        // 于是下面 setKey 里的 VK_TAB 分支永远收不到按键——
        // 而本类只有这一个可聚焦组件，Tab 的「切焦点」用途本来就不存在。
        //
        // 这条坑在无头自测里看不见：UiSelfTest 是直接调 setKey(VK_TAB, true) 注入的，
        // 绕过了 AWT 分发链路。故 titleModeGate 里补了一条
        // 「Tab 未被焦点遍历键吞掉」的断言守住入口条件。
        setFocusTraversalKeysEnabled(false);
        this.renderer = new Renderer(chr);
        this.world = new World(LevelLoader.load(1, 1));
        this.music = audio.MusicPlayer.forSong(areaSongOf(world.level));
        this.onTitle = withTitle;
        // 上电读存档：最高分与可续世界号都不该因为「关掉窗口」而丢。
        // 读不到（首次启动、文件坏了、目录只读）一律当作没有存档，见 SaveStore 的降级策略。
        this.save = model.SaveStore.load(savePath);
        this.topScore = save.topScore;
        if (withTitle) {
            // 版面取自 ROM 自身（asm:645 $1ec0 起的脚本）；无 CHR 时是内置占位版面。
            this.titleLayout = TitleScreen.of(chr);
        }
        installKeyBindings();
    }

    /** 当前存档内容（包内可见，供自测核对落盘结果）。 */
    model.SaveData save() {
        return save;
    }

    /** 改存档路径（包内可见，供自测重定向到临时文件）。 */
    void savePath(java.nio.file.Path path) {
        this.savePath = path;
        this.save = model.SaveStore.load(path);
        this.topScore = save.topScore;
    }

    /**
     * 把当前存档写盘（Game Over 时调用）。
     *
     * <p>为什么集中在 Game Over：原版就是在那一步写 {@code ContinueWorld}
     * （asm:2982-2983），而且一局里 `WorldNumber` 只有在开局/换关时才变，
     * 逐帧写盘纯属浪费并会让磁盘反复落盘。
     */
    void persistSave() {
        save = save.withTopScore(topScore);
        model.SaveStore.save(savePath, save);
    }

    /**
     * 关窗时的收尾（停曲 + 落盘）。
     *
     * <p>原先 {@code persistSave()} 唯一的调用点在 Game Over 分支里，于是
     * 「打到一半直接关窗」最高分从不落盘——{@code topScore} 虽然每帧都在取大
     * （见 {@link #advanceWorld} 之后那段），但没人把它写出去。原版靠上电清内存
     * 天然不存最高分，本作是文件存档，没有硬件理由让玩家白打（见 SaveData 类注释）。
     *
     * <p><b>刻意不做的事</b>：不在这里更新续关点（world+stage）。原版 {@code ContinueWorld}
     * 只在 Game Over 那一刻写（asm:2982-2983），中途关窗照样不能续到打到的那一关；
     * 若这里也写，续关就退化成「随时存档」，与原版取舍相反。
     * 注意 {@code persistSave} 只取大 topScore、不碰续关点，正是为此。
     *
     * <p>{@code EXIT_ON_CLOSE} 在本监听器分发完之后才真正退出，所以写得完；
     * 且 {@code persistSave} 对 topScore 取 Math.max，重复调用幂等。
     */
    void onWindowClosing() {
        stopMusic();
        persistSave();
    }

    /** 是否停在标题画面上（包内可见，供自测核对开局前后的模式切换）。 */
    boolean onTitle() {
        return onTitle;
    }

    /** 标题菜单状态（包内可见，供自测核对人数切换与计时器）。 */
    model.TitleMenu menu() {
        return menu;
    }

    /** 当前的吸引力演示状态机，{@code null} 表示不在演示中（包内可见，供自测）。 */
    model.DemoEngine demo() {
        return demo;
    }

    /**
     * 屏幕上的那一帧（256×240 离屏画布，包内可见，供自测做像素断言）。
     *
     * <p>内容是最近一次 {@link #paintComponent} 的结果，返回的是<b>内部画布本身</b>：
     * 要留存对比请自行拷贝，下一帧会被覆盖。
     */
    java.awt.image.BufferedImage frame() {
        return canvas;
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
        // 先记「新按下」的时刻，再分发。放在这里而不是 KeyListener 里，是为了让
        // UiSelfTest 的注入与真机的分发走<b>同一条</b>链路——Tab 那次漏测就是因为
        // 断言只覆盖了注入侧，没覆盖真机才有的行为。
        // 用键集合判沿（而非 e.isAutoRepeat()）：各 JVM 对自动重复的报法不一致，
        // 自己记状态既过滤了重复，又不会把「一直按着没松」当成连按。
        if (pressed) {
            if (heldKeys.add(code)) {
                keyPresses++;
            }
        } else {
            heldKeys.remove(code);
        }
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
            // 回车 = 原版 Start 键：标题画面开局（asm:1035 ChkContinue）、
            // Game Over 后重开（asm:2978）、游戏中暂停/取消暂停（asm:865-879）
            case KeyEvent.VK_ENTER -> confirm = pressed;
            // Tab = 原版 Select 键：标题画面切换单人/双人（asm:1002-1007）
            case KeyEvent.VK_TAB -> select = pressed;
            default -> { }
        }
    }

    /** 启动定时器。逻辑步长由 {@link FrameClock} 保证恒为 1/60。 */
    public void start() {
        // 16ms 定时器 = 约 60Hz；即便实际频率偏差，FrameClock 也会把逻辑步长拉回 1/60
        if (!onTitle) {
            // 原版标题画面是静音的（音乐队列在开局后的 InitializeArea 才排曲，asm:2703），
            // 所以停在标题画面时不能先起 BGM，否则菜单一出来就有地面关配乐。
            music.start();
        }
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
     * Game Over 后从头重开一局（也是标题画面按 Start 之后那条路径）。
     *
     * <p>对应 asm:2985 {@code TerminateGame} → 回标题画面那一步；本移植在标题画面
     * 按 Start 时直接重进 World 1-1（见 {@link #stepTitleScreen}）。重建 World
     * 而不是就地复位，是因为 World 里还有敌人队列、瓦片改动、事件历史等一堆状态，
     * 逐字段复位容易漏；换新对象最省事也最难写错。
     *
     * <p>三处必须一起重置，否则会串台：
     * <ul>
     *   <li>{@code eventCursor} 归零——新 World 的事件表是空的，游标留着会指向越界下标；</li>
     *   <li>{@code victoryMessageNo} 清掉——上一局的通关文案不该带到新一局；</li>
     *   <li>换曲并重启音乐线程——旧曲目的位置不能沿用到新关。</li>
     * </ul>
     */
    void restartGame() {
        restartGame(1);
    }

    /**
     * 从指定世界的第一关开一局：普通开局传 1，秘技续关传存档里的世界号。
     *
     * <p>这是 {@link #restartGame(int, int)} 的关卡号为 1 的特例。
     */
    void restartGame(int startWorld) {
        restartGame(startWorld, 1);
    }

    /**
     * 从指定世界的指定关卡开一局：普通开局是 1-1，秘技续关是存档里的 world-stage。
     *
     * <p>续关只改起始关，分数/金币/命数一律重来：原版 {@code GoContinue} 后紧跟
     * {@code InitScores}（asm:1053-1055），命数由 {@code InitializeGame} 重新给 3 条
     * （asm:2723）。换新 World 天然满足这一点，不必额外清。
     *
     * <p>关卡号是<b>本作偏离</b>：原版 {@code GoContinue} 把 {@code AreaNumber} 清 0
     * （asm:1057-1060），只续到那个世界的第一关。这里续到 Game Over 那一刻的关卡，
     * 理由见 {@link model.SaveData} 类注释。
     */
    void restartGame(int startWorld, int startStage) {
        int w = Math.max(1, Math.min(model.SaveData.MAX_WORLD, startWorld));
        int s = Math.max(1, Math.min(model.SaveData.MAX_STAGE, startStage));
        // asm:1042-1043：开局把 Hidden1UpFlag 置位（连同屏幕外的那个），
        // 所以 1-1 有那个「顶出 1-up」的隐藏块；它一旦落下就被清零，不会带到 1-2。
        // 走 installArea 而不是自己再拼一遍：开局和换区都要过同一套「挂过渡黑屏 + 排曲」，
        // 两处各写一份必然漏掉其中一处（原版开局也确实会放 WORLD 1-1 黑屏）。
        installArea(new World(LevelLoader.load(w, s, true), true));
        gameOverSaved = false;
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
        // BGM 不在换区时起：原版区域曲是 SecondaryGameSetup（asm:2743，即
        // OperMode_Task = 2）才 jsr GetAreaMusic 排进队列的，而它排在 ScreenRoutines
        // 之后——也就是 WORLD x-y 黑屏<b>走完之后</b>才响。这里同样推迟到
        // endIntermediate()，所以黑屏期间是静音的。
        if (model.IntermediateScreen.shouldShow(next)) {
            intermediate = new model.IntermediateScreen(
                    next.level.world(), next.level.stage(), next.lives);
        } else {
            intermediate = null;
            startAreaMusic();
        }
    }

    /** 起当前区域曲。黑屏结束与不该放黑屏的换区都走这里，保证只有一处排曲。 */
    private void startAreaMusic() {
        music.stop();
        music = audio.MusicPlayer.forSong(areaSongOf(world.level));
        music.start();
    }

    /**
     * 过渡黑屏走完：清掉状态机、排区域曲，从下一帧起关卡才真正开始跑。
     *
     * <p>对应原版 {@code ScreenRoutineTask} 走到第 14 项 {@code WriteTopScore}
     * （asm:1629）里的 {@code IncModeTask_B}（asm:1632）：{@code inc OperMode_Task}
     * 把模式推进到 {@code SecondaryGameSetup}，那一步才排曲。
     */
    private void endIntermediate() {
        intermediate = null;
        startAreaMusic();
    }

    /** 当前是否停在开场过渡黑屏上（包内可见，供自测断言）。 */
    model.IntermediateScreen intermediate() {
        return intermediate;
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
        if (onTitle) {
            int steps = clock.advance(elapsed);
            for (int i = 0; i < steps && onTitle; i++) {
                stepTitleScreen();
            }
            repaint();
            return;
        }

        // Game Over 之后 World 自己停住（见 World#step），这里只等一次回车再重开。
        // gameComplete（打通 8 世界）不算——那条路径停在通关画面上，不重开。
        if (world.gameOver && !world.gameComplete) {
            // asm:2982-2983：Game Over 时把 WorldNumber 写进 ContinueWorld，供标题画面
            // A+Start 续关。只在掉进这一刻写一次，别每帧刷盘。
            if (!gameOverSaved) {
                gameOverSaved = true;
                // 最高分在这里也取一次大：死的那一刻拿到的分（含 Game Over 前最后一击）
                // 走不到下面 advanceWorld 之后的比大分支。
                if (world.score > topScore) {
                    topScore = world.score;
                }
                save = save.withContinuePoint(world.level.world(), world.level.stage())
                        .withTopScore(topScore);
                persistSave();
            }
            if (confirm && !prevConfirm) {
                // 原版 asm:2985 TerminateGame 是回标题画面，不是就地重开。
                // 本作此前直接 restartGame() 硬编码 1-1，后果是「Game Over 后想续关」
                // 必须先退出进程再重开——标题画面是唯一读存档的入口（构造器 :245、
                // savePath() :262），而那次读取的机会已在启动时用掉了。
                // 改成回标题，续关就能在同一进程里连着做：
                // 死掉 → 上面已落盘 → 回标题 → 提示出现 → A+Start 续关。
                resetTitle();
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

        // 开场过渡黑屏（原版 OperMode_Task = 1 的 ScreenRoutines，asm:5296）。
        // 这一串跑完之前 GameCoreRoutine（asm:5302）根本不执行，所以在这里把整个
        // 游戏逻辑挡在门外：玩家不动、敌人不刷、计时器不走，与「黑屏期间关卡是冻住的」一致。
        // 按键在这一阶段也不消费——原版没有「跳过黑屏」的按键。
        if (intermediate != null) {
            for (int i = 0; i < steps && intermediate != null; i++) {
                if (intermediate.step()) {
                    endIntermediate();
                }
            }
            repaint();
            return;
        }

        Input in = new Input(left, right, up, down, run, jump);
        advanceWorld(world, steps, in);
        // 原版每帧比较 ScoreAndCoinDisplay 与 TopScoreDisplay 并取大（GameCoreRoutine）。
        // 这里只比不写盘：盘上的最高分在 Game Over 时一并落盘。
        if (world.score > topScore) {
            topScore = world.score;
        }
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
     * 标题画面的一帧，对照 asm:958-1060 {@code TitleScreenMode → GameMenuRoutine}。
     *
     * <p>三条路径，与原版 GameMenuRoutine 的分支一一对应：
     * <ol>
     *   <li>{@code DemoTimer} 未到期：把 Start/Select 的按下沿交给 {@link model.TitleMenu}，
     *       该开局就切模式并重开一局；</li>
     *   <li>已到期：开演吸引力演示（asm:987-991 {@code jsr DemoEngine / jmp RunDemo}），
     *       之后每帧都由演示脚本驱动真实 World；</li>
     *   <li>按 Start/Select 且计时器已到期：重放标题画面（{@link model.TitleMenu.Action#RESET_TITLE}）。</li>
     * </ol>
     */
    void stepTitleScreen() {
        boolean startEdge = confirm && !prevConfirm;
        boolean selectEdge = select && !prevSelect;
        prevConfirm = confirm;
        prevSelect = select;

        if (demo != null) {
            stepDemo(startEdge, selectEdge);
            return;
        }

        model.TitleMenu.Action action = menu.step(startEdge, selectEdge, jump);
        if (action == model.TitleMenu.Action.CONTINUE_GAME) {
            onTitle = false;
            // 原版 GoContinue：WorldNumber = ContinueWorld、AreaNumber = 0（asm:1057-1060）。
            // 本作把 AreaNumber 换成存档里的关卡号（偏离，理由见 model.SaveData 类注释）。
            // 存档里没有可续进度时退回普通开局（ContinueWorld==0 → InitPlay）：
            // fresh 的 continueStage 是 1，所以这里不必分叉，直接带上即可。
            restartGame(save.hasContinue() ? save.continueWorld : 1, save.continueStage);
            return;
        }
        if (action == model.TitleMenu.Action.START_GAME) {
            onTitle = false;        // 原版 inc OperMode（asm:1046）
            restartGame();          // 原版 OperMode=1、OperMode_Task=0，从 1-1 开始
            return;
        }
        if (action == model.TitleMenu.Action.RESET_TITLE) {
            resetTitle();           // 原版 ResetTitle + 下一帧 InitializeGame（asm:1029-1034）
            return;
        }
        if (menu.demoExpired()) {
            startDemo();            // asm:986-991：计时器归零，演示开演
        }
    }

    /**
     * 开演吸引力演示（原版 asm:986-991）。
     *
     * <p>演示用的是<b>真关卡 + 真物理</b>：新开一个 1-1 的 World，之后每帧由
     * {@link model.DemoEngine} 吐出按键位串喂给它。为什么每轮都新建 World 而不是复用：
     * 原版演示前后的内存是被 {@code InitializeGame} 整段清掉的（asm:2651-2653），
     * 演示里踩过的敌人、顶过的砖不该带到下一轮，更不该带到玩家真正开局的那一局。
     *
     * <p>静音是原版行为，不是漏实现：{@code GetAreaMusic} 一进门就判
     * {@code lda OperMode / beq ExitGetM}（asm:2794-2796），标题模式下不排曲。
     */
    void startDemo() {
        demo = new model.DemoEngine();
        // 开演那一刻的按键快照：此后只要计数变了，就说明玩家在演示里按了键。
        // 必须在建演示之前取，且不能在构造后再被别处刷新，否则自动开演那一帧会
        // 把「触发开演的那次按键」也算成退出信号。
        demoKeyPressBaseline = keyPresses;
        world = new World(LevelLoader.load(1, 1));
        eventCursor = 0;
        victoryMessageNo = -1;
        clock.reset();
        music.stop();
        // 与原版同帧开演：GameMenuRoutine 那一帧就是 jsr DemoEngine + jsr GameCoreRoutine。
        stepDemoFrame();
    }

    /**
     * 演示中的一帧：先看有没有被玩家打断，再让脚本驱动 World 推进一帧。
     *
     * <p><b>偏离登记</b>（两处，均以 {@code GameMenuRoutine} asm:972-988 为准）：
     * <ol>
     *   <li><b>任意键可退出</b>：原版演示期间只 {@code Start}（{@code ChkContinue}
     *       见 {@code DemoTimer == 0} → asm:1035-1036 {@code beq ResetTitle}）与
     *       {@code Select}（{@code SelectBLogic} → asm:994-995 {@code beq ResetTitle}）
     *       能把演示打断回标题，其余键落到 asm:988 {@code jmp RunDemo} 继续跑。
     *       本作把范围放宽到<b>任意键</b>：桌面窗口里玩家按下第一个键（方向键、
     *       字母键）若毫无反应，只会以为程序卡死。</li>
     *   <li><b>Enter 在演示中直接开局</b>：原版 {@code Start} 在演示中走的是上面
     *       那条 {@code ResetTitle}（回标题），{@code ChkContinue} 的 asm:1037-1040
     *       续关分支同样被 asm:1036 提前拦掉——即演示中按 Start 不开局。本作让
     *       Enter 直接开局，省一次按键。这是早先就有的偏离，一并登记。</li>
     * </ol>
     * 复核时不要按原版把这两条「修回去」；{@code Tab}（= {@code Select}）回标题
     * 与原版一致，不属偏离。
     */
    private void stepDemo(boolean startEdge, boolean selectEdge) {
        if (startEdge) {
            demo = null;
            onTitle = false;
            restartGame();
            return;
        }
        if (selectEdge || keyPresses != demoKeyPressBaseline) {
            resetTitle();
            return;
        }
        stepDemoFrame();
    }

    /** 演示推进一帧，并处理两种结束条件（脚本播完 / 进入掉命子程序）。 */
    private void stepDemoFrame() {
        int bits = demo.nextBits();
        if (demo.over()) {
            // asm:1104 beq DemoOver → 调用方见进位即 ResetTitle，这一帧不跑游戏引擎。
            resetTitle();
            return;
        }
        advanceWorld(world, 1, model.DemoEngine.toInput(bits));
        // 演示期间不消费声音事件：原版标题模式不排曲（asm:2794-2796），
        // 且 ResetTitle 之后内存整段被清，事件历史没有跨到下一局的意义。
        if (world.gameEngineSubroutine == World.SUB_PLAYER_LOSE_LIFE) {
            // asm:1026-1028：演示里一旦进了「掉一条命」子程序就回标题（不是扣命继续）。
            resetTitle();
        }
    }

    /**
     * 回标题画面（原版 {@code ResetTitle}，asm:1029-1034，连带下一帧的
     * {@code InitializeGame}，asm:2650-2658）。
     *
     * <p>原版这一步只是清 {@code OperMode}/{@code OperMode_Task} 并关屏，真正的重建发生在
     * 下一帧：清内存 → {@code DemoTimer = $18} → {@code ScreenRoutines} 重画整屏。
     * 本作把两步合成一步：换回静态标题版面、菜单回上电初值、丢掉演示用的 World。
     */
    void resetTitle() {
        demo = null;
        onTitle = true;
        menu.reset();                   // DemoTimer 回 $18、人数回 1 玩家
        // 原版 InitializeGame 清内存并重新解析区域，演示中改过的瓦片/敌人一律不留。
        world = new World(LevelLoader.load(1, 1));
        eventCursor = 0;
        victoryMessageNo = -1;
        paused = false;
        pauseTimer = 0;
        clock.reset();
        music.stop();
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
            // 标题画面走独立的一帧：黑底 + 状态栏 + 名表数据 + 菜单图标 + 最高分。
            // 原版这段是 ScreenRoutines 的 task 2/3/12/13/14 叠出来的（asm:1370-1378），
            // 本移植把结果一次性合成，坐标全部来自 ROM 数据，见 {@link TitleScreen}。
            //
            // 注意判据是「停在标题<b>且不在放演示</b>」：演示期间原版 OperMode 仍是 0
            // （所以音乐不排曲，asm:2794-2796），但屏幕上画的是真实的 1-1 关卡。
            if (onTitle && demo == null) {
                // 第四参 = 是否有可续的存档。原版标题画面没有这条提示
                // （A+Start 是无手册可查的秘技），属本作自创 UI，故必须能整体关掉：
                // 无存档时传 false，画面回到与 ROM 版面逐像素一致，
                // UiSelfTest 里「标题帧就是 ROM 版面（逐像素相等）」与
                // 「回标题后画面回到 ROM 版面」这两条基准断言的判据才没被同时改掉。
                bg.drawImage(renderer.renderTitle(titleLayout,
                        menu.numberOfPlayers(), topScore, save.hasContinue()), 0, 0, null);
            } else if (intermediate != null) {
                // 开场过渡：黑场 + 状态栏，后半段才出 WORLD x-y 与命数。
                // 演示期间不会出现（演示是直接构造 World 跑的，不走 installArea）。
                bg.drawImage(renderer.renderIntermediate(intermediate, world), 0, 0, null);
            } else {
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
            window = new JFrame("SMB · 回车开始/Tab 选 1-2 人  ·  ←→移动  Z/空格/↑跳跃  Shift跑");
            JFrame f = window;
            // main 是唯一开标题画面的入口：自测与回归用无参构造直接进关卡，
            // 免得 8 处既有断言全被菜单挡住。
            MarioGame game = new MarioGame(resolveChrSheet(), true);
            f.setContentPane(game);
            f.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
            f.addWindowListener(new java.awt.event.WindowAdapter() {
                @Override
                public void windowClosing(java.awt.event.WindowEvent e) {
                    // 抽成方法是为了能被无头自测调用：写在匿名监听器里的话，
                    // 这条链路的任何测试都够不着，「做完了」就没有证据。
                    game.onWindowClosing();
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
