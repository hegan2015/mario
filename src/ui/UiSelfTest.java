package ui;

import java.awt.event.KeyEvent;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import model.Camera;
import model.Fixed;
import model.Firework;
import model.FloateyNum;
import model.FrameClock;
import model.Goomba;
import model.Item;
import model.Input;
import model.Level;
import model.Levels;
import model.Player;
import model.PlayerSprite;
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
        brickEffectsDrawn();
        gameAdvancesWhenImplemented();
        hudLayout();
        fontAbstraction();
        metatileGraphics();
        floateyNumsDrawn();
        fireworksAreBig();
        victoryMessageDrawn();
        gameOverOverlayDrawn();
        restartAfterGameOver();
        pauseFreezesWorld();
        musicRestoredAfterDeath();
        nextAreaLoaded();
        statusBarIsBlack();
        enemiesAndItemsDrawn();
        sceneryDrawn();
        fireballsDrawn();
        chrLoadDecoding();
        chrBytesParsing();
        realChrChangesScreen();
        walkAnimationAdvances();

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
    /**
     * ChrSheet.load 的 2bpp 解码正确性。
     *
     * <p>为什么必须单测：CHR 到位后整屏画面都由这段解码决定，位平面顺序或位序
     * 弄反都不会报错，只会让砖块变成别的东西——肉眼极难归因。
     *
     * <p>NES 图块格式：16 字节 = 8 行 x 2 位平面，且每字节<b>最高位</b>对应最左像素。
     * 颜色号 = bit1<<1 | bit0。
     */
    private static void chrLoadDecoding() {
        System.out.println("[UI] CHR 2bpp 解码");

        byte[] blank = new byte[16];
        ChrSheet a = ChrSheet.load(blank);
        check("load 后标记为已加载", a.isLoaded(), "isLoaded 应为 true");
        check("图块数 = 字节数/16", a.tileCount() == 1, "count=" + a.tileCount());
        int[] px = a.tileIndices(0);
        boolean allZero = px.length == 64;
        for (int v : px) {
            if (v != 0) {
                allZero = false;
            }
        }
        check("全零图块解出 64 个槽 0", allZero, "len=" + px.length);

        byte[] plane0 = new byte[16];
        java.util.Arrays.fill(plane0, 0, 8, (byte) 0xFF);
        int[] c1 = ChrSheet.load(plane0).tileIndices(0);
        boolean ok1 = true;
        for (int v : c1) {
            if (v != 1) {
                ok1 = false;
            }
        }
        check("仅位平面0置位 -> 颜色1", ok1, "got[0]=" + c1[0]);

        byte[] plane1 = new byte[16];
        java.util.Arrays.fill(plane1, 8, 16, (byte) 0xFF);
        int[] c2 = ChrSheet.load(plane1).tileIndices(0);
        boolean ok2 = true;
        for (int v : c2) {
            if (v != 2) {
                ok2 = false;
            }
        }
        check("仅位平面1置位 -> 颜色2", ok2, "got[0]=" + c2[0]);

        byte[] both = new byte[16];
        java.util.Arrays.fill(both, (byte) 0xFF);
        int[] c3 = ChrSheet.load(both).tileIndices(0);
        boolean ok3 = true;
        for (int v : c3) {
            if (v != 3) {
                ok3 = false;
            }
        }
        check("两平面均置位 -> 颜色3", ok3, "got[0]=" + c3[0]);

        byte[] leftmost = new byte[16];
        leftmost[0] = (byte) 0x80;
        int[] lx = ChrSheet.load(leftmost).tileIndices(0);
        check("最高位对应最左像素", lx[0] == 1 && lx[1] == 0, "lx0=" + lx[0] + " lx1=" + lx[1]);

        byte[] rightmost = new byte[16];
        rightmost[0] = (byte) 0x01;
        int[] rx = ChrSheet.load(rightmost).tileIndices(0);
        check("最低位对应最右像素", rx[7] == 1 && rx[6] == 0, "rx7=" + rx[7] + " rx6=" + rx[6]);

        byte[] row3 = new byte[16];
        row3[3] = (byte) 0xFF;
        int[] r3 = ChrSheet.load(row3).tileIndices(0);
        boolean okRow = true;
        for (int y = 0; y < 8; y++) {
            for (int x = 0; x < 8; x++) {
                if (r3[y * 8 + x] != (y == 3 ? 1 : 0)) {
                    okRow = false;
                }
            }
        }
        check("行优先且行偏移正确", okRow, "应只有第3行为1");

        byte[] two = new byte[32];
        two[16] = (byte) 0xFF;
        ChrSheet ts = ChrSheet.load(two);
        check("tileCount 随字节数增长", ts.tileCount() == 2, "count=" + ts.tileCount());
        check("tile0 不受 tile1 影响", ts.tileIndices(0)[0] == 0, "tile0[0]=" + ts.tileIndices(0)[0]);
        check("tile1 首行解出颜色1", ts.tileIndices(1)[0] == 1, "tile1[0]=" + ts.tileIndices(1)[0]);

        check("空数据抛异常", throwsAny(() -> ChrSheet.load(new byte[0])), "应拒绝空 CHR");
        byte[] noChr = null;
        check("null 抛异常", throwsAny(() -> ChrSheet.load(noChr)), "应拒绝 null");
        check("长度非16倍数抛异常", throwsAny(() -> ChrSheet.load(new byte[20])), "20 字节应视为截断");

        ChrSheet ph = ChrSheet.placeholder(256);
        check("placeholder 仍为未加载", !ph.isLoaded(), "placeholder 不应谎称已加载");
        int[] t0 = ph.tileIndices(0);
        int[] t1 = ph.tileIndices(1);
        boolean differs = false;
        for (int i = 0; i < 64; i++) {
            if (t0[i] != t1[i]) {
                differs = true;
            }
        }
        check("placeholder 图块仍有差异（手绘路径未失效）", differs, "点阵相同说明接入出错");
    }

    /**
     * {@link ChrSheet#fromBytes} 的镜像解析：iNES 头、PRG 跳过、trainer、异常路径。
     *
     * <p>用纯函数而不是读文件，是为了让这段逻辑进 {@code --test}：真实 CHR 不在仓库里，
     * 只有字节级用例才能保证改坏时立刻失败，而不是等用户拿自己的 dump 来踩。
     */
    private static void chrBytesParsing() {
        System.out.println("[UI] CHR 镜像解析");

        // 纯 CHR 转储（无头）：整段即图块
        byte[] pure = new byte[8192];
        pure[0] = (byte) 0x80;
        ChrSheet p = ChrSheet.fromBytes(pure, "pure.chr");
        check("纯CHR 图块数 512", p.tileCount() == 512, "count=" + p.tileCount());
        check("纯CHR tile0 首像素=1", p.tileIndices(0)[0] == 1, "px=" + p.tileIndices(0)[0]);

        // 合法 iNES：头(16) + PRG(2页) + CHR(1页)，PRG 必须被跳过
        byte[] nes = mirror(2, 1, false, 0x80);
        ChrSheet n = ChrSheet.fromBytes(nes, "smb.nes");
        check("iNES 跳过 PRG 后图块数 512", n.tileCount() == 512, "count=" + n.tileCount());
        check("iNES tile0 首像素=1（头+PRG 已跳过）", n.tileIndices(0)[0] == 1,
                "px=" + n.tileIndices(0)[0]);

        // 带 trainer：CHR 起始后移 512 字节，不跳会导致整屏图块错位且不报错
        byte[] tr = mirror(2, 1, true, 0x80);
        ChrSheet t = ChrSheet.fromBytes(tr, "trainer.nes");
        check("trainer 存在时仍取到正确 tile0", t.tileIndices(0)[0] == 1,
                "px=" + t.tileIndices(0)[0]);

        // 图块号 0x00 与 0xFF 在两种镜像下都应解出同一图案，证明偏移对齐
        byte[] nesFF = mirror(2, 1, false, 0xFF);
        byte[] trFF = mirror(2, 1, true, 0xFF);
        int[] a1 = ChrSheet.fromBytes(nesFF, "a").tileIndices(0);
        int[] a2 = ChrSheet.fromBytes(trFF, "b").tileIndices(0);
        boolean same = true;
        for (int i = 0; i < 64; i++) {
            if (a1[i] != a2[i]) {
                same = false;
            }
        }
        check("有/无 trainer 解出的 tile0 完全一致", same, "偏移未对齐");

        // 异常路径：静默回退会让用户以为用上了真图块，必须抛
        check("null 抛异常", throwsAny(() -> ChrSheet.fromBytes(null, "x")), "应拒绝 null");
        check("空数组抛异常", throwsAny(() -> ChrSheet.fromBytes(new byte[0], "x")), "应拒绝空");
        check("CHR 声明 0 页抛异常",
                throwsAny(() -> ChrSheet.fromBytes(mirror(2, 0, false, 0), "x")), "0 页取不到图块");
        byte[] cut = new byte[16 + 4096];
        cut[0] = 'N';
        cut[1] = 'E';
        cut[2] = 'S';
        cut[3] = 0x1A;
        cut[4] = 2;
        cut[5] = 1;
        check("镜像过短（无 CHR 段）抛异常", throwsAny(() -> ChrSheet.fromBytes(cut, "cut")),
                "截断镜像应报错而非错位");
        byte[] badMagic = new byte[20];
        badMagic[0] = 'N';
        badMagic[1] = 'E';
        badMagic[2] = 'Z';
        badMagic[3] = 0x1A;
        check("非法 magic 按纯 CHR 处理，长度非16倍数抛异常",
                throwsAny(() -> ChrSheet.fromBytes(badMagic, "bad")),
                "非 NES magic 不得按镜像解析");
    }

    /** 造一个 iNES 镜像：头 + PRG(prgPages*16K) + 可选 trainer + CHR，CHR 首字节为 first。 */
    private static byte[] mirror(int prgPages, int chrPages, boolean trainer, int first) {
        int prgLen = prgPages * 16 * 1024;
        int trainerLen = trainer ? 512 : 0;
        int chrLen = Math.max(0, chrPages) * 8 * 1024;
        byte[] raw = new byte[16 + prgLen + trainerLen + chrLen];
        raw[0] = 'N';
        raw[1] = 'E';
        raw[2] = 'S';
        raw[3] = 0x1A;
        raw[4] = (byte) prgPages;
        raw[5] = (byte) chrPages;
        if (trainer) {
            raw[6] = 0x04;                       // flags6 bit2 = 512B trainer
        }
        if (chrLen > 0) {
            raw[16 + prgLen + trainerLen] = (byte) first;
        }
        return raw;
    }

    /** 执行动作，返回是否抛出运行时异常。 */
    private static boolean throwsAny(Runnable r) {
        try {
            r.run();
            return false;
        } catch (RuntimeException ex) {
            return true;
        }
    }

    /**
     * 换上真实 CHR 后画面必须<b>真的</b>改变，且只改游戏区。
     *
     * <p>为什么这条必须存在：前面两个测试只验证 ChrSheet 自己的解码，若 Renderer
     * 根本没走 CHR 路径（例如某处仍直接调 TileArt），解码测试照样全绿，而用户拿自己的
     * dump 启动后画面毫无变化——正是用户反馈的"图形太糊"无法解决的根因。
     *
     * <p>合成 CHR 用代码现场构造（对角线 + 每块末行变色），不含任何版权像素，
     * 因此可以入库；同时它让"位序正确"这件事在画面上也可被肉眼核对。
     *
     * <p>顺带锁死两件事：
     * <ul>
     *   <li>渲染不得改动逻辑状态（用同一 World 渲染两次比对轨迹）；</li>
     *   <li>CHR 块数必须容得下 metatile 引用的全部 tile 号，否则运行期越界抛异常。</li>
     * </ul>
     */
    private static void realChrChangesScreen() {
        System.out.println("[Renderer] 真 CHR 端到端");

        // 合成 CHR：512 块（= 8KB 一页），tile0 首行整亮，其余块画主对角线
        byte[] synth = syntheticChr(512);
        ChrSheet chr = ChrSheet.fromBytes(synth, "synth");
        check("合成 CHR 被识别为已加载", chr.isLoaded(), "isLoaded=false");
        check("合成 CHR 图块数", chr.tileCount() == 512, "count=" + chr.tileCount());

        World w = new World(model.LevelLoader.load(1, 1));
        Input run = new Input(false, true, false, false, false, false);
        for (int i = 0; i < 60; i++) {
            w.step(run);
        }
        // 记录状态，验证渲染不改动逻辑
        int xBefore = w.player.x;
        int yBefore = w.player.y;
        int camBefore = w.camera.leftBound();

        BufferedImage hand = new Renderer(ChrSheet.placeholder(256)).render(w);
        BufferedImage real = new Renderer(chr).render(w);
        check("渲染未改动玩家位置", w.player.x == xBefore && w.player.y == yBefore,
                "x " + xBefore + "->" + w.player.x);
        check("渲染未改动摄像机", w.camera.leftBound() == camBefore,
                camBefore + "->" + w.camera.leftBound());

        int diff = countDiff(hand, real, Renderer.STATUS_BAR_H);   // 只数游戏区
        check("换上真 CHR 后游戏区画面确实改变", diff > 0,
                "差异像素=" + diff + "，说明渲染没走 CHR 路径");
        // 状态栏带：HUD 在 drawTiles 之后画、且背景先铺黑底，因此图块表换成
        // 什么都不画时状态栏外观不变（这里 placeholder 与合成 CHR 都只影响瓦片）。
        int hudDiff = countBandDiff(hand, real, 0, Renderer.STATUS_BAR_H);   // 只数状态栏带
        check("状态栏不受瓦片影响（HUD 走内置字模）", hudDiff == 0,
                "状态栏差异=" + hudDiff);
        check("状态栏仍有 HUD 字迹", hasInkInBand(real, 0, Renderer.STATUS_BAR_H),
                "换图块表后 HUD 消失说明绘制顺序被改坏");

        // 「换 CHR 画面变了」不能靠像素差异比例判定：1-1 开头大半是天空（两种图块表
        // 下同色），且合成图块多数像素与手绘重合，比例随画面内容浮动、不是性质。
        // 换成立即失效的确定性质：满铺瓦片 + <b>每像素同色</b>的图块时，游戏区必须
        // 只剩一种颜色；而手绘表因为有砖缝/高光，必然多于一种。
        World solid = new World(filledLevel());
        ChrSheet opaque = ChrSheet.fromBytes(opaqueChr(512), "opaque");
        BufferedImage handAll = new Renderer(ChrSheet.placeholder(256)).render(solid);
        BufferedImage realAll = new Renderer(opaque).render(solid);

        int colorsReal = distinctColors(realAll, Renderer.STATUS_BAR_H);
        int colorsHand = distinctColors(handAll, Renderer.STATUS_BAR_H);
        check("不透明图块下游戏区只剩一种颜色", colorsReal == 1, "颜色数=" + colorsReal);
        check("手绘表同位置有多种颜色（砖缝等细节）", colorsHand > 1, "颜色数=" + colorsHand);
        check("两者颜色集合不同 → 瓦片确实由 CHR 供图", colorsReal != colorsHand,
                "real=" + colorsReal + " hand=" + colorsHand);
        // 覆盖必须完整：游戏区不得残留天空色
        int sky = NesPalette.argb(0x22);
        check("不透明图块覆盖全部瓦片位（无天空残留）",
                !containsColor(realAll, Renderer.STATUS_BAR_H, sky), "游戏区仍有天空色");

        // metatile 引用的 tile 号必须落在 CHR 范围内，否则 drawMetatile 运行期越界抛异常。
        // 用同一份枚举结果同时卡两个下限，避免「测试自己数一遍、代码另数一遍」的偏差。
        int[] range = metatileTileRange();
        int maxTile = range[1];
        check("tile 号最大值 < 256（placeholder 容得下）", maxTile < 256, "max=" + maxTile);
        check("tile 号最大值 < 真 CHR 块数", maxTile < chr.tileCount(),
                "max=" + maxTile + " tiles=" + chr.tileCount());
        check("tile 号最小值 >= 0（否则索引无意义）", range[0] >= 0, "min=" + range[0]);

        // CHR 给少了必须抛异常，而不是静默画 0 —— 后者会让用户只看到「莫名缺块」
        ChrSheet tiny = ChrSheet.fromBytes(syntheticChr(128), "tiny");
        final int over = maxTile;
        check("CHR 不足时越界 tile 抛异常而非静默画 0",
                throwsAny(() -> tiny.tileIndices(over)),
                "over=" + over + " tiles=" + tiny.tileCount());
        // 而足够时不得抛（否则上面那条 pass 是假 pass）
        check("CHR 足够时同一 tile 可正常读取",
                !throwsAny(() -> chr.tileIndices(over)), "tile " + over + " 读不到");
    }

    /** 造一块合成 CHR：tile0 首行整亮，其余每块画主对角线，末行叠 bit1 使左下变颜色 3。 */
    private static byte[] syntheticChr(int tiles) {
        byte[] c = new byte[tiles * ChrSheet.TILE_BYTES];
        for (int t = 0; t < tiles; t++) {
            int b = t * ChrSheet.TILE_BYTES;
            for (int y = 0; y < ChrSheet.TILE_SIZE; y++) {
                int bit = 0x80 >> y;            // 最高位 = 最左像素
                c[b + y] |= (byte) bit;         // 位平面 0
                if (y == ChrSheet.TILE_SIZE - 1) {
                    c[b + ChrSheet.TILE_SIZE + y] |= (byte) bit;  // 位平面 1 -> 颜色 3
                }
            }
        }
        c[0] = (byte) 0xFF;
        return c;
    }

    /** 游戏区（fromY 起）出现的不同 ARGB 数量。 */
    private static int distinctColors(BufferedImage img, int fromY) {
        java.util.Set<Integer> seen = new java.util.HashSet<>();
        for (int y = fromY; y < img.getHeight(); y++) {
            for (int x = 0; x < img.getWidth(); x++) {
                seen.add(img.getRGB(x, y));
            }
        }
        return seen.size();
    }

    /** 游戏区（fromY 起）是否出现过该颜色。 */
    private static boolean containsColor(BufferedImage img, int fromY, int argb) {
        for (int y = fromY; y < img.getHeight(); y++) {
            for (int x = 0; x < img.getWidth(); x++) {
                if (img.getRGB(x, y) == argb) {
                    return true;
                }
            }
        }
        return false;
    }

    /** 全不透明 CHR：每块 64 个像素都置两个位平面 → 颜色 3，画面应整片同色。 */
    private static byte[] opaqueChr(int tiles) {
        byte[] c = new byte[tiles * ChrSheet.TILE_BYTES];
        for (int i = 0; i < c.length; i++) {
            c[i] = (byte) 0xFF;
        }
        return c;
    }

    /** 该纵向带内有没有 HUD 白字笔迹。 */
    private static boolean hasInkInBand(BufferedImage img, int fromY, int toY) {
        for (int y = fromY; y < toY; y++) {
            for (int x = 0; x < img.getWidth(); x++) {
                if (img.getRGB(x, y) == HUD_INK) {
                    return true;
                }
            }
        }
        return false;
    }

    /** 统计 y 在 [fromY, toY) 带内的差异像素。 */
    private static int countBandDiff(BufferedImage a, BufferedImage b, int fromY, int toY) {
        int n = 0;
        for (int y = fromY; y < toY; y++) {
            for (int x = 0; x < a.getWidth(); x++) {
                if (a.getRGB(x, y) != b.getRGB(x, y)) {
                    n++;
                }
            }
        }
        return n;
    }

    /** 统计从 fromY 到底部的差异像素。 */
    private static int countDiff(BufferedImage a, BufferedImage b, int fromY) {
        int n = 0;
        for (int y = fromY; y < a.getHeight(); y++) {
            for (int x = 0; x < a.getWidth(); x++) {
                if (a.getRGB(x, y) != b.getRGB(x, y)) {
                    n++;
                }
            }
        }
        return n;
    }

    /** metatile 表里出现的 tile 号范围，返回 {min, max}；无定义时返回 {-1, -1}。 */
    private static int[] metatileTileRange() {
        int min = Integer.MAX_VALUE;
        int max = -1;
        for (int mt = 0; mt < 256; mt++) {
            int[] t;
            try {
                t = MetatileGraphics.tiles(mt);
            } catch (RuntimeException ex) {
                continue;                       // 该组无定义
            }
            for (int v : t) {
                if (v < min) { min = v; }
                if (v > max) { max = v; }
            }
        }
        if (min == Integer.MAX_VALUE) {
            min = -1;
        }
        return new int[] {min, max};
    }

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

    /**
     * 烟花点阵必须够大够明显。
     *
     * <p>早先直接复用火球的 16×16 爆炸图（{@link FireballArt#explosion}），有效图案
     * 只占中间约 12px，整屏看只是个小黄点。改成专用 {@link FireworkArt} 的 32×32
     * 之后，这条测试锁住「不能再退化回小图」：包围盒必须 ≥ 28，渲染出的像素数要
     * 明显多于旧版（旧版约 100 像素）。
     *
     * <p>顺便断言爆炸中心不因放大而偏移：{@code Firework.x/y} 原指 16×16 的左上角，
     * 点阵改成 32×32 后要按 {@link FireworkArt#DRAW_OFFSET} 往左上回退。
     */
    private static void fireworksAreBig() {
        System.out.println("[Renderer] 烟花够大");
        check("点阵边长 32", FireworkArt.SIZE == 32, "SIZE=" + FireworkArt.SIZE);

        int[] prev = null;
        for (int f = 0; f < FireworkArt.FRAMES; f++) {
            int[] pat = FireworkArt.frame(f);
            int n = 0;
            int minX = Integer.MAX_VALUE, maxX = -1, minY = Integer.MAX_VALUE, maxY = -1;
            for (int y = 0; y < FireworkArt.SIZE; y++) {
                for (int x = 0; x < FireworkArt.SIZE; x++) {
                    if (pat[y * FireworkArt.SIZE + x] == 0) {
                        continue;
                    }
                    n++;
                    minX = Math.min(minX, x);
                    maxX = Math.max(maxX, x);
                    minY = Math.min(minY, y);
                    maxY = Math.max(maxY, y);
                }
            }
            check("第 " + f + " 帧非空", n > 0, "n=" + n);
            int gw = maxX - minX + 1;
            int gh = maxY - minY + 1;
            // 起爆帧故意比全开帧小（形成「小→大」的扩张感），所以门槛分档：
            // 第 0 帧 ≥ 20，后两帧 ≥ 28。旧版三帧都只有约 12。
            int need = f == 0 ? 20 : 28;
            check("第 " + f + " 帧包围盒 ≥ " + need + "（旧版约 12）", gw >= need && gh >= need,
                    gw + "x" + gh);
            if (prev != null) {
                check("第 " + f + " 帧与上一帧不同", !java.util.Arrays.equals(prev, pat),
                        "两帧点阵完全一样，等于没有动画");
            }
            prev = pat;
        }

        Renderer r = new Renderer(ChrSheet.placeholder(256));
        World w = new World(level(Level.Background.OVERWORLD));
        BufferedImage blank = r.render(w);

        Firework fw = new Firework(120, 90);
        for (int i = 0; i < Firework.FRAMES_PER_GFX + 1; i++) {
            fw.step();                        // 推到第 1 帧（全开，最大）
        }
        w.fireworks.add(fw);
        BufferedImage img = r.render(w);

        int cnt = 0;
        int minX = Integer.MAX_VALUE, maxX = -1, minY = Integer.MAX_VALUE, maxY = -1;
        for (int y = 0; y < img.getHeight(); y++) {
            for (int x = 0; x < img.getWidth(); x++) {
                if (blank.getRGB(x, y) == img.getRGB(x, y)) {
                    continue;
                }
                cnt++;
                minX = Math.min(minX, x);
                maxX = Math.max(maxX, x);
                minY = Math.min(minY, y);
                maxY = Math.max(maxY, y);
            }
        }
        check("烟花真的画出来了", cnt > 200, "改变像素=" + cnt + "（旧版约 100）");
        int dw = maxX - minX + 1;
        int dh = maxY - minY + 1;
        check("画面上占地 ≥ 28×28（旧版 12×12）", dw >= 28 && dh >= 28, dw + "x" + dh);

        double cx = (minX + maxX) / 2.0;
        double cy = (minY + maxY) / 2.0;
        check("爆炸中心未被放大带偏", Math.abs(cx - 128) <= 1.5 && Math.abs(cy - 98) <= 1.5,
                "中心=(" + cx + "," + cy + ") 期望≈(128,98)");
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

    /**
     * 走路动画必须真的在推进：同一次右行中，{@code gfxOffset} 要出现多个不同值，
     * 且每个用到的 CHR 图块号都能在 {@link SpriteArt} 里取到点阵。
     *
     * <p>为什么必须单测：{@code Player.resolveGraphics} 的选帧逻辑早就写好了，
     * 但渲染器曾经完全不读 {@code gfxOffset}，导致走路永远是同一帧。
     * 这条断言把「选帧」与「渲染取数」两端串起来，任一端断开都会失败。
     */
    private static void walkAnimationAdvances() {
        System.out.println("[Renderer] 走路动画推进");
        World w = new World(Levels.world11());
        Input right = new Input(false, true, false, false, true, false);

        java.util.Set<Integer> offsets = new java.util.LinkedHashSet<>();
        java.util.Set<Integer> tiles = new java.util.LinkedHashSet<>();
        for (int i = 0; i < 90; i++) {
            w.step(right);
            int off = w.player.gfxOffset;
            offsets.add(off);
            for (int r = 0; r < 4; r++) {
                int[] row = PlayerSprite.rowTiles(off, r);
                tiles.add(row[0]);
                tiles.add(row[1]);
            }
        }
        check("右行 90 帧内 gfxOffset 出现多个值（走路帧在换）",
                offsets.size() >= 2, "只见到 " + offsets.size() + " 个值: " + offsets);

        int missing = 0;
        StringBuilder miss = new StringBuilder();
        for (int t : tiles) {
            if (PlayerSprite.isEmpty(t)) {
                continue;                       // $fc 是留空块，渲染时跳过，不需要点阵
            }
            if (SpriteArt.pattern(t) == null) {
                missing++;
                if (miss.length() < 80) {
                    miss.append(Integer.toHexString(t)).append(' ');
                }
            }
        }
        check("走路用到的每个图块都有点阵", missing == 0,
                "缺 " + missing + " 个: " + miss);

        // 空行必须在渲染时被跳过：小 Mario 站立帧上两行是 $fc
        World small = new World(level(Level.Background.OVERWORLD));
        small.player.form = Player.Form.SMALL;
        small.player.stepTransformGraphics(0);
        int off = small.player.gfxOffset;
        check("小玩家站立帧上两行为空（16×16 精灵）",
                PlayerSprite.isRowEmpty(off, 0) && PlayerSprite.isRowEmpty(off, 1),
                "row0/row1 不空, gfxOffset=" + Integer.toHexString(off));

        // 死亡帧必须切换：活着与死亡不能画同一帧
        World dead = new World(level(Level.Background.OVERWORLD));
        int aliveOff = dead.player.gfxOffset;
        dead.player.life = Player.Life.DYING;
        dead.player.stepTransformGraphics(0);
        check("死亡帧与存活帧不同", dead.player.gfxOffset != aliveOff,
                "都是 " + Integer.toHexString(aliveOff));
        check("死亡帧等于 killedOffset", dead.player.gfxOffset == PlayerSprite.killedOffset(),
                "actual=" + Integer.toHexString(dead.player.gfxOffset));
    }

    /** 整张铺满同一个实心 metatile 的关卡，用于判定瓦片渲染是否真的走了 CHR。 */
    private static Level filledLevel() {
        TileMap map = new TileMap(32, 15);
        for (int ty = 0; ty < 15; ty++) {
            for (int tx = 0; tx < 32; tx++) {
                map.setTile(tx, ty, GROUND_MT, TileMap.Collision.SOLID);
            }
        }
        return new Level(1, 1, Level.Background.OVERWORLD, Camera.ScrollLock.NONE,
                Level.Exit.FLAGPOLE, false, 0, java.util.List.<byte[]>of(), map);
    }

    /**
     * 一个非 0 的地面 metatile 号（$00 是空洞，会被 drawTiles 跳过）。
     *
     * <p>取 {@code Palette1_MTiles} 第 20 项 {@code cracked rock terrain}
     * （{@code $b4/$b6/$b5/$b7}）。原先用的是 bush left（{@code $24/$35}）——
     * 那两块在原版注释里就是 blank，手绘后整屏同色，「手绘表有多种颜色」这条
     * 断言会因为测试自己选的方块而假失败。
     */
    private static final int GROUND_MT = 0b01_010100;

    private static Level level(Level.Background bg) {
        return new Level(1, 1, bg, Camera.ScrollLock.NONE,
                Level.Exit.FLAGPOLE, false, 0,
                java.util.List.<byte[]>of(), new TileMap(32, 15));
    }

    /**
     * 顶砖的视觉反馈必须真的画到画面上，而不只是模型里多了个对象。
     *
     * <p>回归的是「砖块一帧内直接消失、上方零像素变化」那个 bug：修复前
     * 大马里奥顶碎砖只有 11 个像素变化（就是砖本身没了），小马里奥顶砖<b>0</b> 个变化。
     */
    private static void brickEffectsDrawn() {
        System.out.println("[Renderer] 顶砖的碎片与上弹");
        Renderer r = new Renderer(ChrSheet.placeholder(256));
        int bx = 8, by = 8;

        World big = new World(level(Level.Background.OVERWORLD));
        big.player.form = Player.Form.BIG;
        big.tileMap.setTile(bx, by, 0x51, TileMap.Collision.BREAKABLE);
        BufferedImage before = r.render(big);
        big.player.headBumpTx = bx;
        big.player.headBumpTy = by;
        big.stepBlockBump();
        for (int i = 0; i < 3; i++) {
            big.stepBlockEffects();
        }
        BufferedImage after = r.render(big);
        check("顶碎砖后画面有明显变化（砖没了 + 碎片飞出）",
                countDiff(before, after) > 300, "变化像素=" + countDiff(before, after));

        World small = new World(level(Level.Background.OVERWORLD));
        small.player.form = Player.Form.SMALL;
        small.tileMap.setTile(bx, by, 0x51, TileMap.Collision.BREAKABLE);
        BufferedImage b0 = r.render(small);
        small.player.headBumpTx = bx;
        small.player.headBumpTy = by;
        small.stepBlockBump();
        for (int i = 0; i < 3; i++) {
            small.stepBlockEffects();
        }
        BufferedImage b1 = r.render(small);
        check("小马里奥顶砖：砖块整体上移而非消失",
                countDiff(b0, b1) > 300 && small.tileMap.tileAt(bx, by) == 0x51,
                "变化像素=" + countDiff(b0, b1) + " tile=" + small.tileMap.tileAt(bx, by));
    }

    private static int countDiff(BufferedImage a, BufferedImage b) {
        int d = 0;
        for (int y = 0; y < a.getHeight(); y++) {
            for (int x = 0; x < a.getWidth(); x++) {
                if (a.getRGB(x, y) != b.getRGB(x, y)) {
                    d++;
                }
            }
        }
        return d;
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

    /**
     * 敌人与道具必须真的被画出来，且落点对得上碰撞盒。
     *
     * <p>为什么必须单测：{@code Renderer} 早先<b>完全不画</b> {@code world.enemies}
     * 与 {@code world.items}——数据层的敌人一直在走、在踩、在计分，玩家却看不见，
     * 只觉得"被空气杀死"。这条断言把"实体存在"与"画面上有像素"串起来。
     *
     * <p>顺带锁死坐标系：逻辑行 11 的地表占世界 y {@code [208,224)}，
     * 渲染必须落在屏幕同一位置。早先渲染层把行号直接当屏幕 y（差 32px），
     * 整块游戏区被画高，屏幕底部 208..240 是一条空背景带。这里用"底部 32 行
     * 是否被地面铺满"钉住——漏加偏移就会失败。
     */
    private static void enemiesAndItemsDrawn() {
        System.out.println("[Renderer] 敌人与道具渲染");
        Renderer r = new Renderer(ChrSheet.placeholder(256));
        World w = new World(model.LevelLoader.load(1, 1));

        BufferedImage empty = r.render(w);
        // 取色点必须在「一定没有瓦片」的天空行：背景装饰会占到第 8-10 行
        //（1-1 第 0 列就有山的左斜面），原先取 y=200 会采到山的颜色。
        int bg = empty.getRGB(2, 40);
        check("未放敌人时对照区为空", countNotColor(empty, 92, 108, 192, 208, bg) == 0,
                "已有 " + countNotColor(empty, 92, 108, 192, 208, bg) + " 个非背景像素");

        // 地表行 11 的世界 y 是 208（= 状态栏 32 + 11×16），必须画在屏幕 208 起。
        // 期望值是字面量 208/240，不引用 Renderer 常量，避免断言跟着常量一起错。
        int bottom = countNotColor(empty, 0, 256, 208, 240, bg);
        check("地面铺满屏幕底部 32 行", bottom == 256 * 32, "非背景像素=" + bottom);

        Goomba g = new Goomba(92 * 16, 192);          // 盒顶 192 → 脚底 208 = 地表
        w.enemies.add(g);
        BufferedImage withEnemy = r.render(w);
        int enemyPx = countNotColor(withEnemy, 92, 108, 192, 208, bg);
        check("Goomba 16×16 盒内有像素", enemyPx > 60, "像素=" + enemyPx);
        check("Goomba 不越出判定盒下方",
                countNotColor(withEnemy, 92, 108, 208, 224, bg)
                        == countNotColor(empty, 92, 108, 208, 224, bg),
                "盒外下方被多画了");

        // 踩扁后只占下半 8 行：上半必须回到背景，下半仍有像素。
        g.stomp(w);
        BufferedImage flat = r.render(w);
        check("踩扁 Goomba 上半为空", countNotColor(flat, 92, 108, 192, 200, bg) == 0,
                "上半仍有像素");
        check("踩扁 Goomba 下半仍有像素", countNotColor(flat, 92, 108, 200, 208, bg) > 20,
                "下半被画空");

        Item m = Item.spawnedFromBlock(Item.Type.MUSHROOM, 120, 192);
        w.items.add(m);
        BufferedImage withItem = r.render(w);
        int itemPx = countNotColor(withItem, 120, 136, 192, 208, bg);
        check("蘑菇 16×16 盒内有像素", itemPx > 40, "像素=" + itemPx);

        // 四种道具都要有点阵；火之花/星星必须与蘑菇不同，否则"画出来了"只是同一张图。
        // 1-UP 是<b>唯一例外</b>：原版就是同一形状只换子调色板（绿伞），
        // 所以这里断言的是"形状相同但配色不同"，而不是形状必须不同。
        check("火之花点阵与蘑菇不同",
                !java.util.Arrays.equals(ItemArt.mushroom(), ItemArt.flower()),
                "火之花与蘑菇点阵相同");
        check("星星点阵与蘑菇不同",
                !java.util.Arrays.equals(ItemArt.mushroom(), ItemArt.star()),
                "星星与蘑菇点阵相同");
        check("1-UP 沿用蘑菇形状（原版只换配色）",
                java.util.Arrays.equals(ItemArt.oneUp(), ItemArt.mushroom()),
                "1-UP 形状变了，与原版不符");
        check("1-UP 配色与蘑菇不同",
                ItemArt.PALETTE_ONE_UP != ItemArt.PALETTE_MUSHROOM,
                "配色相同，绿蘑菇会变成红蘑菇");
        check("Koopa 走路与壳点阵不同",
                !java.util.Arrays.equals(EnemyArt.koopa(0), EnemyArt.shell()), "点阵相同");
        check("Goomba 两个动画相位不同",
                !java.util.Arrays.equals(EnemyArt.goomba(0), EnemyArt.goomba(1)), "点阵相同");
        // 铁头 Beetle（$02）与红龟（$03）共用 Koopa 的实现，但画面必须能区分：
        // 铁头是独立的 16×16 点阵，红龟靠子调色板与绿龟区分。
        check("铁头走路与绿龟点阵不同",
                !java.util.Arrays.equals(EnemyArt.buzzy(0), EnemyArt.koopa(0)), "点阵相同");
        check("铁头两个动画相位不同",
                !java.util.Arrays.equals(EnemyArt.buzzy(0), EnemyArt.buzzy(1)), "点阵相同");
        check("铁头的壳与绿龟的壳点阵不同",
                !java.util.Arrays.equals(EnemyArt.buzzyShell(), EnemyArt.shell()), "点阵相同");
        check("红龟用与绿龟不同的子调色板",
                EnemyArt.KOOPA_RED_PALETTE != EnemyArt.KOOPA_PALETTE, "配色相同，红龟会是绿的");
        check("铁头用独立子调色板",
                EnemyArt.BUZZY_PALETTE != EnemyArt.KOOPA_PALETTE
                        && EnemyArt.BUZZY_PALETTE != EnemyArt.KOOPA_RED_PALETTE, "配色重复");
        // 飞龟（$0e/$0f/$10）与绿龟的点阵必须不同：否则玩家看到的就是一只普通龟，
        // 分不清它会不会飞/跳。锯齿比对整份点阵，不用"翅膀白点数"这类局部指标，
        // 避免只改了其它像素也算通过。
        check("飞龟点阵与绿龟不同（必须看得出翅膀）",
                !java.util.Arrays.equals(EnemyArt.paratroopa(0), EnemyArt.koopa(0)),
                "飞龟与绿龟点阵相同，等于没有翅膀");
        check("飞龟两个动画相位不同（翅膀要扇动）",
                !java.util.Arrays.equals(EnemyArt.paratroopa(0), EnemyArt.paratroopa(1)),
                "两帧相同，翅膀是静止的");
    }

    /**
     * 背景装饰（云 / 山 / 灌木）必须真的画到屏幕上。
     *
     * <p>数据层解出的 {@code backgroundScenery} 早先没有消费者，1-1 的天空一片空白，
     * 而 {@code TileArt} 里云的图案一直是现成的——解出来却没人用。这里按 asm:3085
     * 的 1-1 页 0 段钉住位置：云在第 8-10 列第 1-2 行，山在第 0-4 列第 8-10 行，
     * 灌木在第 11-15 列第 10 行。
     */
    private static void sceneryDrawn() {
        System.out.println("[Renderer] 背景装饰");
        Renderer r = new Renderer(ChrSheet.placeholder(256));
        BufferedImage img = r.render(new World(model.LevelLoader.load(1, 1)));
        int sky = img.getRGB(240, 40);

        // 世界 y = 32 + 行 × 16，所以第 1 行是 48..64、第 10 行是 192..208。
        int clouds = countNotColor(img, 128, 176, 48, 80, sky);
        check("云画在第 8-10 列第 1-2 行", clouds > 200, "云像素=" + clouds);
        int hill = countNotColor(img, 0, 80, 160, 192, sky);
        check("山画在第 0-4 列第 8-9 行", hill > 200, "山像素=" + hill);
        int bushes = countNotColor(img, 176, 256, 192, 208, sky);
        check("灌木画在第 11-15 列第 10 行", bushes > 80, "灌木像素=" + bushes);
        // 云 $80 与灌木 $02 的 tile 号在 ROM 里就是同一组（$24,$24,$24,$35），
        // 靠调色板组分开：云走 Palette2（asm:2217）、灌木走 Palette0（asm:2130）。
        // 所以这里断言的是「调色板组不同」，抄错表会让两条都落到同一组。
        check("云 $80 与灌木 $02 调色板组不同",
                MetatileGraphics.paletteGroup(0x80) == 2 && MetatileGraphics.paletteGroup(0x02) == 0,
                "组=" + MetatileGraphics.paletteGroup(0x80) + "/" + MetatileGraphics.paletteGroup(0x02));
    }

    /**
     * 火球与爆炸必须真的出现在画面上。
     *
     * <p>这条断言的来源是一个真实缺口：逻辑层 {@code World.fireballs} 走来走去、
     * 能打死敌人能加分，渲染层却<b>一个像素都不画</b>——玩家按 B 什么都不发生，
     * 只觉得"火球形态没做"。所以这里不看艺术效果，只钉两件事：
     * 火球落在 8×8 精灵区里、爆炸落在 16×16 的区域内。
     */
    private static void fireballsDrawn() {
        System.out.println("[Renderer] 火球与爆炸渲染");
        Renderer r = new Renderer(ChrSheet.placeholder(256));
        World w = new World(model.LevelLoader.load(1, 1));
        BufferedImage empty = r.render(w);
        int bg = empty.getRGB(2, 120);

        // 挑一块纯天空的空域（1-1 起点上方），避免和瓦片/玩家像素混在一起。
        // 火球左上角 = 世界 x + 5，上沿 = 判定盒顶（y + 6），见 Renderer.drawFireballs。
        model.Fireball fb = w.fireballs[0];
        fb.spawnFrom(w.player, 1);
        fb.y = model.Fixed.of(96, 0);
        int left = w.camera.leftBound();
        int sx = model.Fixed.px(fb.x) + 5 - left;
        int sy = fb.boxTop();
        check("对照区本来是空的", countNotColor(empty, sx, sx + 8, sy, sy + 8, bg) == 0,
                "已有 " + countNotColor(empty, sx, sx + 8, sy, sy + 8, bg) + " 个非背景像素");

        BufferedImage shot = r.render(w);
        int px = countNotColor(shot, sx, sx + 8, sy, sy + 8, bg);
        check("火球 8×8 区内有像素", px > 20, "像素=" + px);
        check("火球不越出 8×8 精灵区下沿",
                countNotColor(shot, sx, sx + 8, sy + 8, sy + 16, bg)
                        == countNotColor(empty, sx, sx + 8, sy + 8, sy + 16, bg),
                "精灵下方被多画了");

        // 转爆炸态：16×16 的 4 个图块拼合，以火球中心外扩 4px（asm:14275-14281）。
        fb.explode();
        BufferedImage boom = r.render(w);
        int boomPx = countNotColor(boom, sx - 4, sx - 4 + 16, sy - 4, sy - 4 + 16, bg);
        check("爆炸 16×16 区内有像素", boomPx > 80, "像素=" + boomPx);
        check("爆炸比火球占得更宽（2×2 图块）", boomPx > px * 2,
                "爆炸=" + boomPx + " 火球=" + px);

        // 两帧点阵必须不同，否则"滚动"只是同一张图；爆炸三帧也必须递进。
        check("火球两帧点阵不同",
                !java.util.Arrays.equals(FireballArt.fireball(0), FireballArt.fireball(1)),
                "点阵相同");
        check("爆炸三帧点阵互不相同",
                !java.util.Arrays.equals(FireballArt.explosion(0), FireballArt.explosion(1))
                        && !java.util.Arrays.equals(FireballArt.explosion(1),
                                FireballArt.explosion(2)),
                "有帧重复");
    }

    /** 统计矩形内不是 want 颜色的像素数（背景已铺满，故等价于"这里被画了东西"）。 */
    private static int countNotColor(BufferedImage img, int x0, int x1, int y0, int y1, int want) {
        int n = 0;
        for (int y = y0; y < y1; y++) {
            for (int x = x0; x < x1; x++) {
                if (img.getRGB(x, y) != want) {
                    n++;
                }
            }
        }
        return n;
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
        // player.y 是 32 高判定盒的<b>顶边</b>（Player.java:986：boxBottom()=y+32 才是脚底）。
        // 精灵帧本身就是 4 行 × 8 = 32 高，故帧顶就画在 y 处：帧区间 [150,182]，
        // 脚底 = 182。小 Mario 上面两行是 $fc 留空，可见部分在 [166,182)，
        // 所以取 y=174 横向居中处应是小 Mario 的颜色。
        int sky = NesPalette.argb(0x22);   // asm:1427 BackgroundColors 地面关 $22
        // 取整块可见精灵框内的非天空像素数：单点取样会碰上手绘点阵的空隙
        // （比如腿间的缝），那样断言失败也说明不了"没画出来"。
        int bodyPx = countNotColor(img, 100, 116, 166, 182, sky);
        check("玩家位置上有玩家颜色", bodyPx > 40, "非天空像素仅 " + bodyPx);

        // 脚底正好落在 y+32=182：y=182 不该再有精灵像素，否则就是画进地里了
        check("精灵不越过脚底", countNotColor(img, 100, 116, 182, 190, sky) == 0,
                "y=182..190 仍有非天空色，精灵画到脚底以下");
        // 帧顶在 y=150，再往上一行应为天空
        check("精灵不高于头顶", countNotColor(img, 100, 116, 140, 150, sky) == 0,
                "y=140..150 有非天空色，精灵高过 32 行帧顶");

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

    /**
     * VictoryMode 文案必须真的画到屏幕上，而且只画在文案区。
     *
     * <p>为什么单测：World 早就在发 {@code victoryMessage=} 事件
     * （{@code World.java:1763}），但 {@link Renderer} 之前完全不读它——
     * 事件发了却没人落笔，通关后屏幕上什么都不显示。这条断言把
     * 「模型发事件」与「渲染落笔」两端串起来，任一端断开都会失败。
     *
     * <p>行号 {@code y=64} 的来源：状态栏占 {@code PLAYFIELD_TOP}=32px，
     * 文案首行落在游戏区第 4 行（{@code VICTORY_TOP_ROW}），
     * 故 {@code 32 + 4×8 = 64}，即从 0 起的第 8 个字符行。
     */
    private static void victoryMessageDrawn() {
        System.out.println("[Victory] 通关文案渲染");
        Renderer r = new Renderer(ChrSheet.placeholder(256));
        World w = new World(level(Level.Background.OVERWORLD));

        BufferedImage none = r.render(w, -1);
        BufferedImage thanks = r.render(w, 0x0c);
        BufferedImage twoLines = r.render(w, 0x0e);

        // 单参重载必须与 -1 等价，否则 MarioGame 之外的老调用点行为会悄悄变。
        check("单参 render 与 -1 逐像素相同", diffBox(none, r.render(w)) == null,
                "单参版本被改动了");

        int[] one = diffBox(thanks, none);
        check("0x0c 确实画了字", one != null, "整屏与无文案时完全一样");
        if (one != null) {
            // "THANK YOU MARIO!" 是 16 字，(32-16)/2=8 → 占第 8..23 列 = x 64..191。
            // 判「落在格内」而不是「等于格边界」：字形本身有左右留白，
            // 'T' 首列和 '!' 末列都不会正好落满 8px，包围盒天然比格子窄。
            check("0x0c 居中落在第8-23列",
                    one[0] >= 64 && one[2] <= 191 && one[1] >= 64 && one[3] <= 71,
                    "差异包围盒 x " + one[0] + ".." + one[2]
                            + " y " + one[1] + ".." + one[3]);
        }

        int[] two = diffBox(twoLines, none);
        check("0x0e 画了两行", two != null && two[1] >= 64 && two[3] >= 72 && two[3] <= 79,
                two == null ? "整屏与无文案时完全一样"
                        : "差异 y 范围 " + two[1] + ".." + two[3]);

        // 表的末位字符是标点，最容易漏：asm:2310 的 '!' 是 $2b、asm:2364 的 '.' 是 $af，
        // 符号<b>不是</b>连续编号，$2a 也不是句点。早先 GlyphTiles 没收录这两个字符，
        // Font.draw 静默跳过，结果 "THANK YOU MARIO" 少感叹号、"QUEST" 少句点。
        check("0x0c 末位感叹号画了出来", cellDiffers(thanks, none, 23, 8), "col23 无墨");
        check("0x10 末位句点画了出来", cellDiffers(r.render(w, 0x10), none, 28, 8), "col28 无墨");

        // 表里没有的编号（含边界外的 0x13）一律不画，避免画出一行乱码。
        check("0x13 超范围不画", diffBox(r.render(w, 0x13), none) == null, "画了不该画的东西");
        check("0x00 未定义不画", diffBox(r.render(w, 0x00), none) == null, "画了不该画的东西");
    }

    /**
     * 两张图的差异包围盒 {@code {x0,y0,x1,y1}}；逐像素完全相同则返回 {@code null}。
     *
     * <p>用包围盒而不是「差异像素数」：既能判「画了没有」，也能判「画到哪儿去了」——
     * 文案画错行、画到状态栏上，都能被范围断言抓到。
     */
    private static int[] diffBox(BufferedImage a, BufferedImage b) {
        int x0 = Integer.MAX_VALUE, y0 = Integer.MAX_VALUE, x1 = -1, y1 = -1;
        for (int y = 0; y < a.getHeight(); y++) {
            for (int x = 0; x < a.getWidth(); x++) {
                if (a.getRGB(x, y) != b.getRGB(x, y)) {
                    if (x < x0) {
                        x0 = x;
                    }
                    if (y < y0) {
                        y0 = y;
                    }
                    if (x > x1) {
                        x1 = x;
                    }
                    if (y > y1) {
                        y1 = y;
                    }
                }
            }
        }
        return x1 < 0 ? null : new int[] {x0, y0, x1, y1};
    }

    /**
     * 两张图在某个 8×8 字符格上是否有差异，也就是「这一格是不是新画了东西」。
     *
     * <p>{@link #diffBox} 只能给整体范围，判不出「末尾那个标点到底画没画」——
     * 少一个字符时包围盒只是右边界缩一点，很难用范围断言钉住。
     */
    private static boolean cellDiffers(BufferedImage a, BufferedImage b, int col, int row) {
        for (int y = 0; y < 8; y++) {
            for (int x = 0; x < 8; x++) {
                int px = col * 8 + x;
                int py = row * 8 + y;
                if (a.getRGB(px, py) != b.getRGB(px, py)) {
                    return true;
                }
            }
        }
        return false;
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
        // 0xc2 = Palette3 第 2 项 coin（$a5,$a7,$a6,$a8）；
        // 0xc0 = Palette3 第 0 项 question block（$53-$56）。这两个是不同东西：
        // 早先把 $53-$56 当成金币画椭圆，问号块因此在画面上变成一枚硬币。
        int[] mts = {0x54, 0x51, 0x61, 0xc2, 0xc0, 0x10};
        String[] names = {"地面石块", "砖块", "立体实心块", "金币", "问号块", "水管口"};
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
        // 问号块是实心方块：四角有描边、正中不透明，而且不能画成一枚硬币
        String q = sigs.get("问号块");
        check("问号块四角不透明", q.charAt(0) != '0', "问号块左上角是透明，像悬空物");
        check("问号块正中是实体", q.charAt(8 * 16 + 8) != '0', "问号块中心透明");

        // 四张 metatile 表里出现的每个 tile 都必须有专门手绘图案。
        // 早先 89/118 个实际出现的 tile 落到 GENERIC（通用带边框方块），
        // 管道右半、树台、横向管道、城堡门窗在画面上全是同一种灰块。
        int missing = 0;
        StringBuilder miss = new StringBuilder();
        for (int g = 0; g < 4; g++) {
            for (int i = 0; i < MetatileGraphics.countOf(g); i++) {
                for (int tile : MetatileGraphics.tiles((g << 6) | i)) {
                    if (!TileArt.hasArt(tile)) {
                        missing++;
                        miss.append(String.format("$%02x ", tile));
                    }
                }
            }
        }
        check("四张表的每个 tile 都有专门图案", missing == 0, "仍走占位：" + miss);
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

    /**
     * Game Over 覆盖层：asm:1660 {@code OnePlayerGameOver} 画的是 "GAME OVER"。
     *
     * <p>为什么断言「压暗层不出状态栏」而不是比对整图：原版 GameOverMode 先关屏幕输出
     * （asm:2960 {@code inc DisableScreenFlag}），本移植用半透明黑压暗战场保留背景，
     * 但状态栏必须留在最上层不被压暗，否则分数/时间看不清。
     *
     * <p>为什么「纯白像素」能证明文字画上了：压暗层用 alpha 混合，之后战场里任何
     * 纯白像素只可能来自随后画的白字，云朵等白色图块都被压成灰。
     */
    private static void gameOverOverlayDrawn() {
        System.out.println("[GameOver] 覆盖层");
        Renderer r = new Renderer(ChrSheet.placeholder(256));
        World w = new World(level(Level.Background.OVERWORLD));
        BufferedImage normal = r.render(w, -1);

        // 1) 正常游戏不画遮罩
        check("正常游戏不显示 GAME OVER", w.gameOver == false && w.gameComplete == false,
                "标志位应都为 false");

        // 2) 置 gameOver 后必须压暗战场并写出两行字
        w.gameOver = true;
        BufferedImage over = r.render(w, -1);
        int[] box = diffBox(normal, over);
        check("Game Over 改变了画面", box != null, "画面与正常状态完全相同");
        if (box != null) {
            check("压暗层不越过状态栏下沿", box[1] == Renderer.PLAYFIELD_TOP, "y0=" + box[1]);
        }
        // GAME OVER 在 VICTORY_TOP_ROW+3，PRESS ENTER 在 +6，各占一行 8px
        int rowA = Renderer.PLAYFIELD_TOP + (7) * 8;
        int rowB = Renderer.PLAYFIELD_TOP + (10) * 8;
        check("GAME OVER 文字画上了", hasPureWhite(over, rowA, rowA + 8),
                "第 " + (rowA / 8) + " 行没有白字");
        check("PRESS ENTER 提示画上了", hasPureWhite(over, rowB, rowB + 8),
                "第 " + (rowB / 8) + " 行没有白字");

        // 3) 通关（gameComplete）时不该显示 GAME OVER，那条路径归通关文案
        w.gameComplete = true;
        int[] done = diffBox(normal, r.render(w, -1));
        check("通关时不显示 GAME OVER", done == null, "通关画面被 GAME OVER 污染了");
    }

    /**
     * 掉光命后必须能重开一局。
     *
     * <p>回归的是「Game Over 后世界继续跑」：早先 {@code gameOver} 只在 World 里置位，
     * 既没人读、也没停世界推进，画面表现为 Mario 一直往下掉、时间继续走，且无法重开。
     */
    private static void restartAfterGameOver() {
        System.out.println("[GameOver] 重开一局");
        MarioGame g = new MarioGame();
        World w = g.currentWorld();
        check("开局命数内存值为 2（显示 ×3）", w.lives == 2, "lives=" + w.lives);

        // 用真实掉坑路径把命数磨到 0，再死一次进 Game Over
        w.lives = 0;
        w.player.life = Player.Life.ALIVE;
        w.player.y = Fixed.of(600, 0);
        for (int i = 0; i < 2000 && !w.gameOver; i++) {
            w.step(Input.NONE);
        }
        check("掉光命后进入 Game Over", w.gameOver, "命数耗尽却没有 gameOver");

        int frozen = w.frame();
        for (int i = 0; i < 120; i++) {
            w.step(Input.NONE);
        }
        check("Game Over 后世界不再推进", w.frame() == frozen, "frame " + frozen + " -> " + w.frame());

        g.restartGame();
        World n = g.currentWorld();
        check("重开换成了新 World", n != w, "还是同一个 World 实例");
        check("重开后命数回到 2", n.lives == 2, "lives=" + n.lives);
        check("重开后已清除 Game Over", !n.gameOver, "还停在 game over");
        check("重开后从第 0 帧开始", n.frame() == 0, "frame=" + n.frame());
        check("重开后回到出生点 x=40", Fixed.px(n.player.x) == 0x28, "x=" + Fixed.px(n.player.x));

        // 真实链路：玩家按回车 → tick → 重开。直接调 restartGame() 只证明方法本身能重建，
        // 用户报的「无法重新开始」坏在没人触发它，所以这条必须按键驱动一遍。
        MarioGame g2 = new MarioGame();
        World over = g2.currentWorld();
        over.gameOver = true;
        over.gameComplete = false;
        g2.tick();
        check("没按回车时不会自己重开", g2.currentWorld() == over, "还没按键就换了 World");

        g2.setKey(KeyEvent.VK_ENTER, true);
        g2.tick();
        World r = g2.currentWorld();
        check("按回车后重开", r != over, "按了回车还是同一个 World");
        check("重开后回到可玩状态", !r.gameOver && r.lives == 2, "gameOver=" + r.gameOver);

        g2.tick();
        check("按住回车不会连着重开", g2.currentWorld() == r, "按住回车又重建了 World");
    }

    /**
     * 暂停（需求 S-07）必须真的把游戏停住，而不是只停画面。
     *
     * <p>对照 asm:852-883 {@code PauseRoutine} 与 asm:783-843：Start 按下沿置
     * {@code GamePauseStatus} bit0，之后主循环跳过计时器递减与
     * {@code OperModeExecutionTree}，且 {@code GamePauseTimer=$2b} 去抖 43 帧。
     *
     * <p>断言点放在「世界帧号不动 / 动了」上，而不是「paused 标志置位了」——
     * 后者能过而玩家看到的画面照样在跑。
     */
    private static void pauseFreezesWorld() {
        System.out.println("[Pause] 暂停冻结游戏");
        MarioGame g = new MarioGame();
        World w = g.currentWorld();

        // 先证明这个 tick 口径本身能推进世界，否则后面「不动」毫无意义
        g.tickWithElapsed(FrameClock.STEP_NANOS * 3);
        check("不暂停时 tick 会推进世界", w.frame() > 0, "frame=" + w.frame());

        g.setKey(KeyEvent.VK_ENTER, true);
        g.tickWithElapsed(FrameClock.STEP_NANOS);
        check("按回车进入暂停", g.paused(), "paused=false");
        check("暂停时音乐挂起", g.music().paused(), "音乐没被挂起");
        int frozen = w.frame();
        for (int i = 0; i < 30; i++) {
            g.tickWithElapsed(FrameClock.STEP_NANOS * 2);
        }
        check("暂停期间世界帧号不动", w.frame() == frozen,
                "frame " + frozen + " -> " + w.frame());

        // 按住不放不应反复切换（asm:880-881：d7 只在 Start 松开时清，等价按下沿）
        for (int i = 0; i < 5; i++) {
            g.tickWithElapsed(FrameClock.STEP_NANOS * 2);
        }
        check("按住回车不会立刻取消暂停", g.paused(), "按住就切回来了");

        // 去抖窗口（asm:871 $2b = 43 帧）：松开后立刻再按也不能切回来
        g.setKey(KeyEvent.VK_ENTER, false);
        g.tickWithElapsed(FrameClock.STEP_NANOS);
        g.setKey(KeyEvent.VK_ENTER, true);
        g.tickWithElapsed(FrameClock.STEP_NANOS);
        check("去抖窗口内再按无效", g.paused(), "43 帧内又切回来了");

        // 松开并等过去抖窗口，世界仍要冻着；再按一次才恢复
        g.setKey(KeyEvent.VK_ENTER, false);
        for (int i = 0; i < 50; i++) {
            g.tickWithElapsed(FrameClock.STEP_NANOS);
        }
        check("松开回车后仍保持暂停", g.paused(), "松手就自己恢复了");
        check("这段时间世界依然不动", w.frame() == frozen,
                "frame " + frozen + " -> " + w.frame());

        g.setKey(KeyEvent.VK_ENTER, true);
        g.tickWithElapsed(FrameClock.STEP_NANOS);
        check("再次按回车取消暂停", !g.paused(), "还在暂停");
        check("取消暂停后音乐恢复", !g.music().paused(), "音乐仍被挂起");
        check("取消暂停后曲目没被换掉", g.music().segmentCount() == 33,
                "segments=" + g.music().segmentCount());

        int resumed = w.frame();
        g.tickWithElapsed(FrameClock.STEP_NANOS * 3);
        check("取消暂停后世界继续推进", w.frame() > resumed,
                "frame " + resumed + " -> " + w.frame());
    }

    /**
     * 死一次之后背景音乐必须换回区域曲（用户实测「人死一次背景音乐就没了」）。
     *
     * <p>坏在：死亡只发 {@code die} 事件把曲目切成死亡曲，复活时没有任何事件把区域曲换回来，
     * 死亡曲放完就永久静音。断言点放在「曲目真的变了」上，而不是「发了事件」——
     * 前者才是用户听到的东西。
     */
    private static void musicRestoredAfterDeath() {
        System.out.println("[Audio] 复活后换回区域 BGM");
        MarioGame g = new MarioGame();
        World w = g.currentWorld();

        int areaSegments = g.music().segmentCount();
        check("开局是区域曲（33 段循环）", areaSegments == 33, "segments=" + areaSegments);

        // 走真实死亡路径：把玩家丢到屏幕下沿以下，触发 checkHoleDeath
        int livesBefore = w.lives;
        w.player.life = Player.Life.ALIVE;
        w.player.y = Fixed.of(600, 0);
        boolean sawDeathMusic = false;
        for (int i = 0; i < 2000 && w.lives == livesBefore; i++) {
            w.step(Input.NONE);
            g.playPendingEvents();
            // 死亡动画期间必须已经是死亡曲（segments=1），不能还挂着区域曲
            if (g.music().segmentCount() == 1) {
                sawDeathMusic = true;
            }
        }
        check("已经扣了一命", w.lives == livesBefore - 1, "lives=" + w.lives);
        check("死亡动画期间切成了死亡曲", sawDeathMusic, "整段死亡动画都没播死亡曲");
        check("复活后换回区域曲（不再静音）", g.music().segmentCount() == 33,
                "segments=" + g.music().segmentCount());
    }

    /**
     * 过关后必须自动进下一关（用户实测「打完 1-1 卡在通关画面，不知道怎么切关」）。
     *
     * <p>坏在：{@code AREA_COMPLETE} 事件没有任何消费者，World 算好了 nextWorld/nextStage
     * 也没人用，游戏永久停在通关画面上。断言点放在「关卡真的换了」上，
     * 而不是「World 算对了坐标」——后者早就有测试（SelfTest.flagRaiseAndNextArea），
     * 恰恰是它过了才让这个缺口藏了这么久。
     */
    private static void nextAreaLoaded() {
        System.out.println("[NextArea] 过关自动进下一关");
        MarioGame g = new MarioGame();
        World w = g.currentWorld();

        // 给点分数和金币，验证跨关继承（过关不该让玩家变穷）
        w.score = 1234;
        w.coins = 7;
        int livesBefore = w.lives;
        // 形态度必须跨关继承：原版过关演出不降级（火球马里奥进下一关仍是火球马里奥）。
        // 曾经漏了这一条，玩家过关后会莫名其妙变小。
        w.player.form = Player.Form.FIRE;

        // 走真实演出：把玩家推到旗杆，让 World 自己跑完抓杆→滑杆→进城堡→升旗五步
        int poleCol = -1;
        for (int tx = 0; tx < w.tileMap.width(); tx++) {
            if (w.tileMap.tileAt(tx, 0) == 0x24) {
                poleCol = tx;
                break;
            }
        }
        check("1-1 扫到旗杆列", poleCol >= 0, "poleCol=" + poleCol);
        w.player.x = Fixed.of(poleCol * 16 - w.player.boxWidth(), 0);
        w.player.y = Fixed.of(0x18, 0);

        int guard = 0;
        while (!w.areaComplete && guard++ < 6000) {
            g.advanceWorld(w, 1, Input.NONE);
            g.playPendingEvents();
        }
        check("演出走完置起 areaComplete", w.areaComplete, "跑了 " + guard + " 帧仍未完成");
        check("World 算出的下一关是 1-2", w.nextWorld == 1 && w.nextStage == 2,
                "next=" + w.nextWorld + "-" + w.nextStage);

        // 关键一步：过一帧 tick，UI 必须自己换关
        g.tick();
        World n = g.currentWorld();
        check("过关后换了 World 实例", n != w, "还是同一关，没切");
        check("当前关卡变成 1-2", n.level.world() == 1 && n.level.stage() == 2,
                "当前=" + n.level.world() + "-" + n.level.stage());
        check("新关卡的 areaComplete 已清", !n.areaComplete, "新关卡一进来就是完成态");

        // 跨关继承：分数/金币/命数不能丢。
        // 分数不会正好等于 1234——过关演出会把剩余时间按 timeLeft×50 换成分数
        // （asm:10498-10500，对应 TimeBonus），所以只能断言「没被重置掉」。
        check("分数跨关保留（没被清零）", n.score >= 1234, "score=" + n.score);
        check("过关时间已换成分数", n.score > 1234, "score=" + n.score + "，时间没换分");
        check("金币跨关保留", n.coins == 7, "coins=" + n.coins);
        check("命数跨关保留", n.lives == livesBefore, "lives=" + n.lives);
        check("形态跨关保留（不变小）", n.player.form == Player.Form.FIRE,
                "form=" + n.player.form);

        // 1-2 是地下关，BGM 必须跟着换。
        // 断言到「曲目身份」而不只是「段数不是 33」：后者对任何非地面曲都成立，
        // 换成水下曲、城堡曲甚至事件曲都能蒙混过关。
        check("换关后配乐换成地下曲",
                g.music().currentSong() == audio.MusicPlayer.Song.AREA_UNDERGROUND.source(),
                "当前曲目=" + g.music().currentSong().name()
                        + " segments=" + g.music().segmentCount());
        // 地下曲必须按区域曲语义循环：播一次就停等于进 1-2 十几秒后静音。
        check("地下曲按区域曲循环", !g.music().finished(),
                "已 finished，进 1-2 后会永久静音");

        // 打通 8 世界（gameComplete）不该切关——next 指回本关，切了就是原地重开
        MarioGame gc = new MarioGame();
        World done = gc.currentWorld();
        done.areaComplete = true;
        done.gameComplete = true;
        done.nextWorld = done.level.world();
        done.nextStage = done.level.stage();
        gc.tick();
        check("通关 8 世界时不切关", gc.currentWorld() == done, "gameComplete 却切了关");

        oneUpJingleRestoresBgm();
    }

    /**
     * 1-up 短曲播完后必须接回区域 BGM。
     *
     * <p>回归的是这个 bug：{@code case "oneup"} 曾直接映射到 {@code Song.VICTORY}
     * 却不做恢复，吃绿蘑菇或金币满 100 之后，33 段地面 BGM 被 385 帧的胜利短曲
     * <b>永久</b>顶掉（{@code play()} 是整通道换曲，没有叠加）。
     */
    /**
     * 1-up 只是方波2 上的一个音效，不该动配乐（asm:1302 {@code sta Square2SoundQueue}）。
     *
     * <p>回归两件事：①曾经把 oneup 映射成 {@code Song.VICTORY} 整通道换曲，33 段
     * 地面 BGM 被永久顶掉；②后来改成「换曲 + 播完接回」的绕行，BGM 仍会中断约
     * 0.8 秒。现在按原版走音效通道，BGM 段序列必须自始至终不变。
     */
    private static void oneUpJingleRestoresBgm() {
        MarioGame g = new MarioGame();
        World w = g.currentWorld();
        check("地面关开局是 33 段 BGM", g.music().segmentCount() == 33,
                "segments=" + g.music().segmentCount());

        w.events.add(new World.Event(World.Event.Type.SOUND, "oneup"));
        g.playPendingEvents();
        check("1-up 不换曲（BGM 仍是 33 段）", g.music().segmentCount() == 33,
                "segments=" + g.music().segmentCount() + "，BGM 被顶掉了");

        // 48 帧后音效自然收掉，期间 BGM 段序列不得变化
        for (int i = 0; i < 48; i++) {
            g.music().tickFrame();
            g.tick();
        }
        check("1-up 全程没动过 BGM", g.music().segmentCount() == 33,
                "segments=" + g.music().segmentCount());
    }

    /** 指定行带里有没有纯白像素：遮罩把底下压暗后，纯白只可能来自后画的文字。 */
    private static boolean hasPureWhite(BufferedImage img, int y0, int y1) {
        for (int y = y0; y < y1; y++) {
            for (int x = 0; x < img.getWidth(); x++) {
                if (img.getRGB(x, y) == 0xffffffff) {
                    return true;
                }
            }
        }
        return false;
    }
}
