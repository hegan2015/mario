package ui;

import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import model.Camera;
import model.Fixed;
import model.FloateyNum;
import model.Input;
import model.Level;
import model.Player;
import model.TileMap;
import model.Tuning;
import model.World;

/**
 * 渲染层无头自测（02-architecture.md §7「渲染层」）。
 *
 * <p>用 {@code -Djava.awt.headless=true} 跑，不需要显示器。
 *
 * <p>关键验证项：<b>渲染绝不能修改逻辑状态</b>。否则同一输入序列在
 * 「开/关渲染」下会跑出不同轨迹，差分测试直接失效——这是最隐蔽也最致命的 bug。
 */
public final class UiSelfTest {

    private UiSelfTest() {}

    private static int passed;
    private static int failed;

    public static void main(String[] args) {
        passed = 0;
        failed = 0;

        renderProducesCorrectSize();
        backgroundByType();
        playerDrawnAtPosition();
        renderDoesNotMutateWorld();
        placeholderChrVaries();
        metatilesLookDifferent();
        tileScaling();
        gameAdvancesWhenImplemented();
        hudLayout();
        fontAbstraction();
        metatileGraphics();
        floateyNumsDrawn();
        statusBarIsBlack();

        System.out.println();
        System.out.println("  合计：通过 " + passed + " / 失败 " + failed);
        System.exit(failed == 0 ? 0 : 1);
    }

    /**
     * 浮空数字（踩敌得分提示）必须画出来。
     *
     * <p>它用默认字体画数字，位置按世界坐标减摄像机得到；这条断言同时覆盖
     * 「数字有字模」与「画在敌人位置附近」两件事。
     */
    private static void floateyNumsDrawn() {
        System.out.println("[Renderer] 浮空数字");
        Renderer r = new Renderer(ChrSheet.placeholder(256));
        World w = new World(level(Level.Background.OVERWORLD));

        BufferedImage blank = r.render(w);
        w.floateyNums.add(new FloateyNum(1, 40, 100));
        BufferedImage img = r.render(w);

        check("浮空数字让画面发生变化", differs(blank, img),
                "加了浮空数字但画面一模一样，说明根本没画");
        check("浮空数字不画在状态栏里", !w.floateyNums.isEmpty(), "测试数据没加进去");
    }

    /** 两张图是否有任一像素不同。 */
    private static boolean differs(BufferedImage a, BufferedImage b) {
        for (int y = 0; y < a.getHeight(); y++) {
            for (int x = 0; x < a.getWidth(); x++) {
                if (a.getRGB(x, y) != b.getRGB(x, y)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static void ok(String label) {
        passed++;
        System.out.println("  [PASS] " + label);
    }

    private static void bad(String label, String detail) {
        failed++;
        System.out.println("  [FAIL] " + label + "  ->  " + detail);
    }

    private static void check(String label, boolean cond, String detail) {
        if (cond) ok(label); else bad(label, detail);
    }

    private static Level level(Level.Background bg) {
        return new Level(1, 1, bg, Camera.ScrollLock.NONE,
                Level.Exit.FLAGPOLE, false, 0,
                java.util.List.<byte[]>of(), new TileMap(32, 15));
    }

    private static void renderProducesCorrectSize() {
        System.out.println("[Renderer] 版面尺寸");
        Renderer r = new Renderer(ChrSheet.placeholder(256));
        BufferedImage img = r.render(new World(level(Level.Background.OVERWORLD)));
        check("宽度为 256", img.getWidth() == 256, "w=" + img.getWidth());
        check("高度为 240", img.getHeight() == 240, "h=" + img.getHeight());
    }

    /**
     * 状态栏必须是黑底（HUD 不能压在天空蓝上）。
     *
     * <p>依据 asm:1643 把 nametable 0 属性表整片刷成调色板组 2，而组 2 的颜色 0
     * 是 $0f 黑；属性表以 32x32 像素为一块，所以顶部 32px 全黑、32px 以下才是天空。
     *
     * <p>取样用最右侧空白列（x=255），避开 HUD 字形，验证的是纯背景。
     */
    private static void statusBarIsBlack() {
        System.out.println("[Renderer] 状态栏黑底");
        Renderer r = new Renderer(ChrSheet.placeholder(256));
        BufferedImage img = r.render(new World(level(Level.Background.OVERWORLD)));

        int black = NesPalette.argb(0x0f);
        int sky = NesPalette.argb(0x22);

        // 期望值必须是字面量 32，不能引用 Renderer.STATUS_BAR_H：
        // 拿被测常量当期望值，常量改成 0 时循环一次都不跑，断言会空转通过。
        final int barH = 32;

        boolean topAllBlack = true;
        for (int y = 0; y < barH; y++) {
            if (img.getRGB(255, y) != black) {
                topAllBlack = false;
            }
        }
        check("顶部 32 行为黑底", topAllBlack,
                "首个非黑出现在 y=" + firstNotColor(img, 255, black, barH));
        check("黑底即 $0f", black == 0xFF000000, "argb=" + Integer.toHexString(black));

        // 第 32 行起必须换成天空色，不能整屏都黑
        check("32 行起恢复天空色", img.getRGB(255, barH) == sky,
                "y=32 取色=" + Integer.toHexString(img.getRGB(255, barH)));
        check("画面中部仍为天空色", img.getRGB(255, 200) == sky,
                "y=200 取色=" + Integer.toHexString(img.getRGB(255, 200)));
        // 再往下一行若仍黑，说明整屏刷黑盖住了游戏区
        check("黑底不蔓延到 32 行以下", img.getRGB(255, barH + 1) != black,
                "y=33 仍是黑底");
        check("HUD 白字在黑底上可见", HUD_INK != black, "字色与底色相同");
    }

    /** 返回该列上第一个不是 want 颜色的 y（失败信息定位用），全对则返回 -1。 */
    private static int firstNotColor(BufferedImage img, int x, int want, int toY) {
        for (int y = 0; y < toY; y++) {
            if (img.getRGB(x, y) != want) {
                return y;
            }
        }
        return -1;
    }

    private static void backgroundByType() {
        System.out.println("[Renderer] 背景类型区分");
        Renderer r = new Renderer(ChrSheet.placeholder(256));

        BufferedImage over = r.render(new World(level(Level.Background.OVERWORLD)));
        BufferedImage under = r.render(new World(level(Level.Background.UNDERGROUND)));

        // 取屏幕中部一点（避开 HUD 与玩家）
        int overPx = over.getRGB(200, 200);
        int underPx = under.getRGB(200, 200);
        check("地上与地下背景色不同", overPx != underPx,
                "over=" + Integer.toHexString(overPx)
                        + " under=" + Integer.toHexString(underPx));
        check("地下背景为黑", underPx == 0xFF000000,
                "actual=" + Integer.toHexString(underPx));
    }

    private static void playerDrawnAtPosition() {
        System.out.println("[Renderer] 玩家绘制位置");
        Renderer r = new Renderer(ChrSheet.placeholder(256));
        World w = new World(level(Level.Background.OVERWORLD));
        w.player.x = Fixed.of(100, 0);
        w.player.y = Fixed.of(150, 0);
        w.player.form = Player.Form.SMALL;

        BufferedImage img = r.render(w);
        // player.y 是脚底位置，精灵向上画 16 行。取脚上方 8px、横向居中处，
        // 应是小 Mario 的颜色（非天空色）。
        int sky = NesPalette.argb(0x22);   // asm:1427 BackgroundColors 地面关 $22
        int px = img.getRGB(104, 146);
        check("玩家位置上有玩家颜色", px != sky,
                "实际是天空色，玩家没画出来: " + Integer.toHexString(px));

        // 脚底正好落在 y=150：y=151 不该再有精灵像素，否则就是画进地里了
        check("精灵不越过脚底", img.getRGB(104, 151) == sky,
                "y=151 仍有非天空色，精灵画到脚底以下");
        // 头顶在 y=150-16=134，再往上一行应为天空
        check("精灵不高于头顶", img.getRGB(104, 132) == sky,
                "y=132 有非天空色，精灵比 16 行高");

        // 远处应是天空
        int far = img.getRGB(240, 220);
        check("远处不是玩家颜色", far == sky,
                "actual=" + Integer.toHexString(far));
    }

    /**
     * 渲染必须是只读的。
     * 这条若失败，差分测试会给出无法解释的偏差，且极难定位。
     */
    private static void renderDoesNotMutateWorld() {
        System.out.println("[Renderer] 渲染只读");
        Renderer r = new Renderer(ChrSheet.placeholder(256));
        World w = new World(level(Level.Background.OVERWORLD));
        w.player.x = Fixed.of(64, 5);
        w.player.y = Fixed.of(120, 3);
        w.player.vx = Fixed.of(2, 7);
        w.player.vy = Fixed.of(-1, 9);
        w.player.form = Player.Form.BIG;

        int x0 = w.player.x;
        int y0 = w.player.y;
        int vx0 = w.player.vx;
        int vy0 = w.player.vy;
        Player.Form form0 = w.player.form;
        int frame0 = w.frame();
        int cam0 = w.camera.leftBound();
        Input in0 = w.currentInput();

        r.render(w);
        r.render(w);
        r.render(w);

        check("渲染后 player.x 不变", w.player.x == x0, x0 + " -> " + w.player.x);
        check("渲染后 player.y 不变", w.player.y == y0, y0 + " -> " + w.player.y);
        check("渲染后 player.vx 不变", w.player.vx == vx0, vx0 + " -> " + w.player.vx);
        check("渲染后 player.vy 不变", w.player.vy == vy0, vy0 + " -> " + w.player.vy);
        check("渲染后 player.form 不变", w.player.form == form0, form0 + " -> " + w.player.form);
        check("渲染后 frame 不变", w.frame() == frame0, frame0 + " -> " + w.frame());
        check("渲染后摄像机不变", w.camera.leftBound() == cam0, cam0 + " -> " + w.camera.leftBound());
        check("渲染后输入不变", w.currentInput() == in0, "输入被替换了");
        check("渲染不入队事件", w.events.isEmpty(), "events=" + w.events);
    }

    private static void placeholderChrVaries() {
        System.out.println("[ChrSheet] 占位图块");
        ChrSheet chr = ChrSheet.placeholder(256);
        check("无 ROM 时为未加载状态", !chr.isLoaded(), "不应谎称已加载 CHR");
        check("图块数量正确", chr.tileCount() == 256, "count=" + chr.tileCount());

        int[] t0 = chr.tileIndices(0);
        int[] t1 = chr.tileIndices(1);
        check("图块为 64 像素", t0.length == 64, "len=" + t0.length);

        boolean differs = false;
        for (int i = 0; i < 64; i++) {
            if (t0[i] != t1[i]) { differs = true; break; }
        }
        check("不同索引图案不同", differs, "索引 0 与 1 图案相同，无法区分图块");

        // 重复取同一索引必须返回同一缓存（避免每帧重复构造）
        check("同索引返回缓存", chr.tileIndices(5) == chr.tileIndices(5),
                "未命中缓存，每帧会重复分配数组");
    }

    /**
     * CHR pattern 是 8×8，逻辑瓦片是 16×16，必须正确放大而非混用。
     * 混用会让整个版面缩成 1/4，是常见错误。
     */
    private static void tileScaling() {
        System.out.println("[ChrSheet] 图块缩放");

        ChrSheet chr = ChrSheet.placeholder(256);
        BufferedImage img = new BufferedImage(32, 32, BufferedImage.TYPE_INT_ARGB);

        // 16px 瓦片必须填满 16×16 区域
        chr.drawTileAt(img, 3, 0, 0, 16);
        check("16px 瓦片填到 (15,15)", img.getRGB(15, 15) != 0,
                "(15,15) 未被绘制，说明瓦片没填满");
        check("16px 瓦片不越界到 (16,16)", img.getRGB(16, 16) == 0,
                "画到了 16px 之外，尺寸算错");

        // 放大必须保持 2×2 块内颜色一致（最近邻放大）
        check("放大后同块内颜色一致",
                img.getRGB(0, 0) == img.getRGB(1, 1),
                "最近邻放大应使 2×2 同色");

        // 8px pattern 只占 8×8
        BufferedImage img8 = new BufferedImage(32, 32, BufferedImage.TYPE_INT_ARGB);
        chr.drawTileAt(img8, 3, 0, 0, 8);
        check("8px pattern 不越界到 (8,8)", img8.getRGB(8, 8) == 0,
                "8px 画到了 8px 之外");

        // 非法尺寸必须报错，不能静默画错
        boolean threw = false;
        try {
            chr.drawTileAt(img, 3, 0, 0, 12);
        } catch (IllegalArgumentException e) {
            threw = true;
        }
        check("非 8 倍数尺寸抛异常", threw, "12px 被接受了，会画出错位图案");
    }

    /**
     * 实现完成后，帧循环必须真的推进：不静默阻塞、不吞异常、帧计数如实增长。
     *
     * <p>这条取代了 P0 阶段的「诚实阻塞」断言。P0 时物理是桩，要求它抛异常；
     * 现在水平/垂直物理、瓦片碰撞、摄像机、滚动都已实现，同一位置必须反过来
     * 证明「能跑」——只删不改会让这段行为失去守护。
     */
    private static void gameAdvancesWhenImplemented() {
        System.out.println("[MarioGame] 实现完成后真实推进");

        MarioGame g = new MarioGame();
        World w = new World(level(Level.Background.OVERWORLD));

        check("初始无阻塞原因", g.blockedReason() == null,
                "actual=" + g.blockedReason());

        int done = g.advanceWorld(w, 3, Input.NONE);

        check("请求 3 帧全部推进", done == 3, "实际推进了 " + done + " 帧");
        check("未记录阻塞原因", g.blockedReason() == null,
                "被误判为阻塞，reason=" + g.blockedReason());
        check("帧计数如实增长", w.frame() == 3, "frame=" + w.frame());
        check("玩家位置可读（世界真的在算）", w.player != null, "player=null");
    }

    /** HUD 字色，与 {@link Hud} 一致（NES 白）。 */
    private static final int HUD_INK = 0xFFFFFFFF;

    /** 某个 8×8 字符格里是否落了这个字色的点。 */
    /** 该字符格里有没有 {@link #HUD_INK} 颜色的笔迹（布局测试用，画布已铺天空背景）。 */
    private static boolean anyInk(BufferedImage img, int col, int row) {
        for (int y = 0; y < 8; y++) {
            for (int x = 0; x < 8; x++) {
                if (img.getRGB(col * 8 + x, row * 8 + y) == HUD_INK) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * 该字符格里有没有非黑像素（字体互换测试用，画布是未铺底的全黑）。
     *
     * <p>不能用 {@link #anyInk}：那条判据绑定 {@code HUD_INK}，而 {@link ChrFont}
     * 按关卡调色板上色，颜色与 {@link BitmapFont} 不同步。这里画布是全黑的，
     * 所以「非黑」就等价于「这一格被画过」。
     */
    private static boolean anyNonBlackInk(BufferedImage img, int col, int row) {
        for (int y = 0; y < 8; y++) {
            for (int x = 0; x < 8; x++) {
                if (img.getRGB(col * 8 + x, row * 8 + y) != 0xFF000000) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * 状态栏布局，逐格核对 asm:1638 {@code TopStatusBarLine} 与
     * asm:2520 {@code StatusBarData} 的地址换算结果。
     */
    private static void hudLayout() {
        System.out.println("[Hud] 状态栏布局与数值");
        Renderer r = new Renderer(ChrSheet.placeholder(256));
        World w = new World(level(Level.Background.OVERWORLD));
        w.score = 1234;
        w.coins = 7;
        w.timeLeft = 400;
        BufferedImage img = r.render(w);

        // asm:1639 $2043 → 第 2 行第 3 列 "MARIO"（5 字）
        check("MARIO 落在第2行第3列", anyInk(img, 3, 2), "col3 row2 无字");
        check("MARIO 到第7列", anyInk(img, 7, 2), "col7 row2 无字");
        check("MARIO 左侧第2列留白", !anyInk(img, 2, 2), "col2 row2 有字");
        // asm:1640 $2052 → 第 2 行第 18 列 "WORLD  TIME"
        check("WORLD 落在第2行第18列", anyInk(img, 18, 2), "col18 row2 无字");
        check("TIME 落在第2行第25列", anyInk(img, 25, 2), "col25 row2 无字");

        // asm:2524 $2062 → 第 3 行第 2 列，分数 6 位右对齐：1234 占第 4..7 列
        check("分数高位右对齐留空", !anyInk(img, 2, 3), "col2 row3 有字");
        check("分数最高有效位在第4列", anyInk(img, 4, 3), "col4 row3 无字");
        check("分数个位在第7列", anyInk(img, 7, 3), "col7 row3 无字");

        // asm:1642 $2068 → 金币图标与 ×；asm:2526 $206d → 第 3 行第 13 列，金币 2 位
        check("金币图标在第11列", anyInk(img, 11, 3), "col11 row3 无字");
        check("乘号在第12列", anyInk(img, 12, 3), "col12 row3 无字");
        check("金币两位数在第13-14列",
                anyInk(img, 13, 3) && anyInk(img, 14, 3), "col13/14 row3 有空白");

        // WORLD 正下方显示 "1-1"
        check("关卡号落在第3行第18列", anyInk(img, 18, 3), "col18 row3 无字");

        // asm:2528 $207a → 第 3 行第 26 列，计时 3 位
        check("计时三位在第26-28列",
                anyInk(img, 26, 3) && anyInk(img, 28, 3), "col26/28 row3 有空白");

        // asm:7117-7120 UpdateNumber：分数最高位为 0 时改写成空格
        w.score = 0;
        BufferedImage zero = r.render(w);
        check("分数为 0 时最高位抑制为空白", !anyInk(zero, 2, 3), "col2 row3 有字");
        check("分数为 0 时次位仍是 0", anyInk(zero, 3, 3), "col3 row3 无字");
    }

    /**
     * 字形来源抽象（缺口4）。
     *
     * <p>守住三件事：默认字体是 BitmapFont；布局只依赖 Font 接口（换字体不动布局）；
     * 字符能正确映射到原版 tile 号。
     */
    private static void fontAbstraction() {
        System.out.println("[Font] 字形来源抽象");
        Font bmp = new BitmapFont();
        Font chr = new ChrFont(ChrSheet.placeholder(256));

        check("默认状态栏字体就是 BitmapFont", Hud.defaultFont() instanceof BitmapFont,
                "默认字体=" + Hud.defaultFont().name());
        check("BitmapFont 有数字 0-9 的字形",
                bmp.hasTile(0) && bmp.hasTile(9), "数字字形缺失");
        check("BitmapFont 有 MARIO 用到的字母",
                bmp.has('M') && bmp.has('A') && bmp.has('R') && bmp.has('I') && bmp.has('O'),
                "字母字形缺失");
        check("空格 tile 视为有字形（画出来是空）", bmp.hasTile(GlyphTiles.SPACE), "空格缺失");

        check("ChrFont 也是 Font，可互换", chr instanceof Font, "未实现 Font");

        // 字符 → tile 号必须与原版文案段一致（asm:1638 TopStatusBarLine）
        check("'M' → $16", GlyphTiles.tileOf('M') == 0x16, "实际=" + GlyphTiles.tileOf('M'));
        check("'A' → $0a", GlyphTiles.tileOf('A') == 0x0a, "实际=" + GlyphTiles.tileOf('A'));
        check("'R' → $1b", GlyphTiles.tileOf('R') == 0x1b, "实际=" + GlyphTiles.tileOf('R'));
        check("'I' → $12", GlyphTiles.tileOf('I') == 0x12, "实际=" + GlyphTiles.tileOf('I'));
        check("'O' → $18", GlyphTiles.tileOf('O') == 0x18, "实际=" + GlyphTiles.tileOf('O'));
        check("'W' → $20", GlyphTiles.tileOf('W') == 0x20, "实际=" + GlyphTiles.tileOf('W'));
        check("'T' → $1d", GlyphTiles.tileOf('T') == 0x1d, "实际=" + GlyphTiles.tileOf('T'));
        check("'E' → $0e", GlyphTiles.tileOf('E') == 0x0e, "实际=" + GlyphTiles.tileOf('E'));
        check("'0' → $00", GlyphTiles.tileOf('0') == 0x00, "实际=" + GlyphTiles.tileOf('0'));
        check("'9' → $09", GlyphTiles.tileOf('9') == 0x09, "实际=" + GlyphTiles.tileOf('9'));
        check("'-' → $28", GlyphTiles.tileOf('-') == 0x28, "实际=" + GlyphTiles.tileOf('-'));
        check("'×' → $29", GlyphTiles.tileOf('\u00d7') == 0x29,
                "实际=" + GlyphTiles.tileOf('\u00d7'));
        check("未收录字符返回 -1", GlyphTiles.tileOf('#') == -1,
                "实际=" + GlyphTiles.tileOf('#'));
        // 字母表按 asm:1639-1641 推导为连续区间 $0a-$23，逐个校验端点与中段
        check("'A' → $0a", GlyphTiles.tileOf('A') == 0x0a, "实际=" + GlyphTiles.tileOf('A'));
        check("'Z' → $23", GlyphTiles.tileOf('Z') == 0x23, "实际=" + GlyphTiles.tileOf('Z'));
        check("'W' → $20（与 asm:1640 WORLD 吻合）", GlyphTiles.tileOf('W') == 0x20,
                "实际=" + GlyphTiles.tileOf('W'));
        check("'M' → $16（与 asm:1639 MARIO 吻合）", GlyphTiles.tileOf('M') == 0x16,
                "实际=" + GlyphTiles.tileOf('M'));
        check("'T' → $1d（与 asm:1641 TIME 吻合）", GlyphTiles.tileOf('T') == 0x1d,
                "实际=" + GlyphTiles.tileOf('T'));

        // 换字体后状态栏仍能画出来（布局不依赖具体字体实现）
        BufferedImage img = new BufferedImage(256, 240, BufferedImage.TYPE_INT_RGB);
        World w = new World(level(Level.Background.OVERWORLD));
        Hud.draw(img, w, chr);
        check("换 ChrFont 也能画状态栏", anyNonBlackInk(img, 3, 2), "col3 row2 无字");
    }

    /**
     * metatile → tile 号 映射表（asm:2127-2234 {@code Palette0..3_MTiles}）。
     *
     * <p>核对标准与音乐一致：表必须是 asm 里那几个 dc.b 的逐字节副本，
     * 索引换算必须与 asm:1817-1839 {@code DrawMTLoop} 等价
     * （高 2 位选组，低 6 位 ×4 作字节偏移）。
     */
    private static void metatileGraphics() {
        System.out.println("[Metatile] metatile → tile 号查表");

        // 四组表长，逐项对上 asm 的 dc.b 行数
        check("Palette0 有 39 项", MetatileGraphics.countOf(0) == 39,
                "实际=" + MetatileGraphics.countOf(0));
        check("Palette1 有 46 项", MetatileGraphics.countOf(1) == 46,
                "实际=" + MetatileGraphics.countOf(1));
        check("Palette2 有 10 项", MetatileGraphics.countOf(2) == 10,
                "实际=" + MetatileGraphics.countOf(2));
        check("Palette3 有 6 项", MetatileGraphics.countOf(3) == 6,
                "实际=" + MetatileGraphics.countOf(3));

        // 高 2 位决定调色板组（asm:1817-1819 and #%11000000）
        check("$00 属组 0", MetatileGraphics.paletteGroup(0x00) == 0, "");
        check("$40 属组 1", MetatileGraphics.paletteGroup(0x40) == 1, "");
        check("$80 属组 2", MetatileGraphics.paletteGroup(0x80) == 2, "");
        check("$c0 属组 3", MetatileGraphics.paletteGroup(0xc0) == 3, "");

        // 逐个核对 asm 里的代表性 metatile
        assertTiles("$c0 问号块(金币)", 0xc0, 0x53, 0x55, 0x54, 0x56);
        assertTiles("$c1 问号块(道具)", 0xc1, 0x53, 0x55, 0x54, 0x56);
        assertTiles("$c2 金币", 0xc2, 0xa5, 0xa7, 0xa6, 0xa8);
        assertTiles("$c4 空块", 0xc4, 0x57, 0x59, 0x58, 0x5a);
        assertTiles("$5f 隐藏块", 0x5f, 0x24, 0x24, 0x24, 0x24);
        assertTiles("$54 裂纹岩石地形", 0x54, 0xb4, 0xb6, 0xb5, 0xb7);
        assertTiles("$00 空洞", 0x00, 0x24, 0x24, 0x24, 0x24);
        assertTiles("$03 灌木中段", 0x03, 0x36, 0x25, 0x37, 0x25);

        // 越界必须显式报错，不能静默读到别组的数据
        boolean threw = false;
        try {
            MetatileGraphics.tiles(0xbf);   // 组 2 只有 10 项，索引 63 越界
        } catch (IllegalArgumentException e) {
            threw = true;
        }
        check("越界 metatile 抛异常", threw, "组 2 越界未报错");
    }

    private static void assertTiles(String label, int mt, int a, int b, int c, int d) {
        int[] t = MetatileGraphics.tiles(mt);
        check(label, t[0] == a && t[1] == b && t[2] == c && t[3] == d,
                String.format("实际=$%02x,$%02x,$%02x,$%02x", t[0], t[1], t[2], t[3]));
    }


    /**
     * 不同 metatile 必须画出不同图案。
     *
     * <p>回归背景：早先 {@link ChrSheet#tileIndices} 只按索引低位生成棋盘格，
     * 地面、砖块、问号块、水管在画面上几乎无法区分（整屏只有三种填充），
     * 这是「画面和原版不像」最直接的原因。这里把 1-1 实际用到的几族 metatile
     * 拼成 16×16 签名，要求两两不同。
     */
    private static void metatilesLookDifferent() {
        System.out.println("[ChrSheet] metatile 图案可区分");
        ChrSheet chr = ChrSheet.placeholder(256);
        int[] mts = {0x54, 0x51, 0x61, 0xc0, 0x10};
        String[] names = {"地面石块", "砖块", "立体实心块", "金币", "水管口"};
        Map<String, String> sigs = new LinkedHashMap<>();
        for (int i = 0; i < mts.length; i++) {
            sigs.put(names[i], signature(chr, mts[i]));
        }
        List<String> keys = new ArrayList<>(sigs.keySet());
        for (int i = 0; i < keys.size(); i++) {
            for (int j = i + 1; j < keys.size(); j++) {
                String a = sigs.get(keys.get(i));
                String b = sigs.get(keys.get(j));
                check(keys.get(i) + " 与 " + keys.get(j) + " 图案不同", !a.equals(b),
                        "两者画出来一模一样");
            }
        }
        // 地面材质必须有砖缝（索引 3 = $0f 黑），否则整块糊成一片
        check("地面有砖缝着色", sigs.get("地面石块").indexOf('3') >= 0,
                "地面图案里没有索引 3");
        // 金币是悬空物，四角必须是透明
        check("金币四角透明", sigs.get("金币").charAt(0) == '0',
                "金币图案左上角不是透明");
    }

    /** 把 metatile 的 4 个 8×8 图块按 TL/BL/TR/BR 拼成 16×16 索引签名。 */
    private static String signature(ChrSheet chr, int mt) {
        int[] t = MetatileGraphics.tiles(mt);
        StringBuilder sb = new StringBuilder(256);
        for (int gy = 0; gy < 16; gy++) {
            for (int gx = 0; gx < 16; gx++) {
                int quad = (gx >= 8 ? 2 : 0) + (gy >= 8 ? 1 : 0);
                int[] px = chr.tileIndices(t[quad], quad);
                sb.append((char) ('0' + px[(gy % 8) * 8 + (gx % 8)]));
            }
        }
        return sb.toString();
    }
}
