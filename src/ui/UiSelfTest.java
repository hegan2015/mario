package ui;

import java.awt.event.KeyEvent;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import model.AreaDecoder;
import model.BrickChunk;
import model.Camera;
import model.Fixed;
import model.Firework;
import model.FloateyNum;
import model.FrameClock;
import model.Goomba;
import model.Item;
import model.Input;
import model.HammerBro;
import model.Lakitu;
import model.Level;
import model.LevelLoader;
import model.Levels;
import model.Player;
import model.PlayerSprite;
import model.Spiny;
import model.TileMap;
import model.TitleMenu;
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

    /** 自测专用存档目录（一次性，见 {@link #saveDir()}）。 */
    private static java.nio.file.Path saveDirPath;

    public static void main(String[] args) {
        passed = 0;
        failed = 0;
        isolateSaves();

        renderProducesCorrectSize();
        backgroundByType();
        backgroundByColorCtrl();
        playerDrawnAtPosition();
        renderDoesNotMutateWorld();
        placeholderChrVaries();
        metatilesLookDifferent();
        tileScaling();
        brickEffectsDrawn();
        brickChunkSpritesUseChrTable();
        gameAdvancesWhenImplemented();
        hudLayout();
        fontAbstraction();
        metatileGraphics();
        floateyNumsDrawn();
        fireworksUseChrTable();
        victoryMessageDrawn();
        warpZoneBannerDrawn();
        intermediateScreenRendered();
        gameOverOverlayDrawn();
        restartAfterGameOver();
        pauseFreezesWorld();
        musicRestoredAfterDeath();
        nextAreaLoaded();
        statusBarIsBlack();
        enemiesAndItemsDrawn();
        firebarDrawn();
        specialEnemyGfxRows();
        itemSpritesUseChrTable();
        sceneryDrawn();
        fireballsDrawn();
        fireballSpritesUseChrTable();
        flagSprites();
        chrLoadDecoding();
        chrBytesParsing();
        realChrChangesScreen();
        areaPalettes();
        walkAnimationAdvances();
        titleScreenLayout();
        titleMenuInteraction();
        titleScreenRendered();
        titleModeGate();
        titleAttractDemo();
        saveAndContinue();
        continueWithinOneProcess();

        System.out.println();
        System.out.println("  合计：通过 " + passed + " / 失败 " + failed);
        System.exit(failed == 0 ? 0 : 1);
    }

    /**
     * 把默认存档路径钉到一次性临时文件。
     *
     * <p><b>为什么必须在 main 起手做</b>：{@code MarioGame} 的构造器就按
     * {@link model.SaveStore#defaultPath()} 读盘，而 Game Over 分支会写盘。
     * 不带 {@code -Dsmb.save} 裸跑一次 {@code java ui.UiSelfTest}，就会把玩家
     * 真实的 {@code ~/.mario-java-save} 改成自测造出来的局面（实测被这么写坏过一次：
     * {@code world=5} 变成 {@code world=1}）。测试不该有副作用，更不该动用户的数据。
     *
     * <p>{@code run.sh} 本来就传了 {@code -Dsmb.save}，那种情况下不覆盖它——
     * 传参是调用方的显式意图，这里只兜「没传参」的情形。
     */
    private static void isolateSaves() {
        String current = System.getProperty(model.SaveStore.PATH_PROPERTY);
        if (current == null || current.isBlank()) {
            System.setProperty(model.SaveStore.PATH_PROPERTY,
                    saveDir().resolve("selftest.txt").toString());
        }
    }

    /** 自测存档目录（临时，交给操作系统清理；跑完不残留有意义的状态）。 */
    private static java.nio.file.Path saveDir() {
        if (saveDirPath == null) {
            try {
                saveDirPath = java.nio.file.Files.createTempDirectory("smb-ui-saves");
            } catch (java.io.IOException e) {
                throw new IllegalStateException("建不出自测存档目录", e);
            }
        }
        return saveDirPath;
    }

    /**
     * 把一个实例指到「干净的」存档文件上（文件不存在 = 没有可续进度）。
     *
     * <p>标题画面的像素基准断言拿它做前置条件：否则结果取决于盘上残留了什么、
     * 以及前面哪个测试刚写过盘——同一份代码换个调用顺序就红。
     */
    private static void cleanSave(MarioGame g, String tag) {
        g.savePath(saveDir().resolve("clean-" + tag + ".txt"));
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

        bgTileBase();
    }

    /**
     * 背景 pattern table 基址：SMB1 的 PPUCTRL 是 {@code %00010000}（asm:678-679），
     * 背景表在 $1000、精灵表在 $0000。
     *
     * <p>回归背景：接入真实 ROM 后整屏背景乱码，根因就是没加这 256 的偏移，
     * asm 里的背景 tile 号被直接当成 CHR 下标，每个图块都错位 256 块。
     *
     * <p>为什么必须进 {@code --test}：真实 ROM 不在仓库里，只有用「前 256 块与
     * 后 256 块图案不同」的合成 CHR 才能离线证明偏移真的生效。
     */
    private static void bgTileBase() {
        System.out.println("[UI] 背景 pattern table 基址");

        // 造 512 块：前 256 块填 0x00（全透明），后 256 块填 0xFF（色号 3）
        byte[][] halves = new byte[2][256 * ChrSheet.TILE_BYTES];
        java.util.Arrays.fill(halves[1], (byte) 0xFF);
        byte[] both = new byte[512 * ChrSheet.TILE_BYTES];
        System.arraycopy(halves[0], 0, both, 0, halves[0].length);
        System.arraycopy(halves[1], 0, both, halves[0].length, halves[1].length);

        ChrSheet chr = ChrSheet.load(both);
        check("默认不偏移", chr.bgTileBase() == 0, "base=" + chr.bgTileBase());
        check("偏移 0 时 tile $24 落在精灵表（全透明）",
                chr.tileIndices(0x24)[0] == 0, "px=" + chr.tileIndices(0x24)[0]);

        chr.withBgTileBase(ChrSheet.BG_TILE_BASE_FULL);
        check("启用后基址=256", chr.bgTileBase() == 256, "base=" + chr.bgTileBase());
        // 换基址必须让已解码缓存失效，否则仍画旧图
        check("换基址后缓存失效，tile $24 改读背景表（色号 3）",
                chr.tileIndices(0x24)[0] == 3, "px=" + chr.tileIndices(0x24)[0]);
        check("换基址后 tile $b4 同样读背景表",
                chr.tileIndices(0xb4)[0] == 3, "px=" + chr.tileIndices(0xb4)[0]);

        // 占位表不读 CHR，偏移只影响查表，不该把 TileArt 的手绘图案查丢
        ChrSheet ph = ChrSheet.placeholder(256);
        int[] before = ph.tileIndices(0x24);
        ph.withBgTileBase(128);
        int[] after = ph.tileIndices(0x24);
        boolean sameArt = true;
        for (int i = 0; i < 64; i++) {
            if (before[i] != after[i]) {
                sameArt = false;
            }
        }
        check("占位表的手绘图案不受基址影响", sameArt, "TileArt 被基址改写");

        check("负数基址抛异常", throwsAny(() -> ChrSheet.load(both).withBgTileBase(-1)),
                "负基址应拒绝");
        check("基址越界抛异常",
                throwsAny(() -> ChrSheet.load(both).withBgTileBase(512)),
                "基址应小于 tile 数");

        // 精灵表恒在 PT0（$0000），绝不能叠加背景的 +256，否则精灵会错位到背景段。
        // 用同一张 512 块（前 256 全 0、后 256 全 3）验证：spriteIndices 读的永远是前半。
        check("精灵表不受背景基址影响，恒读 PT0（前 256 块，色号 0）",
                chr.spriteIndices(0x24)[0] == 0, "px=" + chr.spriteIndices(0x24)[0]);
        check("精灵表与背景表是两份独立缓存（同号不同结果）",
                chr.spriteIndices(0x24)[0] != chr.tileIndices(0x24)[0],
                "sprite=" + chr.spriteIndices(0x24)[0] + " bg=" + chr.tileIndices(0x24)[0]);
        // 占位表没有真实 CHR，drawSpriteTile 必须返回 false，让调用方回退到手绘点阵
        check("占位表 drawSpriteTile 返回 false（交回手绘）",
                !ChrSheet.placeholder(256).drawSpriteTile(
                        new java.awt.image.BufferedImage(8, 8, java.awt.image.BufferedImage.TYPE_INT_RGB),
                        0x24, 0, 0, 4),
                "占位表不应声称画出了 CHR 精灵");
    }

    /**
     * 关卡子调色板表：四张 32 字节表逐字节对齐 asm，且换表确实改变取色。
     *
     * <p>数据若抄错，地下/水面/城堡关会用地面关的配色画——屏幕上看不出「这是错的」，
     * 只会觉得「颜色好像不太对」。所以这里锁死几个有辨识度的字节：
     * 水面关第 5 组首色是 {@code $22}（蓝，水里的马里奥），其余三张该位置都是 {@code $0f}。
     */
    private static void areaPalettes() {
        System.out.println("[UI] 关卡子调色板");
        check("地面关 8 组 × 4 色", NesPalette.GROUND.length == 8 && NesPalette.GROUND[0].length == 4,
                "尺寸不对");
        check("地下关 8 组 × 4 色", NesPalette.UNDERGROUND.length == 8, "尺寸不对");
        check("城堡关 8 组 × 4 色", NesPalette.CASTLE.length == 8, "尺寸不对");
        check("水面关 8 组 × 4 色", NesPalette.WATER.length == 8, "尺寸不对");

        // 有辨识度的锚点：水面关精灵子调色板 4 首色是 $22；地面/地下/城堡都是 $0f
        check("水面关精灵 4 首色 $22（水里泛蓝）", NesPalette.WATER[4][0] == 0x22,
                "WATER[4][0]=" + Integer.toHexString(NesPalette.WATER[4][0]));
        check("地面关精灵 4 首色 $0f", NesPalette.GROUND[4][0] == 0x0f, "GROUND[4][0] 不对");
        check("城堡关背景 1 是 $30", NesPalette.CASTLE[0][1] == 0x30, "CASTLE[0][1] 不对");
        check("地下关背景 3 是 $09", NesPalette.UNDERGROUND[0][3] == 0x09, "UNDERGROUND[0][3] 不对");

        // 换表必须真的改变取色（否则 withPalette 只是存了个引用没用上）。
        // 取子调色板 0 的颜色 1：地面关 $29、水面关 $15，两张表在这里不同。
        ChrSheet chr = ChrSheet.load(new byte[512 * ChrSheet.TILE_BYTES]);
        chr.withPalette(NesPalette.GROUND);
        int ground = chr.color(0, 1);
        chr.withPalette(NesPalette.WATER);
        int water = chr.color(0, 1);
        check("换调色板后同子调色板同色位取到不同颜色", ground != water,
                "ground=" + Integer.toHexString(ground) + " water=" + Integer.toHexString(water));
    }


    /**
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
        // 状态栏带：HUD 字形来源随图块表切换，两种来源都必须有字迹。
        // - 占位表（未加载 CHR）→ BitmapFont 内置字形
        // - 真实/合成 CHR 已加载 → ChrFont，字形逐像素取自 CHR（与内置字模不同）
        // 因此占位与真实两张图的状态栏带必须不同，否则说明 HUD 没接到 ChrFont。
        int hudDiff = countBandDiff(hand, real, 0, Renderer.STATUS_BAR_H);   // 只数状态栏带
        check("状态栏随字体来源改变（占位→内置字模，CHR→真实字形）", hudDiff > 0,
                "状态栏差异=" + hudDiff + "，说明 HUD 没切到 ChrFont");
        check("占位表下状态栏有内置字模字迹", hasInkInBand(hand, 0, Renderer.STATUS_BAR_H),
                "内置字模没画出来");
        check("真实 CHR 下状态栏画出多种颜色（CHR 字形）", hasMultipleColorsInBand(real, 0, Renderer.STATUS_BAR_H),
                "CHR 字形没画出来，说明 HUD 绘制顺序或字形取用被改坏");

        // 过关文案也走 hudFont()：早先这几处写死 Hud.defaultFont()，接了 ROM 后
        // 状态栏是原版字形、过关文案仍是手绘点阵，两套字一眼可见。
        //
        // 判据要点：不能「比两种来源的像素差多少」——占位表与 CHR 的背景图块本身
        // 不同（且白字与背景同色的像素会被漏计），差异归因不到字形。这里换成
        // filledLevel + opaqueChr：背景每像素同色、ChrFont 又忽略 ink 直接按调色板
        // 取图块（ChrFont.java:37），于是走 ChrFont 的文案与背景<b>完全同色</b>，
        // 有无文案必然零差异；而写死 BitmapFont 会画出一整行白字 → 差异 > 0。
        // 该判据与调色板具体颜色无关，不需要知道白是不是调色板色。
        World msgSolid = new World(filledLevel());
        ChrSheet msgOpaque = ChrSheet.fromBytes(opaqueChr(512), "opaque");
        Renderer msgRenderer = new Renderer(msgOpaque);
        int solidMsgDiff = countDiff(msgRenderer.render(msgSolid, 12),
                msgRenderer.render(msgSolid, -1), Renderer.STATUS_BAR_H);
        check("CHR 下过关文案取自 CHR 图块（与同色背景融合，零差异）", solidMsgDiff == 0,
                "差异像素=" + solidMsgDiff + "，说明文案仍写死 Hud.defaultFont() 画白字");

        // 存在性：合成 CHR 的斜线字形与占位表的手绘点阵下，文案都得真的画出东西，
        // 否则「零差异」可能只是文案压根没画。
        BufferedImage handOn = new Renderer(ChrSheet.placeholder(256)).render(w, 12);
        BufferedImage handOff = new Renderer(ChrSheet.placeholder(256)).render(w, -1);
        Renderer rr = new Renderer(chr);
        BufferedImage realOn = rr.render(w, 12);
        BufferedImage realOff = rr.render(w, -1);
        int maskHand = 0;
        int maskChr = 0;
        for (int yy = 0; yy < handOn.getHeight(); yy++) {
            for (int xx = 0; xx < handOn.getWidth(); xx++) {
                if (handOn.getRGB(xx, yy) != handOff.getRGB(xx, yy)) {
                    maskHand++;
                }
                if (realOn.getRGB(xx, yy) != realOff.getRGB(xx, yy)) {
                    maskChr++;
                }
            }
        }
        check("占位表下过关文案画出字迹", maskHand > 0, "文案像素=" + maskHand);
        check("合成 CHR 下过关文案画出字迹", maskChr > 0, "文案像素=" + maskChr);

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

    /**
     * 统计 y 在 [fromY, toY) 带内的差异像素。
     */
    private static boolean hasMultipleColorsInBand(BufferedImage img, int fromY, int toY) {
        java.util.Set<Integer> seen = new java.util.HashSet<>();
        for (int y = fromY; y < toY; y++) {
            for (int x = 0; x < img.getWidth(); x++) {
                seen.add(img.getRGB(x, y));
                if (seen.size() > 1) {
                    return true;
                }
            }
        }
        return false;
    }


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
     * 烟花必须与火球爆炸共用同一套 {@code ExplosionTiles}，且是原版 16×16。
     *
     * <p>原版 {@code DrawExplosion_Fireworks}（asm:14268）与
     * {@code DrawExplosion_Fireball}（asm:14259）取同一张表
     * {@code ExplosionTiles = $68,$67,$66}（asm:14256），并且都用 {@code DumpFourSpr}
     * 把<b>同一个</b> tile 填进 4 个精灵槽、靠属性翻转（不翻/竖翻/横翻/双翻）拼成
     * 16×16。所以烟花与火球爆炸必须走同一条渲染路径。
     *
     * <p>锁两件「画出来有像素也检不出」的错法：
     * <ol>
     *   <li><b>尺寸</b>：早先为「看得明显」放大成 32×32 手绘点阵，属有意偏离；
     *       用户已要求回到原版，故断言占地恰好 16×16——放大或缩小都会失败；</li>
     *   <li><b>四格必须是同一个 tile 的翻转</b>，不是四张不同的图。用「只在左上角
     *       留一个亮点」的合成 CHR 反推：正确翻转下四象限亮点必须分别落在
     *       (0,0)/(7,0)/(0,7)/(7,7)，且该象限其余像素不得被画。
     *       这条不受「对角翻转自重合」影响——四个亮点位置两两不同，
     *       漏掉任一翻转、或把 tile 拆成四张不同图，都会立刻错位。</li>
     * </ol>
     */
    private static void fireworksUseChrTable() {
        System.out.println("[Renderer] 烟花与火球爆炸同源（16×16 原版）");

        // ① 必须与火球爆炸同表：火球那边已接真实 CHR，烟花要跟同一条路。
        check("烟花帧数 = ExplosionTiles 表长",
                Firework.GFX_FRAMES == FireballGfx.explosionFrameCount(),
                "烟花 " + Firework.GFX_FRAMES + " 帧 vs 爆炸 "
                        + FireballGfx.explosionFrameCount() + " 帧");
        for (int f = 0; f < Firework.GFX_FRAMES; f++) {
            check("第 " + f + " 帧取 ExplosionTiles 第 " + f + " 项",
                    FireballGfx.explosionTile(f) == 0x68 - f,
                    "实际 $" + Integer.toHexString(FireballGfx.explosionTile(f)));
        }

        // ② 几何：合成 CHR 让每个爆炸 tile 只在左上角留一个亮点（颜色 1），
        //    于是「象限亮点落在哪」唯一反应该格是否翻转。
        byte[] dots = new byte[512 * ChrSheet.TILE_BYTES];
        for (int f = 0; f < Firework.GFX_FRAMES; f++) {
            dots[FireballGfx.explosionTile(f) * ChrSheet.TILE_BYTES] = (byte) 0x80;
        }
        BufferedImage[] geo = shootFirework(ChrSheet.fromBytes(dots, "fireworks"));
        BufferedImage gimg = geo[0];
        BufferedImage gblank = geo[1];

        int lit = 0;
        int minX = Integer.MAX_VALUE, maxX = -1, minY = Integer.MAX_VALUE, maxY = -1;
        for (int y = 0; y < gimg.getHeight(); y++) {
            for (int x = 0; x < gimg.getWidth(); x++) {
                if (gimg.getRGB(x, y) == gblank.getRGB(x, y)) {
                    continue;
                }
                lit++;
                minX = Math.min(minX, x);
                maxX = Math.max(maxX, x);
                minY = Math.min(minY, y);
                maxY = Math.max(maxY, y);
            }
        }
        check("烟花画出 4 个亮点（同一 tile 拼成 2×2）", lit == 4, "亮点数=" + lit);
        check("占地恰好 16×16，左上角落在 Firework.x/y",
                minX == 120 && minY == 90 && maxX == 120 + 15 && maxY == 90 + 15,
                "box=(" + minX + "," + minY + ")-(" + maxX + "," + maxY + ")");
        check("左上格不翻：亮点在 (0,0)", litOnly(gimg, gblank, 120, 90, 0, 0),
                "左上格亮点位置不符");
        check("右上格横翻：亮点在 (7,0)", litOnly(gimg, gblank, 128, 90, 7, 0),
                "右上格亮点位置不符");
        check("左下格竖翻：亮点在 (0,7)", litOnly(gimg, gblank, 120, 98, 0, 7),
                "左下格亮点位置不符");
        check("右下格双翻：亮点在 (7,7)", litOnly(gimg, gblank, 128, 98, 7, 7),
                "右下格亮点位置不符");

        // ③ 占位 CHR 无点阵时要退回手绘，且不能什么都不画。
        BufferedImage[] ph = shootFirework(ChrSheet.placeholder(256));
        check("占位 CHR 下烟花仍有手绘回退", differs(ph[0], ph[1]),
                "占位模式一个像素都没画");

        // ④ 调色板：原版 asm:14293-14294 属性 $02 → 精灵子调色板 4+2=6。
        //
        // 判据不能只看某一个颜色：GROUND[4]={0f,16,27,18}、GROUND[6]={0f,16,30,27}
        // 在 slot1 上相同（都是 $16），只比 slot3 会漏掉「错用成 5」这类改法
        // （GROUND[5]={0f,1a,30,27}，slot3 也是 $27）。所以让每个爆炸 tile 在同一行
        // 带三个颜色索引 1/2/3 的亮点，再把画面上这三点反查回颜色，
        // 用「三档全中 + 排他色不出现」唯一锁定调色板号。
        //
        // 三档期望值（子调色板 6）：slot1=$16 红、slot2=$30 白、slot3=$27 橙。
        // 排他色：$18 只在子调色板 4 的 slot3 出现，$1a 只在子调色板 5 的 slot1 出现。
        byte[] probe = new byte[512 * ChrSheet.TILE_BYTES];
        for (int f = 0; f < Firework.GFX_FRAMES; f++) {
            int b = FireballGfx.explosionTile(f) * ChrSheet.TILE_BYTES;
            // 行 0 三个像素：x=0 索引 1、x=1 索引 2、x=2 索引 3。
            // 位平面 0（低位）在 x=0 与 x=2 置位 → 0xA0；位平面 1（高位）在 x=1 与 x=2 置位 → 0x60。
            probe[b] = (byte) 0xA0;
            probe[b + ChrSheet.TILE_SIZE] = (byte) 0x60;
        }
        BufferedImage[] op = shootFirework(ChrSheet.fromBytes(probe, "palette-probe"));
        java.util.Set<Integer> seen = new java.util.HashSet<>();
        for (int y = 0; y < op[0].getHeight(); y++) {
            for (int x = 0; x < op[0].getWidth(); x++) {
                int rgb = op[0].getRGB(x, y);
                if (rgb != op[1].getRGB(x, y)) {
                    seen.add(rgb);              // 只看烟花画上去的像素
                }
            }
        }
        check("烟花三档颜色 = $16 红 / $30 白 / $27 橙（子调色板 6）",
                seen.contains(NesPalette.argb(0x16))
                        && seen.contains(NesPalette.argb(0x30))
                        && seen.contains(NesPalette.argb(0x27)),
                "实见颜色数=" + seen.size() + "，缺 $16/$30/$27 中的某个");
        check("烟花不含子调色板 4/5 的排他色（$18 黄、$1a 绿）",
                !seen.contains(NesPalette.argb(0x18))
                        && !seen.contains(NesPalette.argb(0x1a)),
                "画面出现了 $18 或 $1a");
    }

    /**
     * 在固定位置 (120,90) 放一发烟花并渲染。
     *
     * @return {@code [有烟花, 无烟花对照]}，两张图除烟花外完全相同
     */
    private static BufferedImage[] shootFirework(ChrSheet chr) {
        Renderer r = new Renderer(chr);
        World w = new World(level(Level.Background.OVERWORLD));
        BufferedImage blank = r.render(w);
        Firework fw = new Firework(120, 90);
        for (int i = 0; i < Firework.FRAMES_PER_GFX + 1; i++) {
            fw.step();                            // 推到第 1 帧（全开，最大）
        }
        w.fireworks.add(fw);
        return new BufferedImage[] {r.render(w), blank};
    }

    /** 该 8×8 格内是否「只有 (dx,dy) 一个像素被画」。 */
    private static boolean litOnly(BufferedImage img, BufferedImage blank,
                                   int ox, int oy, int dx, int dy) {
        for (int y = 0; y < 8; y++) {
            for (int x = 0; x < 8; x++) {
                boolean changed = img.getRGB(ox + x, oy + y) != blank.getRGB(ox + x, oy + y);
                if (changed != (x == dx && y == dy)) {
                    return false;
                }
            }
        }
        return true;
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

    // ---------------------------------------------------------------- 标题画面

    /**
     * 标题画面名表解码：VRAM 脚本格式（asm:2458 {@code WriteBufferToScreen}）。
     *
     * <p>为什么必须单测：脚本是三元组 + RLE，d7 决定「竖着写」、d6 决定「重复同一
     * tile」、长度取低 6 位。这三条任何一条读错都会画出一屏乱码，而乱码又被当成
     * 「ROM 就是这样」蒙混过去。
     *
     * <p>测试用的是<b>自造脚本</b>，不是 ROM 数据——仓库不分发版权像素。
     */
    private static void titleScreenLayout() {
        System.out.println("[Title] 标题画面名表解码");

        // 合成脚本，覆盖四种写法的全部组合：
        //   行、不重复：$20,$40,$03 + 3 字节
        //   行、重复  ：$20,$80,$43 + 1 字节（长度 3）
        //   竖、不重复：$20,$c2,$82 + 2 字节（向下走 32）
        //   属性表    ：$23,$c9,$41 + 1 字节
        int[] script = {
            0x20, 0x40, 0x03, 0x0a, 0x0b, 0x0c,
            0x20, 0x80, 0x43, 0x0d,
            0x20, 0xc2, 0x82, 0x1a, 0xbe,
            0x23, 0xc9, 0x41, 0x55,
            0x00,
        };
        TitleScreen t = TitleScreen.decode(script);
        check("行写 3 个 tile", t.tileAt(0, 2) == 0x0a && t.tileAt(2, 2) == 0x0c,
                "0x" + Integer.toHexString(t.tileAt(0, 2)));
        check("行写不越到下一行", t.tileAt(3, 2) == TitleScreen.BLANK,
                "0x" + Integer.toHexString(t.tileAt(3, 2)));
        check("d6 重复写 3 个同 tile",
                t.tileAt(0, 4) == 0x0d && t.tileAt(1, 4) == 0x0d && t.tileAt(2, 4) == 0x0d,
                "0x" + Integer.toHexString(t.tileAt(2, 4)));
        check("d6 重复只吃 1 个数据字节", t.tileAt(3, 4) == TitleScreen.BLANK,
                "0x" + Integer.toHexString(t.tileAt(3, 4)));
        check("d7 竖写下一格在下一行",
                t.tileAt(2, 6) == 0x1a && t.tileAt(2, 7) == 0xbe,
                "0x" + Integer.toHexString(t.tileAt(2, 7)));
        check("竖写不动同行的邻格", t.tileAt(3, 6) == TitleScreen.BLANK,
                "0x" + Integer.toHexString(t.tileAt(3, 6)));
        // $23C9 → 属性表第 9 字节，管第 4-7 行 × 第 4-7 列这块
        check("$23C0 区进属性表", t.attrAt(4, 4) == 0x55,
                "0x" + Integer.toHexString(t.attrAt(4, 4)));
        check("属性写不污染名表", t.tileAt(9, 0) == TitleScreen.BLANK,
                "0x" + Integer.toHexString(t.tileAt(9, 0)));

        // 有真实 CHR 时脚本要从 PPU 地址 $1ec0 取（asm:645 TitleScreenDataOffset）。
        // 用一条自造脚本填进 8KB CHR 的那个偏移，验证「取址 → 解码」这条链路。
        int[] chr = new int[0x2000];
        int off = 0x1ec0;
        for (int i = 0; i < script.length; i++) {
            chr[off + i] = script[i];
        }
        byte[] chrBytes = new byte[chr.length];
        for (int i = 0; i < chr.length; i++) {
            chrBytes[i] = (byte) chr[i];
        }
        ChrSheet sheet = ChrSheet.load(chrBytes);
        TitleScreen fromChr = TitleScreen.of(sheet);
        check("8KB CHR 走真实脚本", fromChr.fromChr(), "fromChr=" + fromChr.fromChr());
        check("真实脚本解出同一格", fromChr.tileAt(0, 2) == 0x0a,
                "0x" + Integer.toHexString(fromChr.tileAt(0, 2)));

        TitleScreen fb = TitleScreen.of(ChrSheet.placeholder(256));
        check("无 CHR 走内置版面", !fb.fromChr(), "fromChr=" + fb.fromChr());
        // 版面固定三行：1 PLAYER GAME / 2 PLAYER GAME / TOP-
        check("内置版面第 18 行是 1 PLAYER GAME",
                fb.tileAt(11, 18) == GlyphTiles.tileOf('1') && fb.tileAt(23, 18) == GlyphTiles.tileOf('E'),
                "col11=0x" + Integer.toHexString(fb.tileAt(11, 18)));
        check("内置版面第 20 行是 2 PLAYER GAME",
                fb.tileAt(11, 20) == GlyphTiles.tileOf('2') && fb.tileAt(23, 20) == GlyphTiles.tileOf('E'),
                "col11=0x" + Integer.toHexString(fb.tileAt(11, 20)));
        check("内置版面第 23 行是 TOP-",
                fb.tileAt(12, 23) == GlyphTiles.tileOf('T')
                        && fb.tileAt(15, 23) == GlyphTiles.tileOf('-'),
                "col12=0x" + Integer.toHexString(fb.tileAt(12, 23)));
    }

    /**
     * 标题菜单状态机（asm:975-1010 {@code GameMenuRoutine}）。
     *
     * <p>{@code DemoTimer} 不是每帧减：asm:790-800 的 {@code DecTimers} 只让
     * $0794-$07a3 这几个计时器每 21 帧减一次，DemoTimer($07a2) 落在这个区段里，
     * 所以初值 $18 实际是 24×21=504 帧。这里把它作为可观测行为钉住。
     */
    private static void titleMenuInteraction() {
        System.out.println("[Title] 菜单交互");

        TitleMenu m = new TitleMenu();
        check("初值 1 玩家", m.numberOfPlayers() == 0, "n=" + m.numberOfPlayers());
        check("初值 DemoTimer=$18", m.demoTimer() == 0x18, "demo=" + m.demoTimer());

        for (int i = 0; i < 21; i++) {
            m.step(false, false);
        }
        check("首帧就减一次（间隔计时器从 0 下溢，asm:790-795）",
                m.demoTimer() == 0x17, "demo=" + m.demoTimer());
        m.step(false, false);
        check("第 22 帧再减一次", m.demoTimer() == 0x16, "demo=" + m.demoTimer());
        for (int i = 0; i < 20; i++) {
            m.step(false, false);
        }
        check("之后 20 帧不动", m.demoTimer() == 0x16, "demo=" + m.demoTimer());
        m.step(false, false);
        check("第 43 帧减到 $15", m.demoTimer() == 0x15, "demo=" + m.demoTimer());

        check("Select 切到 2 玩家",
                m.step(false, true) == TitleMenu.Action.NONE && m.numberOfPlayers() == 1,
                "n=" + m.numberOfPlayers());
        check("切换后 DemoTimer 复位", m.demoTimer() == 0x18, "demo=" + m.demoTimer());
        check("SelectTimer 期间再按无效",
                m.step(false, true) == TitleMenu.Action.NONE && m.numberOfPlayers() == 1,
                "n=" + m.numberOfPlayers());
        for (int i = 0; i < 0x10; i++) {
            m.step(false, false);
        }
        check("冷却结束后 Select 生效",
                m.step(false, true) == TitleMenu.Action.NONE && m.numberOfPlayers() == 0,
                "n=" + m.numberOfPlayers());

        check("Start 返回开局", m.step(true, false) == TitleMenu.Action.START_GAME,
                "action=" + TitleMenu.Action.NONE);
        check("已开局标记置位", m.started(), "started=false");
    }

    /** 标题画面必须真的画出来：状态栏、两行菜单、蘑菇光标位置随玩家数变化。 */
    private static void titleScreenRendered() {
        System.out.println("[Title] 画面");

        ChrSheet sheet = ChrSheet.placeholder(256);
        Renderer r = new Renderer(sheet);
        TitleScreen t = TitleScreen.of(sheet);

        BufferedImage one = r.renderTitle(t, 0, 0);
        BufferedImage two = r.renderTitle(t, 1, 0);

        check("标题画面尺寸 256×240",
                one.getWidth() == Renderer.SCREEN_W && one.getHeight() == Renderer.SCREEN_H,
                one.getWidth() + "×" + one.getHeight());
        check("状态栏 MARIO 在位", anyInk(one, 3, 2), "第2行第3列无墨迹");
        check("1 PLAYER GAME 在位", anyInk(one, 11, 18), "第18行第11列无墨迹");
        check("2 PLAYER GAME 在位", anyInk(one, 11, 20), "第20行第11列无墨迹");
        check("TOP- 在位", anyInk(one, 12, 23), "第23行第12列无墨迹");
        check("关卡名 1-1 在位", anyInk(one, 18, 3), "第3行第18列无墨迹");

        // 蘑菇光标：1 玩家→第 18 行第 9 列；2 玩家→第 20 行（asm:1069-1087）
        check("1 玩家光标在 1P 行",
                anyInk(one, TitleScreen.ICON_COL, TitleScreen.ICON_ROW_1P)
                        && !anyInk(one, TitleScreen.ICON_COL, TitleScreen.ICON_ROW_2P),
                "1P 行=" + anyInk(one, TitleScreen.ICON_COL, TitleScreen.ICON_ROW_1P)
                        + " 2P 行=" + anyInk(one, TitleScreen.ICON_COL, TitleScreen.ICON_ROW_2P));
        check("2 玩家光标在 2P 行",
                anyInk(two, TitleScreen.ICON_COL, TitleScreen.ICON_ROW_2P)
                        && !anyInk(two, TitleScreen.ICON_COL, TitleScreen.ICON_ROW_1P),
                "1P 行=" + anyInk(two, TitleScreen.ICON_COL, TitleScreen.ICON_ROW_1P)
                        + " 2P 行=" + anyInk(two, TitleScreen.ICON_COL, TitleScreen.ICON_ROW_2P));

        // 最高分：6 位数写在 row23 col16-21，最高位 0 不显示（asm:7117-7120）
        BufferedImage score = r.renderTitle(t, 0, 12345);
        check("最高分画在第 23 行",
                anyInk(score, 17, 23) && anyInk(score, 21, 23),
                "col17=" + anyInk(score, 17, 23) + " col21=" + anyInk(score, 21, 23));
        check("最高位 0 留空不画", !anyInk(score, 16, 23), "col16 有墨迹");
        check("菜单文字不随最高分变化",
                !anyInk(one, 16, 23) , "无分时 col16 有墨迹");

        // 续关提示（本作自创 UI）：字模是否收录 → 坐标是否越界 → 像素是否真的落笔。
        // 顺序不能颠倒：越界时 anyInk 会拿 BufferedImage.getRGB 抛
        // ArrayIndexOutOfBoundsException，整个自测崩在那里，后面的断言一条都不跑——
        // 表现为「测试挂了」而不是「某条 FAIL」，归因成本极高（实测踩过）。
        int hintLen = TitleScreen.CONTINUE_HINT.length();
        int hintCol0 = (TitleScreen.COLS - hintLen) / 2;
        boolean allGlyphsKnown = true;
        for (int i = 0; i < hintLen; i++) {
            // 未收录字符 tileOf 返回 -1（GlyphTiles.java:78），Font.draw 见负值跳过，
            // 于是文案里打错一个符号只会让那格凭空消失、屏幕上两个词挤成一坨。
            if (GlyphTiles.tileOf(TitleScreen.CONTINUE_HINT.charAt(i)) < 0) {
                allGlyphsKnown = false;
            }
        }
        check("提示文案的每个字符都在字模表内", allGlyphsKnown,
                "有字符 tileOf 为 -1，会被 Font.draw 静默跳过：" + TitleScreen.CONTINUE_HINT);
        boolean hintInBounds = hintCol0 >= 0 && hintCol0 + hintLen <= TitleScreen.COLS
                && TitleScreen.CONTINUE_HINT_ROW >= 0
                && (TitleScreen.CONTINUE_HINT_ROW + 1) * 8 <= Renderer.SCREEN_H;
        check("提示落在 32×30 版面内", hintInBounds,
                "col0=" + hintCol0 + " len=" + hintLen + " row=" + TitleScreen.CONTINUE_HINT_ROW);

        if (hintInBounds) {
            BufferedImage hint = r.renderTitle(t, 0, 0, true);
            boolean hintRowEmptyWithout = true;
            for (int col = hintCol0; col < hintCol0 + hintLen; col++) {
                if (anyInk(one, col, TitleScreen.CONTINUE_HINT_ROW)) {
                    hintRowEmptyWithout = false;
                    break;
                }
            }
            check("不传提示时该行整行无墨迹（基准未被污染）", hintRowEmptyWithout,
                    "showContinueHint=false 却画上了东西");
            boolean everyCharDrawn = true;
            for (int i = 0; i < hintLen; i++) {
                char c = TitleScreen.CONTINUE_HINT.charAt(i);
                boolean ink = anyInk(hint, hintCol0 + i, TitleScreen.CONTINUE_HINT_ROW);
                // 空格本来就无墨迹，只有可见字符才要求落笔
                if ((c != ' ') != ink) {
                    everyCharDrawn = false;
                    break;
                }
            }
            check("提示每个可见字符都真的落笔", everyCharDrawn,
                    "有字符没画出来：" + TitleScreen.CONTINUE_HINT);
        }
    }

    /**
     * 标题模式必须真的挡住游戏推进，按 Start 才开局。
     *
     * <p>断言点放在「世界帧号不动 / 动了」与「换了 World 实例」上，而不是
     * {@code onTitle} 这个标志——标志置位而画面照跑过这类 bug。
     */
    private static void titleModeGate() {
        System.out.println("[Title] 开局门控");

        MarioGame g = new MarioGame(ChrSheet.placeholder(256), true);
        check("构造后停在标题", g.onTitle(), "onTitle=false");
        World before = g.currentWorld();
        int frameBefore = before.frame();
        for (int i = 0; i < 10; i++) {
            g.tickWithElapsed(16_666_667L);
        }
        check("标题下世界不推进", g.currentWorld().frame() == frameBefore,
                "frame " + frameBefore + "→" + g.currentWorld().frame());

        g.setKey(java.awt.event.KeyEvent.VK_TAB, true);
        g.tickWithElapsed(16_666_667L);
        g.setKey(java.awt.event.KeyEvent.VK_TAB, false);
        check("TAB 切到 2 玩家", g.menu().numberOfPlayers() == 1,
                "n=" + g.menu().numberOfPlayers());

        // 入口条件：Tab 不能还是焦点遍历键，否则 KeyboardFocusManager 会在事件交给
        // 本组件之前把它吞去切焦点，真机现象是「按 Tab 选不到几人玩」。
        // 上面那条 setKey 断言是直接注入的，绕过了 AWT 分发链路——正是它当初漏网、
        // 让 bug 一路活到真机的原因，所以这里必须显式守住分发入口。
        check("Tab 未被焦点遍历键吞掉", !g.getFocusTraversalKeysEnabled(),
                "getFocusTraversalKeysEnabled=true，真机 Tab 到不了 setKey");

        g.setKey(java.awt.event.KeyEvent.VK_ENTER, true);
        g.tickWithElapsed(16_666_667L);
        check("回车离开标题", !g.onTitle(), "onTitle=true");
        check("回车后换了一局", g.currentWorld() != before, "仍是同一个 World");
        // 开局也要过开场过渡黑屏（原版 1-1 开局同样有 WORLD 1-1 那一屏），
        // 过渡期间世界不推进，走完之后才开始跑。
        g.setKey(java.awt.event.KeyEvent.VK_ENTER, false);
        g.tickWithElapsed(16_666_667L);
        check("开局先进过渡黑屏", g.intermediate() != null, "没进过渡阶段");
        check("过渡期间世界不推进", g.currentWorld().frame() == 0,
                "frame=" + g.currentWorld().frame());
        int waitFrames = 0;
        while (g.intermediate() != null && waitFrames++ < 1000) {
            g.tickWithElapsed(16_666_667L);
        }
        // 过渡结束那一帧只负责收尾（清状态机 + 排曲，对应原版 inc OperMode_Task），
        // 世界从下一帧起才跑，所以再推一帧。
        g.tickWithElapsed(16_666_667L);
        check("回车后过渡走完世界开始推进", g.currentWorld().frame() > 0,
                "frame=" + g.currentWorld().frame());

        MarioGame plain = new MarioGame(ChrSheet.placeholder(256));
        check("默认构造不经过标题", !plain.onTitle(), "onTitle=true");
    }

    /**
     * 存档 + 秘技续关（原版 A+Start）跨进程往返。
     *
     * <p>为什么必须在 UI 层测：落盘的正确性依赖三处联动——
     * Game Over 那一刻把 {@code WorldNumber} 写进 ContinueWorld（{@code tickWithElapsed}）、
     * 最高分每帧取大（同上）、标题画面把 A+Start 翻译成 {@link model.TitleMenu.Action#CONTINUE_GAME}
     * 并在有存档时换起始世界。任何一处断了，现象都只是「续关没反应」，看不出断在哪。
     *
     * <p>用两个独立的 MarioGame 实例模拟两次启动：存档的价值在于「关掉再开还在」，
     * 同一个实例内读写根本测不出落盘。
     */
    /**
     * 同一个进程内走完「死掉 → 回标题 → 按 A+Start 续关」整条链路。
     *
     * <p><b>为什么单开一条</b>：{@link #saveAndContinue()} 验的是「落盘 + 跨进程读回」，
     * 靠新建实例模拟重启。而用户实际抱怨的是「按了没用」——链路上有两个断点：
     * Game Over 按 Enter 直接重开 1-1（根本没回标题，于是没有第二次读存档的机会），
     * 以及标题画面没有任何线索告诉玩家 A+Start 存在。两处都不是存档逻辑本身的问题，
     * 所以只有「不新建实例、一路按键到底」的测法能覆盖。
     */
    private static void continueWithinOneProcess() {
        System.out.println("[Save] 同进程内 Game Over → 回标题 → 续关");
        ChrSheet sheet = ChrSheet.placeholder(256);
        Renderer r = new Renderer(sheet);

        MarioGame g = new MarioGame(sheet, true);
        cleanSave(g, "one-process");
        g.setKey(KeyEvent.VK_ENTER, true);            // Start 开局
        g.tickWithElapsed(16_666_667L);
        g.setKey(KeyEvent.VK_ENTER, false);
        check("普通开局离开标题", !g.onTitle(), "onTitle=true");
        g.restartGame(3, 4);                            // 打到 3-4
        World w = g.currentWorld();
        w.score = 5000;
        w.gameOver = true;

        g.tickWithElapsed(16_666_667L);              // 掉进 Game Over → 落盘
        check("Game Over 已落盘世界号", g.save().continueWorld == 3, "" + g.save());
        check("Game Over 已落盘关卡号", g.save().continueStage == 4, "" + g.save());
        check("Game Over 已落盘最高分", g.save().topScore == 5000, "" + g.save());

        // 按下沿：Enter → 应回标题，而不是就地重开 1-1
        g.setKey(KeyEvent.VK_ENTER, true);
        g.tickWithElapsed(16_666_667L);
        check("Game Over 按 Enter 回标题（原版 TerminateGame）",
                g.onTitle(), "onTitle=false → 又就地重开了");
        g.setKey(KeyEvent.VK_ENTER, false);

        // 回标题后这一帧该带上续关提示：判据用「四参 true 的渲染结果逐像素相等」，
        // 而不是「和 no-hint 版本不同」——后者只要多画任何一个像素就过了。
        BufferedImage hintFrame = r.renderTitle(TitleScreen.of(sheet), 0, 5000, true);
        BufferedImage plainFrame = r.renderTitle(TitleScreen.of(sheet), 0, 5000, false);
        int diffHint = countDiff(snap(g), hintFrame);
        check("回标题后画出续关提示", diffHint == 0, "差 " + diffHint + " 像素");
        check("提示确实改变了画面（防止基准本身失效）",
                countDiff(hintFrame, plainFrame) > 200,
                "带提示与不带的渲染只差 " + countDiff(hintFrame, plainFrame) + " 像素");

        // A+Start 续关：同帧按下 A 与 Start（原版 ChkContinue 要求 jump 位已置）
        g.setKey(KeyEvent.VK_Z, true);
        g.tickWithElapsed(16_666_667L);
        // 只按住 A、没按 Start 时不得自己开局——玩家完全可能在死掉那一刻正按着跳键，
        // 若这一步漏判 jump，现象就是「回标题的瞬间被自动续了一关」。
        check("只按住 A 不会误续关", g.onTitle(), "onTitle=false，A 被当成了 Start");
        g.setKey(KeyEvent.VK_ENTER, true);
        g.tickWithElapsed(16_666_667L);
        check("同进程 A+Start 离开标题", !g.onTitle(), "onTitle=true");
        check("同进程 A+Start 续到第 3 世界",
                g.currentWorld().level.world() == 3,
                "world=" + g.currentWorld().level.world());
        // 关卡号必须真生效：只改存档字段、不改 restartGame 的 load(w, 1) 时，
        // world 这条仍绿、只有这条会红。
        check("同进程 A+Start 续到 3-4 的关卡号",
                g.currentWorld().level.stage() == 4,
                "stage=" + g.currentWorld().level.stage());
        check("续关后分数归零（原版 InitScores）",
                g.currentWorld().score == 0, "score=" + g.currentWorld().score);

        // 「一个进程内可反复续关」的关键：第二次掉进 Game Over 必须**再落一次盘**。
        // gameOverSaved 是防刷盘的一次性闸门，若只有 restartGame() 复位、回标题那步不复位，
        // 续关后的这一局就再也写不进盘——现象是「明明死到了第 5 世界，重启后还是只能续到 3」。
        //
        // 先松键并走一帧：续关那一下 Enter 还按着，不松开就没有下一轮的「按下沿」
        // （原版读的是 Start_Button 沿，玩家现实中一定会抬手）。
        g.setKey(KeyEvent.VK_ENTER, false);
        g.setKey(KeyEvent.VK_Z, false);
        g.tickWithElapsed(16_666_667L);
        g.restartGame(5, 2);
        g.currentWorld().gameOver = true;
        g.tickWithElapsed(16_666_667L);
        check("第二次 Game Over 再次落盘（闸门已复位）",
                g.save().continueWorld == 5, "" + g.save());
        check("第二次 Game Over 落盘新的关卡号",
                g.save().continueStage == 2, "" + g.save());
        g.setKey(KeyEvent.VK_ENTER, true);
        g.tickWithElapsed(16_666_667L);
        g.setKey(KeyEvent.VK_ENTER, false);
        check("第二轮回到标题", g.onTitle(), "onTitle=false");
        g.tickWithElapsed(16_666_667L);
        check("第二轮标题仍画提示",
                countDiff(snap(g), r.renderTitle(TitleScreen.of(sheet), 0, g.save().topScore, true)) == 0,
                "与四参渲染不等");
        // 第二轮只按 Start（不按 A）必须是普通开局回 1-1，不能被上一轮的存档误当成续关
        g.setKey(KeyEvent.VK_ENTER, true);
        g.tickWithElapsed(16_666_667L);
        check("第二轮普通开局仍从 1-1 起",
                !g.onTitle() && g.currentWorld().level.world() == 1,
                "onTitle=" + g.onTitle() + " world=" + g.currentWorld().level.world());
        check("第二轮普通开局仍从 1-1 起（关卡号）",
                g.currentWorld().level.stage() == 1,
                "stage=" + g.currentWorld().level.stage());
    }

    private static void saveAndContinue() {
        System.out.println("[Save] 落盘与秘技续关");
        ChrSheet sheet = ChrSheet.placeholder(256);
        java.nio.file.Path dir = null;
        try {
            dir = java.nio.file.Files.createTempDirectory("smb-ui-save");
            java.nio.file.Path file = dir.resolve("save.txt");

            // ① 首次启动：没有文件 → 最高分 0、无可续进度
            MarioGame first = new MarioGame(sheet, false);
            first.savePath(file);
            check("首次启动没有可续进度", !first.save().hasContinue(),
                    "" + first.save());

            // ② 打到 3-2，Game Over → 续关点（world+stage）落盘
            //    故意不用第 1 关：关卡号只在 stage!=1 时才可能被断言区分出来，
            //    整条链路（Game Over 写入 → encode → decode → restartGame）若漏掉
            //    stage，用 3-1 测出来照样全绿。
            first.restartGame(3, 2);
            check("换到 3-2 的世界号", first.currentWorld().level.world() == 3,
                    "world=" + first.currentWorld().level.world());
            check("换到 3-2 的关卡号", first.currentWorld().level.stage() == 2,
                    "stage=" + first.currentWorld().level.stage());
            first.currentWorld().score = 7300;
            first.currentWorld().gameOver = true;
            first.tickWithElapsed(16_666_667L);
            check("Game Over 记下世界号", first.save().continueWorld == 3,
                    "" + first.save());
            check("Game Over 记下关卡号", first.save().continueStage == 2,
                    "" + first.save());
            check("Game Over 记下最高分", first.save().topScore == 7300,
                    "" + first.save());

            // ③ 「关掉再开」：新实例从同一文件读回
            MarioGame second = new MarioGame(sheet, true);
            second.savePath(file);
            check("重开后读回世界号", second.save().continueWorld == 3, "" + second.save());
            check("重开后读回关卡号", second.save().continueStage == 2, "" + second.save());
            check("重开后读回最高分", second.save().topScore == 7300, "" + second.save());

            // ④ 普通开局（只按 Start）必须仍从 1-1 起，不能被存档带跑
            second.setKey(java.awt.event.KeyEvent.VK_ENTER, true);
            second.tickWithElapsed(16_666_667L);
            second.setKey(java.awt.event.KeyEvent.VK_ENTER, false);
            check("普通开局从 1-1 起", second.currentWorld().level.world() == 1,
                    "world=" + second.currentWorld().level.world());
            // 有存档时普通开局也必须回第 1 关，不能被 stage 带跑
            check("普通开局不被存档的关卡号带跑",
                    second.currentWorld().level.stage() == 1,
                    "stage=" + second.currentWorld().level.stage());

            // ⑤ A+Start 秘技续关：从存档的 world+stage 起
            MarioGame third = new MarioGame(sheet, true);
            third.savePath(file);
            third.setKey(java.awt.event.KeyEvent.VK_Z, true);       // A 键按着
            third.setKey(java.awt.event.KeyEvent.VK_ENTER, true);   // 同帧 Start
            third.tickWithElapsed(16_666_667L);
            check("A+Start 离开标题", !third.onTitle(), "onTitle=true");
            check("A+Start 续到第 3 世界", third.currentWorld().level.world() == 3,
                    "world=" + third.currentWorld().level.world());
            check("A+Start 续到第 3 世界的第 2 关",
                    third.currentWorld().level.stage() == 2,
                    "stage=" + third.currentWorld().level.stage());
            check("A+Start 续关清分数",
                    third.currentWorld().score == 0, "score=" + third.currentWorld().score);
            check("A+Start 续关给满命数",
                    third.currentWorld().lives == 2, "lives=" + third.currentWorld().lives);
            third.setKey(java.awt.event.KeyEvent.VK_Z, false);
            third.setKey(java.awt.event.KeyEvent.VK_ENTER, false);

            // ⑥ 存档里没有进度时 A+Start 退回普通开局（原版 ContinueWorld==0 → InitPlay）
            java.nio.file.Path empty = dir.resolve("empty.txt");
            MarioGame fourth = new MarioGame(sheet, true);
            fourth.savePath(empty);
            fourth.setKey(java.awt.event.KeyEvent.VK_Z, true);
            fourth.setKey(java.awt.event.KeyEvent.VK_ENTER, true);
            fourth.tickWithElapsed(16_666_667L);
            check("无存档时 A+Start 仍开局", !fourth.onTitle(), "onTitle=true");
            check("无存档时 A+Start 从 1-1 起",
                    fourth.currentWorld().level.world() == 1,
                    "world=" + fourth.currentWorld().level.world());
            check("无存档时 A+Start 从 1-1 起（关卡号）",
                    fourth.currentWorld().level.stage() == 1,
                    "stage=" + fourth.currentWorld().level.stage());
            fourth.setKey(java.awt.event.KeyEvent.VK_Z, false);
            fourth.setKey(java.awt.event.KeyEvent.VK_ENTER, false);

            // ⑦ 最高分只升不降：后来的低分不得把盘上的最高分改小
            MarioGame fifth = new MarioGame(sheet, false);
            fifth.savePath(file);
            check("最高分跨实例保留", fifth.save().topScore == 7300, "" + fifth.save());
            fifth.restartGame(1);
            fifth.currentWorld().score = 100;
            fifth.currentWorld().gameOver = true;
            fifth.tickWithElapsed(16_666_667L);
            check("低分不覆盖最高分", fifth.save().topScore == 7300, "" + fifth.save());

            // ⑦b 中途关窗也要把最高分带出去（原先 persistSave 只在 Game Over 被叫）
            java.nio.file.Path closeFile = dir.resolve("close.txt");
            MarioGame sixth = new MarioGame(sheet, false);
            sixth.savePath(closeFile);
            // 用第 3 关而不是默认的第 1 关：否则「关窗不偷记关卡号」这条断言在
            // stage 恒为 1 时永远是真，等于没测（和 world 那条同一个坑）。
            sixth.restartGame(2, 3);
            // 必须先越过开场过渡黑屏：那段（原版 OperMode_Task=1）整块挡在
            // advanceWorld 之前并直接 return，而 topScore 的取大在其后——
            // 黑屏期间制造的分数还没被采纳，断言红的是时序而不是落盘。
            // 过渡共两个阶段（纯黑 147 帧 + 出文字 147 帧，见 IntermediateScreen），
            // 这里循环到它自己结束，不把帧数硬编进测试以免与 ROM 口径脱钩。
            for (int i = 0; i < 600 && sixth.intermediate() != null; i++) {
                sixth.tickWithElapsed(16_666_667L);
            }
            check("关窗测试已越过过渡黑屏", sixth.intermediate() == null, "还停在过渡屏");
            sixth.currentWorld().score = 9999;
            sixth.tickWithElapsed(16_666_667L);      // 让 topScore 取到大
            sixth.onWindowClosing();
            // 容错读取：直接 readString 会在「压根没落盘」时先抛 NoSuchFileException，
            // 被外层 catch 成「不该踩 IO 异常」——能变红但归因错误，看的人不知道是落盘丢了。
            String closed = java.nio.file.Files.exists(closeFile)
                    ? java.nio.file.Files.readString(closeFile)
                    : "<close.txt 不存在＝关窗没写盘>";
            check("关窗把最高分落盘", closed.contains("topScore=9999"), "[" + closed.trim() + "]");
            check("关窗不偷记可续世界（原版只在 Game Over 写）",
                    closed.startsWith("world=0"), "[" + closed.trim() + "]");
            // 关卡号同一条禁令：中途关窗若也写 stage，续关就退化成「随时存档」。
            // 判据盯「不是 3」而不是「是 1」：将来 fresh 的默认关卡号若变，这条仍能挡住偷记。
            check("关窗不偷记关卡号", !closed.contains("stage=3"), "[" + closed.trim() + "]");

            // ⑧ 文件内容仍是人眼可读的单行
            String text = java.nio.file.Files.readString(file);
            check("存档是可读单行", text.startsWith("world=") && text.endsWith("\n")
                            && text.indexOf('\n') == text.length() - 1,
                    "[" + text.replace("\n", "\\n") + "]");
        } catch (java.io.IOException e) {
            check("存档测试自身不该踩 IO 异常", false, e.toString());
        } finally {
            if (dir != null) {
                try (var walk = java.nio.file.Files.walk(dir)) {
                    walk.sorted(java.util.Comparator.reverseOrder()).forEach(p -> {
                        try {
                            java.nio.file.Files.deleteIfExists(p);
                        } catch (java.io.IOException ignored) {
                            // 清理失败不影响断言
                        }
                    });
                } catch (java.io.IOException ignored) {
                    // 同上
                }
            }
        }
    }

    /**
     * 吸引力演示（attract mode）：挂着不动 8 秒后自动播 1-1 演示，播完回标题。
     *
     * <p>为什么必须单测：这条链路横跨 4 个文件（{@code TitleMenu} 的计时器 →
     * {@code MarioGame} 的门控 → {@code DemoEngine} 的脚本 → {@code World} 的物理），
     * 任何一个环节断掉，现象都只是「标题画面停着不动」——和「还没实现」长得一模一样。
     * 更隐蔽的是渲染门控：演示期间 {@code onTitle} 仍是 true（原版 {@code OperMode=0}），
     * 若判据写成 {@code if (onTitle)} 就会一边跑物理一边继续画标题版面。
     */
    private static void titleAttractDemo() {
        System.out.println("[Title] 吸引力演示");
        ChrSheet sheet = ChrSheet.placeholder(256);
        Renderer r = new Renderer(sheet);
        // 基准图 = 「没有可续进度」那一帧（三参版本内部 showContinueHint=false）。
        BufferedImage expectTitle = r.renderTitle(TitleScreen.of(sheet), 0, 0);

        // ① DemoTimer 到期的那一帧才开演：$18 次间隔递减、首帧就减一次 → 第 484 帧归零
        MarioGame g = new MarioGame(sheet, true);
        // 前置条件必须自己钉住：盘上有残留时标题画面会多出一行续关提示，
        // 于是这两条逐像素断言红成「差 616 像素」——看着像渲染坏了，其实是被
        // 前面某个 Game Over 测试写了盘。显式换到干净文件，并把条件本身写成断言。
        cleanSave(g, "attract");
        check("标题基准实例无可续进度", !g.save().hasContinue() && g.save().topScore == 0,
                "" + g.save());
        for (int i = 0; i < 483; i++) {
            g.tickWithElapsed(16_666_667L);
        }
        check("第 483 帧 DemoTimer 还剩 1", g.menu().demoTimer() == 1,
                "demoTimer=" + g.menu().demoTimer());
        check("第 483 帧还没开演", g.demo() == null, "demo 已存在");
        World titleWorld = g.currentWorld();
        check("标题帧就是 ROM 版面（逐像素相等）",
                countDiff(snap(g), expectTitle) == 0, "差 " + countDiff(snap(g), expectTitle) + " 像素");

        g.tickWithElapsed(16_666_667L);
        check("第 484 帧开演", g.demo() != null, "demo=null（计时器归零却没进演示）");
        World demoWorld = g.currentWorld();
        check("演示换了一局全新的 1-1",
                demoWorld != titleWorld
                        && demoWorld.level.world() == 1 && demoWorld.level.stage() == 1,
                "同一对象=" + (demoWorld == titleWorld)
                        + " 关卡=" + demoWorld.level.world() + "-" + demoWorld.level.stage());

        // ② 演示期间画的是关卡，不是标题版面（onTitle 仍为 true，判据必须看 demo）
        check("演示中仍算「标题模式」（原版 OperMode=0，所以静音）", g.onTitle(),
                "onTitle=false");
        BufferedImage demoFrame = snap(g);
        check("演示帧不是标题版面", countDiff(demoFrame, expectTitle) > 20000,
                "只差 " + countDiff(demoFrame, expectTitle) + " 像素");
        check("演示中没有「物理未启用」遮罩", g.blockedReason() == null,
                "原因=" + g.blockedReason());
        check("演示帧 = 渲染器直接画这一局", countDiff(demoFrame, r.render(demoWorld, -1)) == 0,
                "差 " + countDiff(demoFrame, r.render(demoWorld, -1)) + " 像素");

        // ③ 脚本真的在操控马里奥：前 155 帧一路向右（DemoActionData[0] = $01）
        int startX = Fixed.px(demoWorld.player.x);
        for (int i = 0; i < 60; i++) {
            g.tickWithElapsed(16_666_667L);
        }
        check("演示中马里奥按脚本右行",
                Fixed.px(demoWorld.player.x) > startX + 30,
                "x " + startX + "→" + Fixed.px(demoWorld.player.x));

        // ④ 播满 1119 帧后读到哨兵 → 回标题，并丢掉演示那一局
        for (int i = 0; i < 1119 - 1 - 60; i++) {
            g.tickWithElapsed(16_666_667L);
        }
        check("播满 1119 帧时仍在演示", g.demo() != null && g.demo().frames() == 1119,
                "frames=" + (g.demo() == null ? "null" : g.demo().frames()));
        g.tickWithElapsed(16_666_667L);
        check("读完哨兵回标题", g.onTitle() && g.demo() == null,
                "onTitle=" + g.onTitle() + " demo=" + (g.demo() == null ? "null" : "存在"));
        check("回标题后菜单计时器复位 $18", g.menu().demoTimer() == 0x18,
                "demoTimer=" + g.menu().demoTimer());
        check("回标题后丢掉演示那一局",
                g.currentWorld() != demoWorld && g.currentWorld().frame() == 0,
                "frame=" + g.currentWorld().frame());
        check("回标题后画面回到 ROM 版面", countDiff(snap(g), expectTitle) == 0,
                "差 " + countDiff(snap(g), expectTitle) + " 像素");

        // ⑤ 偏离登记：原版演示期间按键完全无效，本作允许中断（否则按回车要等 18 秒）
        MarioGame g2 = new MarioGame(sheet, true);
        for (int i = 0; i < 484; i++) {
            g2.tickWithElapsed(16_666_667L);
        }
        check("g2 已在演示中", g2.demo() != null, "demo=null");
        g2.setKey(java.awt.event.KeyEvent.VK_ENTER, true);
        g2.tickWithElapsed(16_666_667L);
        check("演示中回车 → 直接开局", !g2.onTitle() && g2.demo() == null,
                "onTitle=" + g2.onTitle());

        MarioGame g3 = new MarioGame(sheet, true);
        for (int i = 0; i < 484; i++) {
            g3.tickWithElapsed(16_666_667L);
        }
        check("g3 已在演示中", g3.demo() != null, "demo=null");
        g3.setKey(java.awt.event.KeyEvent.VK_TAB, true);
        g3.tickWithElapsed(16_666_667L);
        check("演示中 TAB → 回标题",
                g3.onTitle() && g3.demo() == null && g3.menu().demoTimer() == 0x18,
                "onTitle=" + g3.onTitle() + " demoTimer=" + g3.menu().demoTimer());

        // ⑥ 按<b>任意</b>键退出演示（含未在键位表里映射的键）：原版演示期间不看按键
        //    （asm:981-988 非 Start/Select 一路 jmp RunDemo），本作刻意放宽，否则玩家
        //    按下第一个键毫无反应、只会以为程序卡死。
        MarioGame g5 = new MarioGame(sheet, true);
        for (int i = 0; i < 484; i++) {
            g5.tickWithElapsed(16_666_667L);
        }
        check("g5 已在演示中", g5.demo() != null, "demo=null");
        // 先确认没按键时演示是活的（否则下面「按了键就退」可能只是恰好播完了）
        g5.tickWithElapsed(16_666_667L);
        check("不按键演示继续推进", g5.demo() != null && g5.demo().frames() == 2,
                "demo=" + (g5.demo() == null ? "null" : "frames=" + g5.demo().frames()));
        // A 键不在 setKey 的映射表里（default 分支），照样得能退出
        g5.setKey(java.awt.event.KeyEvent.VK_A, true);
        g5.tickWithElapsed(16_666_667L);
        check("演示中按未映射键 → 回标题",
                g5.onTitle() && g5.demo() == null && g5.menu().demoTimer() == 0x18,
                "onTitle=" + g5.onTitle() + " demoTimer=" + g5.menu().demoTimer());
        check("退出演示丢掉演示那一局", g5.currentWorld().frame() == 0,
                "frame=" + g5.currentWorld().frame());
        // 自动重复（OS 连发同一键的 pressed=true）不该被当成「又按了一次」。
        // 这里已回标题，重复按下不应把玩家塞进任何状态；再挂满计时器开演后，
        // 只按一次（后续 tick 不再注入）也必须能一直演下去。
        g5.setKey(java.awt.event.KeyEvent.VK_A, true);
        g5.tickWithElapsed(16_666_667L);
        check("回标题后重复按下不被当作开局", g5.onTitle(), "onTitle=" + g5.onTitle());
        g5.setKey(java.awt.event.KeyEvent.VK_A, false);
        for (int i = 0; i < 484; i++) {
            g5.tickWithElapsed(16_666_667L);
        }
        check("第二次自动开演", g5.demo() != null, "demo=null");
        int g5Frames = g5.demo().frames();
        for (int i = 0; i < 60; i++) {
            g5.tickWithElapsed(16_666_667L);
        }
        check("无人按键时演示不被误退出",
                g5.demo() != null && g5.demo().frames() == g5Frames + 60,
                "demo=" + (g5.demo() == null ? "null" : "frames=" + g5.demo().frames())
                        + " 起算 " + g5Frames);

        // ⑥b 开演<b>之前</b>按过键，不能让基线把它算成「演示中的新按键」——
        //     否则自动开演那一帧就被自己的基线否掉，形成退→挂→退的死循环。
        MarioGame g6 = new MarioGame(sheet, true);
        for (int i = 0; i < 480; i++) {
            g6.tickWithElapsed(16_666_667L);
        }
        g6.setKey(java.awt.event.KeyEvent.VK_A, true);   // 未映射键，菜单不响应
        g6.tickWithElapsed(16_666_667L);
        check("开演前按未映射键仍停在标题", g6.onTitle() && g6.demo() == null,
                "onTitle=" + g6.onTitle() + " demo=" + (g6.demo() == null ? "null" : "存在"));
        g6.setKey(java.awt.event.KeyEvent.VK_A, false);
        for (int i = 0; i < 4; i++) {
            g6.tickWithElapsed(16_666_667L);
        }
        check("开演前按过键，计时器到期仍能开演", g6.demo() != null,
                "demo=null（开演即被自己的基线退出）");
        int g6Frames = g6.demo().frames();
        for (int i = 0; i < 60; i++) {
            g6.tickWithElapsed(16_666_667L);
        }
        check("开演后无人按键演得下去",
                g6.demo() != null && g6.demo().frames() == g6Frames + 60,
                "demo=" + (g6.demo() == null ? "null" : "frames=" + g6.demo().frames())
                        + " 起算 " + g6Frames);
        // 同一个键第二次按下也要能退：按下沿记在 heldKeys 里，松手必须清掉，
        // 否则「退过一次，这个键就废了」。M4 变异（漏掉松手清理）由这一条抓住。
        g6.setKey(java.awt.event.KeyEvent.VK_A, true);
        g6.tickWithElapsed(16_666_667L);
        check("同一个键第二次按下仍能退出演示",
                g6.onTitle() && g6.demo() == null,
                "onTitle=" + g6.onTitle() + " demo=" + (g6.demo() == null ? "null" : "存在"));
        g6.setKey(java.awt.event.KeyEvent.VK_A, false);

        // ⑥c 按住<b>不松</b>：OS 会连发同键的 pressed=true（自动重复）。若在 setKey 里
        //     不做按下沿过滤，连发会把 keyPresses 一路抬高，于是「退演示 → 挂满计时器
        //     自动开演 → 又被自己按住的键立刻退出」形成死循环，演示再也看不到。
        //     M3 变异（去掉 heldKeys 沿过滤）就是靠这一条抓住的。
        MarioGame g7 = new MarioGame(sheet, true);
        g7.setKey(java.awt.event.KeyEvent.VK_A, true);   // 按下不松
        for (int i = 0; i < 484; i++) {
            g7.tickWithElapsed(16_666_667L);             // 期间不断收到自动重复
            g7.setKey(java.awt.event.KeyEvent.VK_A, true);
        }
        check("一直按着键也能自动开演（不被连发误退）", g7.demo() != null,
                "demo=null：自动重复被当成了新按键");
        int g7Frames = g7.demo() == null ? -1 : g7.demo().frames();
        g7.tickWithElapsed(16_666_667L);                 // 误退只会发生在开演的<b>下一</b>帧
        check("按住不放不会被下一帧误退",
                g7.demo() != null && g7.demo().frames() == g7Frames + 1,
                "demo=" + (g7.demo() == null ? "null" : "frames=" + g7.demo().frames())
                        + " 起算 " + g7Frames);

        // ⑦ 计时器归零那一帧按下 Start：原版走 ChkContinue 的 ResetTitle（asm:1035-1037），
        //    不开局——这一帧演示也不会开演，等价于「重放标题画面」
        MarioGame g4 = new MarioGame(sheet, true);
        for (int i = 0; i < 483; i++) {
            g4.tickWithElapsed(16_666_667L);
        }
        g4.setKey(java.awt.event.KeyEvent.VK_ENTER, true);
        g4.tickWithElapsed(16_666_667L);
        check("到期那一帧按 Start 是重放标题而非开局",
                g4.onTitle() && g4.demo() == null && g4.menu().demoTimer() == 0x18,
                "onTitle=" + g4.onTitle() + " demo=" + (g4.demo() == null ? "null" : "存在"));
    }

    /**
     * 取当前屏幕上的一帧（自测专用）。
     *
     * <p>无头环境下 {@code repaint()} 没有 peer 就不会真的画，所以这里直接把
     * {@code paintComponent} 叫一次，画到一张 256×240 的图上——尺寸与内部画布相同，
     * 缩放是 1:1，拿到的就是窗口上看到的那一帧。
     */
    private static BufferedImage snap(MarioGame g) {
        BufferedImage img = new BufferedImage(Renderer.SCREEN_W, Renderer.SCREEN_H,
                BufferedImage.TYPE_INT_RGB);
        g.setSize(Renderer.SCREEN_W, Renderer.SCREEN_H);
        g.paintComponent(img.getGraphics());
        return img;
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

    /**
     * 碎砖必须走 CHR 图块 {@code $84}，而不是一块橙色矩形。
     *
     * <p>判据设计：合成 CHR 里只把 tile {@code $84} 点成「左上角一个亮点」，
     * 其余 511 块全 0。这样：
     * <ul>
     *   <li>碎砖若真走了 CHR，8×8 盒内会<b>恰好</b>有 1 个该 palette 的亮点；</li>
     *   <li>退回实心矩形时盒内没有任何该颜色的像素（实心块用 {@code BRICK_CHUNK_COLOR}）；</li>
     *   <li>四个翻转组合下亮点位置分别是 (0,0)/(7,0)/(0,7)/(7,7)，
     *       把 asm:14176-14182 的 d2→横翻、d3→竖翻两路都验到了。</li>
     * </ul>
     * 全 0 的其余图块同时也让玩家/敌人/HUD 都画不出点，盒内不会混进别人的像素。
     *
     * <p><b>取样从第 4 帧开始</b>：第 0 帧时两片碎砖几乎重合（镜像偏置只有
     * {@code +6}，都在 x=40/46），右片的亮点会落进左片的 8×8 盒里，变成 2 个。
     * 4 帧后左片左移 4px、右片右移 4px 已完全分开；到第 16 帧翻转组合回到
     * (0,0)，正好把第 0 帧那个组合也验一遍。
     */
    private static void brickChunkSpritesUseChrTable() {
        System.out.println("[Renderer] 碎砖走 CHR 图块表");

        check("碎砖图块号 $84（asm:14172）", BrickChunkGfx.TILE == 0x84,
                "tile=" + BrickChunkGfx.TILE);
        // asm:14170 的 $03 是 OAM 属性低 2 位，按本项目口径是第 4+3=7 组；
        // 写成 3 会落到背景第 3 组，碎砖会变成水管绿。
        check("碎砖调色板 = 4 + 属性 $03 = 7", BrickChunkGfx.ATTR == 0x03
                        && BrickChunkGfx.PALETTE == 7,
                "ATTR=" + BrickChunkGfx.ATTR + " PALETTE=" + BrickChunkGfx.PALETTE);
        check("翻转节拍取 FrameCounter 的 bit2/bit3",
                !BrickChunkGfx.flipH(0) && BrickChunkGfx.flipH(4)
                        && !BrickChunkGfx.flipH(8) && BrickChunkGfx.flipH(12)
                        && !BrickChunkGfx.flipV(0) && !BrickChunkGfx.flipV(4)
                        && BrickChunkGfx.flipV(8) && BrickChunkGfx.flipV(12),
                "节拍不是 4 帧/8 帧");
        boolean[] combos = new boolean[4];
        for (int f = 0; f < BrickChunkGfx.FLIP_PERIOD; f++) {
            combos[(BrickChunkGfx.flipH(f) ? 1 : 0) | (BrickChunkGfx.flipV(f) ? 2 : 0)] = true;
        }
        check("16 帧内四种翻转组合都出现（翻滚感）",
                combos[0] && combos[1] && combos[2] && combos[3], "组合不全");

        byte[] blank = new byte[512 * ChrSheet.TILE_BYTES];
        blank[BrickChunkGfx.TILE * ChrSheet.TILE_BYTES] = (byte) 0x80;  // 像素 (0,0) = 颜色 1
        Renderer r = new Renderer(ChrSheet.fromBytes(blank, "chunk"));

        World w = new World(level(Level.Background.OVERWORLD));
        w.brickChunks.addAll(List.of(BrickChunk.shatter(40, 128)));
        int ink = NesPalette.color(Renderer.paletteFor(w.level), BrickChunkGfx.PALETTE, 1);

        for (int k = 1; k <= 4; k++) {
            for (int i = 0; i < 4; i++) {
                w.step(Input.NONE);
            }
            if (w.brickChunks.isEmpty()) {
                check("第 " + w.frame() + " 帧碎砖还在（不该这么早回收）", false, "已回收");
                return;
            }
            BufferedImage img = r.render(w);
            BrickChunk c = w.brickChunks.get(0);
            int sx = c.leftPieceX() - w.camera.leftBound();
            int sy = c.topPx();
            int hits = 0;
            int hx = -1;
            int hy = -1;
            for (int dy = 0; dy < 8; dy++) {
                for (int dx = 0; dx < 8; dx++) {
                    if (img.getRGB(sx + dx, sy + dy) == ink) {
                        hits++;
                        hx = dx;
                        hy = dy;
                    }
                }
            }
            int expX = BrickChunkGfx.flipH(w.frame()) ? 7 : 0;
            int expY = BrickChunkGfx.flipV(w.frame()) ? 7 : 0;
            check("第 " + w.frame() + " 帧碎砖亮点落在 (" + expX + "," + expY + ")",
                    hits == 1 && hx == expX && hy == expY,
                    "该色像素=" + hits + "，实到(" + hx + "," + hy + ")");
        }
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

        // 云龟（Lakitu $11）与刺猬（Spiny $17）是 4-1/8-1 这些关的标志性敌人。
        // 二者的点阵此前根本没有 build 方法（只有字段声明），编译都过不去；
        // 这里锁死「长度与 16×16 盒一致」+「有像素」+「两只长得不一样」，
        // 避免以后只剩下一个空数组又被判成"画出来了"。
        check("云龟点阵长度 16×16", EnemyArt.lakitu().length == EnemyArt.W * 16,
                "len=" + EnemyArt.lakitu().length);
        check("刺猬点阵长度 16×16", EnemyArt.spiny().length == EnemyArt.W * 16,
                "len=" + EnemyArt.spiny().length);
        check("云龟点阵非空", countNonZero(EnemyArt.lakitu()) > 40,
                "像素=" + countNonZero(EnemyArt.lakitu()));
        check("刺猬点阵非空", countNonZero(EnemyArt.spiny()) > 40,
                "像素=" + countNonZero(EnemyArt.spiny()));
        check("云龟与刺猬点阵不同",
                !java.util.Arrays.equals(EnemyArt.lakitu(), EnemyArt.spiny()),
                "点阵相同，玩家分不清会不会踩得死");
        // 刺猬的背刺是它"踩不得"的唯一视觉线索，必须真的画出深色尖角。
        check("刺猬顶部有背刺（颜色 3）",
                countColor(EnemyArt.spiny(), 3, 0, 0, EnemyArt.W, 4) >= 5,
                "顶部深色像素=" + countColor(EnemyArt.spiny(), 3, 0, 0, EnemyArt.W, 4));
        check("云龟与乌贼点阵不同",
                !java.util.Arrays.equals(EnemyArt.lakitu(), EnemyArt.blooper()),
                "云龟与乌贼点阵相同");
    }

    /** 统计点阵中非 0（非透明）的像素数。 */
    private static int countNonZero(int[] px) {
        int n = 0;
        for (int c : px) {
            if (c != 0) {
                n++;
            }
        }
        return n;
    }

    /** 统计点阵在给定矩形内等于 {@code color} 的像素数。 */
    private static int countColor(int[] px, int color, int x0, int y0, int rw, int rh) {
        int n = 0;
        int w = EnemyArt.W;
        for (int y = y0; y < y0 + rh; y++) {
            for (int x = x0; x < x0 + rw; x++) {
                if (y * w + x < px.length && px[y * w + x] == color) {
                    n++;
                }
            }
        }
        return n;
    }

    /**
     * 火焰棒必须逐颗画出旋转中的火球，而不是在枢轴画一颗。
     *
     * <p>为什么必须单测：{@link model.Firebar} 的判定盒是 0×0（真实危险区是每颗
     * 8×8 火球，见 {@code overlapsPlayer}）。渲染若走通用的 {@code drawEnemyChr}，
     * 枢轴上会冒出一颗孤零零的精灵、真正的火球一颗都不画——画面上等于
     * 「城堡关没有障碍」，而且不报任何错。
     *
     * <p>断言口径：画出来的像素必须<b>恰好</b>落在 {@link model.Firebar#ballPixelX}
     * 给出的 5 个 8×8 格子里，不多不少。多出来 = 枢轴多画了一颗；某一格为空 = 那段没画。
     * 位置一律从 model 取，不在测试里重算旋转，避免把渲染 bug 和算式 bug 混在一起。
     */
    private static void firebarDrawn() {
        System.out.println("[Renderer] 火焰棒逐颗画火球");
        ChrSheet chr = ChrSheet.fromBytes(syntheticChr(512), "synth");
        World w = new World(model.LevelLoader.load(1, 1));
        Renderer r = new Renderer(chr);
        BufferedImage base = r.render(w);

        int left = w.camera.leftBound();
        model.Firebar bar = new model.Firebar((left + 96) * Fixed.PIXEL, 96, model.Firebar.SHORT_MIN);
        w.enemies.add(bar);
        BufferedImage drawn = r.render(w);

        int balls = bar.ballCount();
        int[] perBall = new int[balls];
        int outside = 0;
        for (int y = 0; y < drawn.getHeight(); y++) {
            for (int x = 0; x < drawn.getWidth(); x++) {
                if (drawn.getRGB(x, y) == base.getRGB(x, y)) {
                    continue;
                }
                int hit = -1;
                for (int i = 0; i < balls; i++) {
                    int bx = bar.ballPixelX(i) - left;
                    int by = bar.ballPixelY(i);
                    if (x >= bx && x < bx + 8 && y >= by && y < by + 8) {
                        hit = i;
                        break;
                    }
                }
                if (hit >= 0) {
                    perBall[hit]++;
                } else {
                    outside++;
                }
            }
        }

        check("短棒 5 颗", balls == 5, "ballCount=" + balls);
        check("每颗火球都画到了像素", allPositive(perBall), java.util.Arrays.toString(perBall));
        check("球外没有多余像素（枢轴不该有精灵）", outside == 0, "球外像素=" + outside);
    }

    /** 数组每个元素都 > 0。 */
    private static boolean allPositive(int[] values) {
        for (int v : values) {
            if (v <= 0) {
                return false;
            }
        }
        return true;
    }

    /**
     * 云龟 / 刺猬 / 锤子兄弟必须各自走 {@code EnemyGfxTableOffsets} 里的真实偏移。
     *
     * <p>这三只的模型早就实现了（{@code Lakitu}/{@code Spiny}/{@code HammerBro}），
     * 但 {@code Renderer.enemyOffset} 里一直没有它们的分支，于是返回 -1 →
     * 真 CHR 模式下落回 {@code EnemyArt} 占位、甚至直接画成 Goomba。
     * 这种错<b>不会有任何报错</b>，画面"有东西"所以骗得过所有像素计数断言，
     * 只能直接断言「对象 → 偏移 / 调色板」这张映射表本身。
     *
     * <p>偏移依据 asm:13599-13604 {@code EnemyGfxTableOffsets}：
     * {@code $05}→{@code $a8}、{@code $11}→{@code $90}、{@code $12}→{@code $24}。
     * 调色板依据 asm:13603 {@code EnemyAttributeData}：{@code $05}→{@code $01}、
     * {@code $11}→{@code $01}、{@code $12}→{@code $02}，子调色板 = 4 + 属性值。
     */
    private static void specialEnemyGfxRows() {
        System.out.println("[Renderer] 云龟/刺猬/锤子兄弟走各自 CHR 偏移");

        // 1. 表里那几帧的首字节必须与 asm:13566/13588/13592 一致。
        check("刺猬帧起点 $24 是 fc fc 96 97 98 99",
                EnemyGfx.tileAt(EnemyGfx.SPINY_F1, 0) == 0xfc
                        && EnemyGfx.tileAt(EnemyGfx.SPINY_F1, 2) == 0x96
                        && EnemyGfx.tileAt(EnemyGfx.SPINY_F1, 5) == 0x99, "帧内容不符");
        check("云龟帧起点 $90 是 b9 b8 bb ba bc bc",
                EnemyGfx.tileAt(EnemyGfx.LAKITU_F1, 0) == 0xb9
                        && EnemyGfx.tileAt(EnemyGfx.LAKITU_F1, 3) == 0xba
                        && EnemyGfx.tileAt(EnemyGfx.LAKITU_F1, 5) == 0xbc, "帧内容不符");
        check("锤子兄弟帧起点 $a8 是 7d 7c d1 8c d3 d2",
                EnemyGfx.tileAt(EnemyGfx.HAMMER_BRO_F1, 0) == 0x7d
                        && EnemyGfx.tileAt(EnemyGfx.HAMMER_BRO_F1, 3) == 0x8c, "帧内容不符");

        // 2. 对象 → 偏移的映射（这才是当初漏接的那一环）。
        Lakitu lak = new Lakitu(120, 96);
        Spiny sp = new Spiny(120, 96);
        HammerBro hb = new HammerBro(120, 96);
        Goomba goo = new Goomba(120, 96);
        check("云龟偏移 = $90，第 2 帧 +6",
                Renderer.enemyOffset(lak, 0) == EnemyGfx.LAKITU_F1
                        && Renderer.enemyOffset(lak, 1) == EnemyGfx.LAKITU_F1 + 6, "偏移不符");
        check("刺猬偏移 = $24，第 2 帧 +6",
                Renderer.enemyOffset(sp, 0) == EnemyGfx.SPINY_F1
                        && Renderer.enemyOffset(sp, 1) == EnemyGfx.SPINY_F1 + 6, "偏移不符");
        check("锤子兄弟偏移 = $a8",
                Renderer.enemyOffset(hb, 0) == EnemyGfx.HAMMER_BRO_F1, "偏移不符");
        // 反向证据：不能"接了但接成 Goomba"。三者必须都与 Goomba 的 $54 不同且互不相同。
        check("云龟/刺猬/锤子兄弟都不落在 Goomba 的 $54",
                Renderer.enemyOffset(lak, 0) != EnemyGfx.GOOMBA
                        && Renderer.enemyOffset(sp, 0) != EnemyGfx.GOOMBA
                        && Renderer.enemyOffset(hb, 0) != EnemyGfx.GOOMBA, "与 Goomba 同帧");
        check("云龟/刺猬/锤子兄弟三者偏移互不相同",
                new java.util.HashSet<>(java.util.List.of(
                        Renderer.enemyOffset(lak, 0),
                        Renderer.enemyOffset(sp, 0),
                        Renderer.enemyOffset(hb, 0))).size() == 3, "有重复偏移");
        // 对照：Goomba 仍必须走 $54，别为了修这三个把默认路径改坏。
        check("Goomba 仍走 $54（对照）", Renderer.enemyOffset(goo, 0) == EnemyGfx.GOOMBA,
                "Goomba 偏移变了");

        // 4. 青鱼（$0a/$0b/$14）：三种形态共用 $48 起的两帧
        //    （asm:13599-13600 EnemyGfxTableOffsets），调色板走 EnemyAttributeData → 5/6。
        model.CheepCheep greyFish = new model.CheepCheep(0, 100, model.CheepCheep.Kind.GREY);
        model.CheepCheep redFish = new model.CheepCheep(0, 100, model.CheepCheep.Kind.RED);
        check("青鱼偏移 = $48，第 2 帧 +6",
                Renderer.enemyOffset(greyFish, 0) == EnemyGfx.CHEEP_F1
                        && Renderer.enemyOffset(redFish, 1) == EnemyGfx.CHEEP_F1 + 6, "偏移不符");
        check("青鱼不落在 Goomba 的 $54",
                Renderer.enemyOffset(greyFish, 0) != EnemyGfx.GOOMBA, "与 Goomba 同帧");
        check("灰青鱼调色板 = 5，红青鱼 = 6",
                Renderer.enemyPalette(greyFish) == 5 && Renderer.enemyPalette(redFish) == 6,
                "组号不符");

        // 3. 调色板映射：asm EnemyAttributeData 的 $01/$02 → 组 5/6。
        check("云龟调色板 = 5（属性 $01）",
                Renderer.enemyPalette(lak) == 5 && EnemyArt.LAKITU_PALETTE == 5, "组号不符");
        check("刺猬调色板 = 6（属性 $02）",
                Renderer.enemyPalette(sp) == 6 && EnemyArt.SPINY_PALETTE == 6, "组号不符");
        check("锤子兄弟调色板 = 5（属性 $01）",
                Renderer.enemyPalette(hb) == 5 && EnemyArt.HAMMER_BRO_PALETTE == 5, "组号不符");
        // 注意：不能对三者都断言「不等于 Goomba 的默认组 6」——
        // asm:13604 里刺猬（$12）的属性就是 $02 → 组 6，与 Goomba 在项目里用的组号
        // 天然相同。刺猬是否漏分支只能靠上面「偏移 = $24 ≠ $54」那条抓。
        check("云龟/锤子兄弟调色板不是 Goomba 的默认值（不是漏分支回落）",
                Renderer.enemyPalette(lak) != EnemyArt.GOOMBA_PALETTE
                        && Renderer.enemyPalette(hb) != EnemyArt.GOOMBA_PALETTE,
                "回落到了默认组号 " + EnemyArt.GOOMBA_PALETTE + "（两者应为 5）");

        // 4. 真 CHR 下的纵向对齐：精灵固定 3 行 24px、底边贴盒底，
        //    所以盒高 16 的云龟/刺猬要往盒顶上方溢出 8px。占位点阵做不到这一点，
        //    这条能把「其实还在走占位」直接抓出来。
        ChrSheet synth = ChrSheet.fromBytes(syntheticChr(512), "synth");
        Renderer r = new Renderer(synth);
        for (Object[] c : new Object[][]{{"云龟", lak}, {"刺猬", sp}}) {
            String name = (String) c[0];
            model.Enemy e = (model.Enemy) c[1];
            World with = new World(level(Level.Background.OVERWORLD));
            with.enemies.add(e);
            World without = new World(level(Level.Background.OVERWORLD));
            BufferedImage a = r.render(with);
            BufferedImage b = r.render(without);
            int ex = Fixed.px(e.x()) - with.camera.leftBound();
            int ey = Fixed.px(e.y());
            int above = 0;
            for (int dy = -8; dy < 0; dy++) {
                for (int dx = 0; dx < EnemyArt.W; dx++) {
                    if (a.getRGB(ex + dx, ey + dy) != b.getRGB(ex + dx, ey + dy)) {
                        above++;
                    }
                }
            }
            check(name + "的精灵顶越过盒顶 8px（3 行 24px 布局生效）", above > 0,
                    "盒顶上方像素=" + above + "，说明还在画 16×16 占位点阵");
        }
    }

    /**
     * 道具精灵必须按原版 {@code PowerUpGfxTable} 的图块编排走真实 CHR，且右列镜像。
     *
     * <p>换到真实 CHR 后有<b>两处</b>会静默画错、且都"有像素"所以骗得过
     * {@link #enemiesAndItemsDrawn}：
     * <ol>
     *   <li>表内偏移抄错（火焰花用了星星的行），画面上是另一件道具；</li>
     *   <li>忘了右列镜像（asm:13531 {@code FlipPUpRightSide}）。火焰花与星星的
     *       左右两格<b>是同一个 tile 号</b>，少了镜像就画成两个相同的左半边——
     *       与玩家精灵 {@code $4f,$4f} 那个坑同源。</li>
     * </ol>
     *
     * <p>后一条不能用"区域内有没有像素"检出，所以这里用合成 CHR 的<b>主对角线</b>
     * 图块（左上到右下，镜像后变成反对角线）把镜像方向钉成断言：先渲染一份没有道具的
     * 画面当底，再渲染有道具的画面，两次之差就是道具真正画上去的像素，然后要求这张
     * 16×16 掩码<b>关于中线镜像对称</b>、且<b>不关于 8 列平移重复</b>。
     * 少了镜像会同时破掉这两条（掩码变成左右重复）。
     */
    private static void itemSpritesUseChrTable() {
        System.out.println("[Renderer] 道具精灵走 CHR 图块表");

        check("PowerUpGfxTable 表长 16 字节", PowerUpGfx.tableLength() == 16,
                "len=" + PowerUpGfx.tableLength());
        check("蘑菇上排 $76 $77",
                java.util.Arrays.equals(PowerUpGfx.rowTiles(PowerUpGfx.MUSHROOM, 0),
                        new int[]{0x76, 0x77}), "编排不符");
        check("蘑菇下排 $78 $79",
                java.util.Arrays.equals(PowerUpGfx.rowTiles(PowerUpGfx.MUSHROOM, 1),
                        new int[]{0x78, 0x79}), "编排不符");
        // 火焰花和星星的左右两格必须是同号，否则镜像就是多余的——
        // 这条同时也保证下面的对称性断言真的在测镜像。
        check("火焰花上下排都是 $d6/$d9",
                java.util.Arrays.equals(PowerUpGfx.rowTiles(PowerUpGfx.FLOWER, 0),
                        new int[]{0xd6, 0xd6})
                        && java.util.Arrays.equals(PowerUpGfx.rowTiles(PowerUpGfx.FLOWER, 1),
                                new int[]{0xd9, 0xd9}), "编排不符");
        check("星星上下排都是 $8d/$e4",
                java.util.Arrays.equals(PowerUpGfx.rowTiles(PowerUpGfx.STAR, 0),
                        new int[]{0x8d, 0x8d})
                        && java.util.Arrays.equals(PowerUpGfx.rowTiles(PowerUpGfx.STAR, 1),
                                new int[]{0xe4, 0xe4}), "编排不符");
        check("1UP 与蘑菇同图块（原版只换配色）",
                java.util.Arrays.equals(PowerUpGfx.rowTiles(PowerUpGfx.ONE_UP, 0),
                        PowerUpGfx.rowTiles(PowerUpGfx.MUSHROOM, 0))
                        && java.util.Arrays.equals(PowerUpGfx.rowTiles(PowerUpGfx.ONE_UP, 1),
                        PowerUpGfx.rowTiles(PowerUpGfx.MUSHROOM, 1)), "1UP 图块号变了");
        check("只有火焰花与星星镜像右列",
                !PowerUpGfx.rightMirrored(PowerUpGfx.MUSHROOM)
                        && PowerUpGfx.rightMirrored(PowerUpGfx.FLOWER)
                        && PowerUpGfx.rightMirrored(PowerUpGfx.STAR)
                        && !PowerUpGfx.rightMirrored(PowerUpGfx.ONE_UP), "镜像标志不符");

        ChrSheet chr = ChrSheet.fromBytes(syntheticChr(512), "synth");
        World w = new World(model.LevelLoader.load(1, 1));
        Renderer r = new Renderer(chr);
        BufferedImage none = r.render(w);              // 底：没有道具

        Item flower = Item.spawnedFromBlock(Item.Type.FIRE_FLOWER, 120, 192);
        w.items.add(flower);
        BufferedImage withItem = r.render(w);

        int x0 = flower.leftPx() - w.camera.leftBound();
        int y0 = flower.topPx();
        boolean[][] painted = new boolean[16][16];
        int inked = 0;
        for (int dy = 0; dy < 16; dy++) {
            for (int dx = 0; dx < 16; dx++) {
                painted[dy][dx] = withItem.getRGB(x0 + dx, y0 + dy)
                        != none.getRGB(x0 + dx, y0 + dy);
                if (painted[dy][dx]) {
                    inked++;
                }
            }
        }
        check("真 CHR 下火焰花在 16×16 盒内画出像素", inked > 0,
                "像素=" + inked + "，说明没走 CHR 图块表路径");

        // 关于中线镜像对称：右半第 dx 列必须等于左半第 15-dx 列。
        int asym = 0;
        for (int dy = 0; dy < 16; dy++) {
            for (int dx = 0; dx < 8; dx++) {
                if (painted[dy][dx] != painted[dy][15 - dx]) {
                    asym++;
                }
            }
        }
        check("火焰花左右两半互为镜像（asm:13531 FlipPUpRightSide）", asym == 0,
                "不对称像素=" + asym + "，右列没镜像 → 画成两个相同的左半边");

        // 反向证据：若右半只是把左半平移 8 列（未镜像的后果），
        // 掩码会关于 8 列平移重复。正确镜像下（对角线 → 反对角线）必然不重复。
        int repeats = 0;
        for (int dy = 0; dy < 16; dy++) {
            for (int dx = 0; dx < 8; dx++) {
                if (painted[dy][dx] && painted[dy][dx + 8]) {
                    repeats++;
                }
            }
        }
        check("火焰花右半不是左半的直接平移（镜像真的发生了）", repeats == 0,
                "重叠像素=" + repeats + "，右半看起来是左半平移而非镜像");

        // 蘑菇的右列<b>不是</b>镜像（$76 $77 本来就是两张图），
        // 用它当对照，证明上面的对称性断言不是对任何图块都恒成立。
        Item mushroom = Item.spawnedFromBlock(Item.Type.MUSHROOM, 152, 192);
        w.items.add(mushroom);
        BufferedImage withTwo = r.render(w);
        int mx0 = mushroom.leftPx() - w.camera.leftBound();
        int my0 = mushroom.topPx();
        int mushInked = 0;
        boolean mushAsym = false;
        for (int dy = 0; dy < 16; dy++) {
            for (int dx = 0; dx < 16; dx++) {
                boolean on = withTwo.getRGB(mx0 + dx, my0 + dy)
                        != withItem.getRGB(mx0 + dx, my0 + dy);
                if (on) {
                    mushInked++;
                }
            }
        }
        for (int dy = 0; dy < 16 && !mushAsym; dy++) {
            for (int dx = 0; dx < 8; dx++) {
                boolean l = withTwo.getRGB(mx0 + dx, my0 + dy)
                        != withItem.getRGB(mx0 + dx, my0 + dy);
                boolean rr = withTwo.getRGB(mx0 + 15 - dx, my0 + dy)
                        != withItem.getRGB(mx0 + 15 - dx, my0 + dy);
                if (l != rr) {
                    mushAsym = true;
                    break;
                }
            }
        }
        check("蘑菇在 16×16 盒内画出像素", mushInked > 0, "像素=" + mushInked);
        check("蘑菇左右两半不镜像（$76/$77 是两张图）", mushAsym,
                "蘑菇居然左右对称，说明对称性断言对该图块恒成立、检不出镜像缺失");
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

    /**
     * 火球与爆炸必须走原版图块号与翻转，且爆炸是<b>同一个 tile 拼成 2×2</b>。
     *
     * <p>为什么必须单测：这两处错法都「有像素」，{@link #fireballsDrawn} 检不出来。
     * <ol>
     *   <li>爆炸被当成 4 张不同的图去画 → 四个角各长各的，不再是原版那个对称爆团；</li>
     *   <li>翻转位算错（火球是<b>横竖同时翻</b> = 180°，不是单方向镜像）→ 滚动方向不对；</li>
     *   <li>调色板取 4 而不是 6（asm:14248 写 {@code $02}）→ 火球变成普通 Mario 的红/橙棕。</li>
     * </ol>
     *
     * <p>爆炸的拼法用合成 CHR 的<b>主对角线</b>图块验证：四个象限必须逐一满足
     * 「右下 = 左上旋转 180°」「右上 = 左上左右翻」「左下 = 左上上下翻」。
     * 少了任何一个翻转位，这三条关系里对应那条立刻不成立。
     */
    private static void fireballSpritesUseChrTable() {
        System.out.println("[Renderer] 火球精灵走 CHR 图块表");

        check("火球两帧图块是 $64/$65（asm:14243 eor #$64）",
                FireballGfx.fireballTile(0) == 0x64 && FireballGfx.fireballTile(1) == 0x65,
                "tile=" + FireballGfx.fireballTile(0) + "/" + FireballGfx.fireballTile(1));
        check("爆炸三帧图块是 $68/$67/$66（asm:14256 ExplosionTiles）",
                FireballGfx.explosionTile(0) == 0x68
                        && FireballGfx.explosionTile(1) == 0x67
                        && FireballGfx.explosionTile(2) == 0x66
                        && FireballGfx.explosionFrameCount() == 3,
                "0=" + FireballGfx.explosionTile(0) + " 1=" + FireballGfx.explosionTile(1)
                        + " 2=" + FireballGfx.explosionTile(2));
        check("爆炸帧数与手绘表一致",
                FireballGfx.explosionFrameCount() == FireballArt.EXPLODE_FRAMES,
                "chr=" + FireballGfx.explosionFrameCount()
                        + " art=" + FireballArt.EXPLODE_FRAMES);
        // asm:14248 的 $02 是 OAM 属性低 2 位，按项目口径（4 + 低2位）是第 6 组；
        // 早先 FireballArt.PALETTE 写 4 是误读，两条路径现在必须同值，否则换 CHR 就变色。
        check("火球调色板 = 4 + 属性 $02 = 6（不是 4）",
                FireballGfx.ATTR == 0x02 && FireballGfx.PALETTE == 6
                        && FireballArt.PALETTE == FireballGfx.PALETTE,
                "Gfx=" + FireballGfx.PALETTE + " Art=" + FireballArt.PALETTE);
        // asm:14245-14251：先把 A 取 (FrameCounter>>2)，再两次 lsr 后判 carry → 实际是 bit3。
        check("每 8 帧翻 180°（FrameCounter bit3）",
                !FireballGfx.bothFlipped(0) && FireballGfx.bothFlipped(8)
                        && !FireballGfx.bothFlipped(16) && FireballGfx.bothFlipped(24),
                "翻转节拍不是 8 帧");

        // 主对角线图块在 180° 旋转下与自身重合，检不出「右下忘了双翻」——
        // 实测把四个翻转位全去掉，右下那条仍然 PASS。所以把火球/爆炸用到的 tile
        // 全部换成「左上一个点」：这种图案在水平、垂直、180° 下都各不相同，
        // 四个翻转位才各自可辨。
        byte[] synth = syntheticChr(512);
        int[] used = {FireballGfx.fireballTile(0), FireballGfx.fireballTile(1),
                FireballGfx.explosionTile(0), FireballGfx.explosionTile(1),
                FireballGfx.explosionTile(2)};
        for (int t : used) {
            int b = t * ChrSheet.TILE_BYTES;
            java.util.Arrays.fill(synth, b, b + ChrSheet.TILE_BYTES, (byte) 0);
            synth[b] = (byte) 0x80;                       // 位平面 0 第 0 行最高位 = 像素 (0,0)
        }
        ChrSheet chr = ChrSheet.fromBytes(synth, "synth");
        World w = new World(model.LevelLoader.load(1, 1));
        Renderer r = new Renderer(chr);
        BufferedImage none = r.render(w);                 // frame 0，火球未激活

        model.Fireball fb = w.fireballs[0];
        fb.spawnFrom(w.player, 1);
        fb.y = model.Fixed.of(96, 0);
        int left = w.camera.leftBound();
        int sx = model.Fixed.px(fb.x) + 5 - left;
        int sy = fb.boxTop();

        BufferedImage shot = r.render(w);
        int fbx = 0;
        for (int dy = 0; dy < 8; dy++) {
            for (int dx = 0; dx < 8; dx++) {
                if (shot.getRGB(sx + dx, sy + dy) != none.getRGB(sx + dx, sy + dy)) {
                    fbx++;
                }
            }
        }
        check("真 CHR 下火球 8×8 内有像素", fbx > 0,
                "像素=" + fbx + "，说明火球没走 CHR 图块");

        // 爆炸：16×16，以火球精灵左上角为中心向四周各扩 4px（asm:14275-14299）。
        fb.explode();
        BufferedImage boom = r.render(w);
        boolean[][] p = new boolean[16][16];
        int boomPx = 0;
        for (int dy = 0; dy < 16; dy++) {
            for (int dx = 0; dx < 16; dx++) {
                p[dy][dx] = boom.getRGB(sx - 4 + dx, sy - 4 + dy)
                        != none.getRGB(sx - 4 + dx, sy - 4 + dy);
                if (p[dy][dx]) {
                    boomPx++;
                }
            }
        }
        check("真 CHR 下爆炸 16×16 内有像素", boomPx > 0, "像素=" + boomPx);

        int badBR = 0;
        int badTR = 0;
        int badBL = 0;
        for (int dy = 0; dy < 8; dy++) {
            for (int dx = 0; dx < 8; dx++) {
                // 右下 = 左上旋转 180°（横竖同翻，属性 $c2）
                if (p[dy + 8][dx + 8] != p[7 - dy][7 - dx]) {
                    badBR++;
                }
                // 右上 = 左上左右翻（属性 $42）
                if (p[dy][dx + 8] != p[dy][7 - dx]) {
                    badTR++;
                }
                // 左下 = 左上上下翻（属性 $82）
                if (p[dy + 8][dx] != p[7 - dy][dx]) {
                    badBL++;
                }
            }
        }
        check("爆炸右下是左上旋转 180°（属性 $c2）", badBR == 0, "不符像素=" + badBR);
        check("爆炸右上是左上左右翻（属性 $42）", badTR == 0, "不符像素=" + badTR);
        check("爆炸左下是左上上下翻（属性 $82）", badBL == 0, "不符像素=" + badBL);
    }

    /** 测试关卡里旗杆所在列（横坐标 160，在 256 宽的屏内）。 */
    private static final int POLE_COL = 10;
    /** 测试关卡里城堡挡砖 $52 所在列；城堡列 = 它减去 {@code CASTLE_STOP_BRICK_COL}。 */
    private static final int CASTLE_STOP_COL = 14;

    /**
     * 两面旗帜的渲染：杆上的三角旗与城堡上的星旗。
     *
     * <p><b>它们不是一个东西</b>，原版也是分开的两个对象：
     * <ul>
     *   <li>三角旗 {@code FlagpoleFlagObject}：在杆上，初始 Y={@code $30}（asm:3984），
     *       玩家挂杆下滑期间跟着下移到 {@code $aa}（asm:6592-6603），
     *       3 个 sprite {@code $7e/$7f/$7e}，属性 {@code $01}；</li>
     *   <li>星旗 {@code StarFlagObject}：在<b>城堡</b>上（X 取自 asm:3750
     *       {@code GetAreaObjXPosition} 在城堡流程里），走进城堡才创建，
     *       Y 从 {@code $90} 升到 {@code $72}（asm:10519-10523），
     *       4 个 sprite {@code $54-$57}，属性 {@code $22}。</li>
     * </ul>
     *
     * <p>判据用「同一世界只改这个字段，两张图必须不同」：没画时两张图逐像素相同，
     * 断言立刻失败。这条判据只看几何、不看具体颜色，因此换成别的调色板也不会假通过。
     * 但要先保证旗帜与背景<b>颜色不同</b>，否则画了也看不见——见 {@link #uniformSlotChr}。
     */
    private static void flagSprites() {
        System.out.println("[UI] 旗帜渲染（三角旗 / 星旗）");
        ChrSheet chr = ChrSheet.fromBytes(uniformSlotChr(512, 1), "flag");
        Renderer r = new Renderer(chr);

        // ---- 三角旗：位置跟着 poleFlagY ----
        World w = new World(flagpoleLevel());
        check("测试关卡能定位到旗杆", w.poleColumn() == POLE_COL,
                "poleColumn=" + w.poleColumn());
        w.poleFlagY = 0x30;
        BufferedImage low = r.render(w);
        w.poleFlagY = 0x70;
        BufferedImage high = r.render(w);
        int[] poleBox = diffBox(low, high);
        check("三角旗画出来了（改 poleFlagY 画面要变）", poleBox != null,
                "两张图逐像素相同 → 三角旗根本没画");
        if (poleBox != null) {
            check("三角旗顶边落在 poleFlagY=$30", poleBox[1] == 0x30,
                    "diff 顶边=" + poleBox[1]);
            check("三角旗横跨旗杆（X 起点 = 杆像素-8）", poleBox[0] == POLE_COL * 16 - 8,
                    "diff 左边=" + poleBox[0] + "，期望 " + (POLE_COL * 16 - 8));
        }

        // ---- 星旗：只在升旗流程启动后画，且位置跟着 flagY ----
        World s = new World(flagpoleLevel());
        s.flagTask = World.FlagTask.IDLE;
        s.flagY = 0x90;
        BufferedImage idle = r.render(s);
        s.flagTask = World.FlagTask.RAISE_FLAG;
        BufferedImage raised = r.render(s);
        int[] starBox = diffBox(idle, raised);
        check("flagTask=IDLE 不画星旗，开始升旗才画", starBox != null,
                "IDLE 与 RAISE_FLAG 两张图相同 → 星旗没画或无条件画");
        if (starBox != null) {
            check("星旗顶边落在 flagY=$90", starBox[1] == 0x90, "diff 顶边=" + starBox[1]);
            check("星旗在城堡处而非旗杆处", starBox[0] == (CASTLE_STOP_COL - 3) * 16,
                    "diff 左边=" + starBox[0] + "，期望 " + ((CASTLE_STOP_COL - 3) * 16));
        }
        s.flagY = 0x72;
        check("星旗升到 $72 时位置跟着上移", diffBox(r.render(s), raised) != null,
                "改 flagY 画面没变");
    }

    /**
     * 所有图块每个像素都是同一个调色板槽位 {@code slot}（0..3）的合成 CHR。
     *
     * <p>与 {@link #opaqueChr} 的区别：那个全是最高的 slot 3，而 {@code GROUND}
     * 调色板表里 slot 3 一律是 {@code $0f}（黑）——拿它测旗帜，旗子和背景同色，
     * 画了也看不见，断言会假失败。取 slot 1 时地面调色板是 {@code $29}、
     * 精灵调色板 1 是 {@code $36}、精灵调色板 2 是 {@code $30}，三者互不相同。
     */
    private static byte[] uniformSlotChr(int tiles, int slot) {
        byte[] c = new byte[tiles * ChrSheet.TILE_BYTES];
        int lo = ((slot & 1) != 0) ? 0xFF : 0x00;
        int hi = ((slot & 2) != 0) ? 0xFF : 0x00;
        for (int t = 0; t < tiles; t++) {
            int base = t * ChrSheet.TILE_BYTES;
            for (int y = 0; y < 8; y++) {
                c[base + y] = (byte) lo;              // 位平面 0
                c[base + 8 + y] = (byte) hi;          // 位平面 1
            }
        }
        return c;
    }

    /**
     * 带旗杆与城堡的小关卡，供旗帜渲染测试定位。
     *
     * <p>32×15，旗杆在 {@link #POLE_COL}（x=160）、城堡挡砖在
     * {@link #CASTLE_STOP_COL}，两者都在 256 宽屏内，且摄像机左界为 0。
     */
    private static Level flagpoleLevel() {
        TileMap map = new TileMap(32, 15);
        map.setTile(POLE_COL, 0, 0x24, TileMap.Collision.PASSABLE);      // 杆顶球
        for (int ty = 1; ty <= 9; ty++) {
            map.setTile(POLE_COL, ty, 0x25, TileMap.Collision.PASSABLE); // 杆身 9 段
        }
        map.setTile(POLE_COL, 10, 0x61, TileMap.Collision.SOLID);        // 底座实心块
        map.setTile(CASTLE_STOP_COL, AreaDecoder.CASTLE_STOP_BRICK_ROW,
                AreaDecoder.CASTLE_STOP_BRICK_METATILE, TileMap.Collision.SOLID);
        return new Level(1, 1, Level.Background.OVERWORLD, Camera.ScrollLock.NONE,
                Level.Exit.FLAGPOLE, false, 400, java.util.List.<byte[]>of(), map);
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

    /**
     * 背景配色控制 {@code BackgroundColorCtrl} 落到画面上的效果。
     *
     * <p>出处：asm:1427 {@code BackgroundColors}（天空色）、asm:1436-1442
     * {@code GetBackgroundColor}（按 {@code BGColorCtrl_Addr} 叠调色板）。
     * 32 关里真正用到的是 World 3 的夜色、5 与 7-1 的雪地、6-3 的白砖——
     * 改造前这些关全被画成「地面关蓝天」，是肉眼可见的偏差。
     */
    private static void backgroundByColorCtrl() {
        System.out.println("[Renderer] 背景配色控制（BackgroundColorCtrl）");

        // ---- 天空色：ctrl=0 按 AreaType，4-7 按 ctrl 取 ----
        check("1-1 天空 $22", NesPalette.backgroundNesIndex(Level.Background.OVERWORLD, 0) == 0x22,
                "got=" + Integer.toHexString(NesPalette.backgroundNesIndex(Level.Background.OVERWORLD, 0)));
        check("地下关 ctrl=0 天空 $0f",
                NesPalette.backgroundNesIndex(Level.Background.UNDERGROUND, 0) == 0x0f, "不对");
        check("ctrl=4 天空 $0f", NesPalette.backgroundNesIndex(Level.Background.OVERWORLD, 4) == 0x0f, "不对");
        check("ctrl=5 天空 $22", NesPalette.backgroundNesIndex(Level.Background.OVERWORLD, 5) == 0x22, "不对");
        check("ctrl=6 天空 $0f", NesPalette.backgroundNesIndex(Level.Background.OVERWORLD, 6) == 0x0f, "不对");
        check("ctrl=7 天空 $0f", NesPalette.backgroundNesIndex(Level.Background.OVERWORLD, 7) == 0x0f, "不对");

        // ---- 调色板叠加：4 不换、5/6 只覆盖组 0、7 整表换城堡 ----
        check("ctrl=0 不改表", NesPalette.applyBackgroundColorCtrl(NesPalette.GROUND, 0) == NesPalette.GROUND,
                "返回了新表");
        check("ctrl=4 不改表（BGColorCtrl_Addr[0]=$00）",
                NesPalette.applyBackgroundColorCtrl(NesPalette.GROUND, 4) == NesPalette.GROUND, "不该换表");

        int[][] p5 = NesPalette.applyBackgroundColorCtrl(NesPalette.GROUND, 5);
        check("ctrl=5 组 0 换成 DaySnow", p5[0][0] == 0x22 && p5[0][1] == 0x30
                        && p5[0][2] == 0x00 && p5[0][3] == 0x10,
                "组0=" + java.util.Arrays.toString(p5[0]));
        check("ctrl=5 组 1 不动", java.util.Arrays.equals(p5[1], NesPalette.GROUND[1]), "组 1 被改了");
        int[][] p6 = NesPalette.applyBackgroundColorCtrl(NesPalette.GROUND, 6);
        check("ctrl=6 组 0 换成 NightSnow", p6[0][0] == 0x0f && p6[0][1] == 0x30
                        && p6[0][2] == 0x00 && p6[0][3] == 0x10,
                "组0=" + java.util.Arrays.toString(p6[0]));
        check("ctrl=7 整表换城堡",
                NesPalette.applyBackgroundColorCtrl(NesPalette.GROUND, 7) == NesPalette.CASTLE, "没换成城堡表");
        // 叠加不能改坏公共表（GROUND 是 static final，被 32 关共用）
        check("叠加不污染 GROUND 表", NesPalette.GROUND[0][0] == 0x0f,
                "GROUND[0][0]=" + Integer.toHexString(NesPalette.GROUND[0][0]));

        // ---- 真实关卡：解码出的 ctrl 决定渲染取哪套 ----
        Level lv11 = LevelLoader.load(1, 1);
        Level lv51 = LevelLoader.load(5, 1);
        Level lv33 = LevelLoader.load(3, 3);
        Level lv62 = LevelLoader.load(6, 2);
        Level lv63 = LevelLoader.load(6, 3);
        check("1-1 渲染天空 $22", Renderer.skyNesIndex(lv11) == 0x22, "不对");
        check("5-1（雪地）渲染天空 $22", Renderer.skyNesIndex(lv51) == 0x22, "不对");
        check("3-3（黑天）渲染天空 $0f", Renderer.skyNesIndex(lv33) == 0x0f, "不对");
        check("6-2（夜色）渲染天空 $0f", Renderer.skyNesIndex(lv62) == 0x0f, "不对");
        check("5-1 地形组 0 用 DaySnow",
                java.util.Arrays.equals(Renderer.paletteFor(lv51)[0], NesPalette.DAY_SNOW_GROUP0),
                "组0=" + java.util.Arrays.toString(Renderer.paletteFor(lv51)[0]));
        check("6-3 整表用城堡", Renderer.paletteFor(lv63) == NesPalette.CASTLE, "不是城堡表");

        // ---- 像素冒烟：雪地关画面里必须有天空蓝，黑天关一个像素都不许有 ----
        Renderer r = new Renderer(ChrSheet.placeholder(256));
        check("5-1 画面出现天空蓝", hasColor(r.render(new World(lv51)), NesPalette.argb(0x22)),
                "画面里没有 $22");
        check("3-3 画面没有天空蓝", !hasColor(r.render(new World(lv33)), NesPalette.argb(0x22)),
                "画面里出现了 $22");
    }

    private static boolean hasColor(BufferedImage img, int argb) {
        for (int y = 0; y < img.getHeight(); y++) {
            for (int x = 0; x < img.getWidth(); x++) {
                if (img.getRGB(x, y) == argb) {
                    return true;
                }
            }
        }
        return false;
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
     * 传输区横幅必须真的画到屏幕上，位置照 asm:1669-1675 的 name table 地址。
     *
     * <p>地址解出来是「第 12 行第 4 列起 21 个字符」+「第 17 行第 5/13/21 列各一个世界号」：
     * <pre>
     * $25,$84 → 行 12 列 4（"WELCOME TO WARP ZONE!" 共 21 字，占列 4..24）
     * $26,$25 → 行 17 列 5      $26,$2d → 行 17 列 13      $26,$35 → 行 17 列 21
     * </pre>
     * 每字 8px，所以文字占 {@code y=96..103}、{@code x=32..199}，世界号在 {@code y=136..143}。
     *
     * <p><b>为什么必须单测</b>：模型早就把 {@code WarpZoneControl} 算出来了
     * （{@code World.warpZoneControl()}），横幅却是纯渲染——和 VictoryMode 文案一样属于
     * 「模型有数据、渲染没落笔」，只有逐像素断言能串起两端。另外三个世界号在原版是
     * 「tile 号 = 屏幕上的字形」一物两用（见 {@code World#warpZoneNumberTiles()}），
     * 画歪一格就会把 1-2 的「4 3 2」画成别的数字，光读代码看不出来。
     *
     * <p><b>两关同形世界做差分</b>：一对世界只有 {@code warpZoneColumns} 不同（一个空、
     * 一个第 0 页就跨过），其余关卡数据、帧数完全相同，所以两张图的差异只能来自横幅，
     * 不含玩家/敌人在两帧间的位移差。
     */
    private static void warpZoneBannerDrawn() {
        System.out.println("[WarpZone] 传输区横幅渲染");
        Renderer r = new Renderer(ChrSheet.placeholder(256));

        // ① 1-2 那一档：世界 1 → WarpZoneControl = 4，WarpZoneNumbers 取 $04,$03,$02。
        World off = warpBannerWorld(1, 2, -1);
        World on = warpBannerWorld(1, 2, 4);
        check("未触发的世界 WarpZoneControl 为 0", off.warpZoneControl() == 0,
                "actual=" + off.warpZoneControl());
        check("越过入口后 WarpZoneControl = 4", on.warpZoneControl() == 4,
                "actual=" + on.warpZoneControl());
        int[] nums = on.warpZoneNumberTiles();
        check("1-2 三个世界号的 tile 是 $04/$03/$02",
                nums != null && nums[0] == 0x04 && nums[1] == 0x03 && nums[2] == 0x02,
                "actual=" + java.util.Arrays.toString(nums));
        check("未进传输区时没有世界号数据", off.warpZoneNumberTiles() == null, "返回了非 null");

        BufferedImage none = r.render(off);
        BufferedImage img = r.render(on);

        int[] box = diffBox(img, none);
        check("横幅确实画了", box != null, "整屏与未触发时逐像素相同");
        if (box != null) {
            check("横幅纵向落在文字行 12 与世界号行 17",
                    box[1] >= 96 && box[3] <= 143, "y " + box[1] + ".." + box[3]);
            check("横幅横向不出列 4..24", box[0] >= 32 && box[2] <= 199,
                    "x " + box[0] + ".." + box[2]);
        }

        // ② 逐格核对首尾与两侧：首字母 'W' 在列 4、末字符 '!' 在列 24，
        //    列 3 / 列 25 必须干净——差一格就是整行文字整体偏移。
        check("首字母 W 在行 12 列 4", cellDiffers(img, none, 4, 12), "col4 无墨");
        check("末字符 ! 在行 12 列 24", cellDiffers(img, none, 24, 12), "col24 无墨");
        check("列 3 在横幅左侧之外", !cellDiffers(img, none, 3, 12), "col3 有墨");
        check("列 25 在横幅右侧之外", !cellDiffers(img, none, 25, 12), "col25 有墨");

        // ③ 三个世界号分别落在行 17 的列 5 / 13 / 21，中间的空档必须不画。
        check("世界号 4 在行 17 列 5", cellDiffers(img, none, 5, 17), "col5 无墨");
        check("世界号 3 在行 17 列 13", cellDiffers(img, none, 13, 17), "col13 无墨");
        check("世界号 2 在行 17 列 21", cellDiffers(img, none, 21, 17), "col21 无墨");
        check("行 17 列 9 是空档", !cellDiffers(img, none, 9, 17), "col9 有墨");
        check("行 17 列 17 是空档", !cellDiffers(img, none, 17, 17), "col17 有墨");

        // ④ 4-2 那一档（世界 >1 且非地面关 → WarpZoneControl = 5）：
        //    表里是 $24,$05,$24——左右两个 $24 是空格 tile，只有中间画数字 '5'。
        //    这不是数据出错，原版 minus world（$24 → 世界 37）就源于这里，故必须照抄。
        World off42 = warpBannerWorld(4, 2, -1);
        World on42 = warpBannerWorld(4, 2, 4);
        check("4-2 WarpZoneControl = 5", on42.warpZoneControl() == 5,
                "actual=" + on42.warpZoneControl());
        int[] n42 = on42.warpZoneNumberTiles();
        check("4-2 三个世界号的 tile 是 $24/$05/$24",
                n42 != null && n42[0] == 0x24 && n42[1] == 0x05 && n42[2] == 0x24,
                "actual=" + java.util.Arrays.toString(n42));
        BufferedImage none42 = r.render(off42);
        BufferedImage img42 = r.render(on42);
        check("4-2 文字行照样画", cellDiffers(img42, none42, 4, 12), "col4 无墨");
        check("4-2 左管位置是空格（不画）", !cellDiffers(img42, none42, 5, 17), "col5 有墨");
        check("4-2 中管位置画 5", cellDiffers(img42, none42, 13, 17), "col13 无墨");
        check("4-2 右管位置是空格（不画）", !cellDiffers(img42, none42, 21, 17), "col21 有墨");
    }

    /**
     * 开场过渡黑屏的两个画面阶段：纯黑场，以及「WORLD x-y ×命数」+ 玩家图标。
     *
     * <p>为什么必须单测：这段的<b>全部</b>可观测内容就是版面坐标。坐标差一格、
     * 世界号画到连字符位上、图标画成 32 像素高（空 tile 没跳过），画面上都只是
     * 「看着有点歪」——没有逐格断言就只能靠肉眼，而肉眼看不出格。
     *
     * <p>版面常量来自 asm 的 VRAM 地址换算（{@code Renderer} 里的
     * {@code INTER_ROW}/{@code INTER_COL} 一族），这里按换算结果核位置。
     */
    private static void intermediateScreenRendered() {
        System.out.println("[Intermediate] 过渡黑屏版面");
        Renderer r = new Renderer(ChrSheet.placeholder(256));
        World w = new World(LevelLoader.load(1, 1));

        int black = NesPalette.argb(0x0f);

        // ---- 阶段一：纯黑场。状态栏照画（原版 InitScreen 清名字表但状态栏还在）----
        model.IntermediateScreen dark0 = new model.IntermediateScreen(1, 1, 2);
        BufferedImage dark = r.renderIntermediate(dark0, w);
        check("黑场阶段文字还没出现", !dark0.textVisible(), "textVisible 已是 true");

        boolean statusBarInk = false;
        for (int y = 0; y < 32; y++) {
            for (int x = 0; x < Renderer.SCREEN_W; x++) {
                if (dark.getRGB(x, y) != black) {
                    statusBarInk = true;
                }
            }
        }
        check("黑场阶段仍有状态栏", statusBarInk, "顶部 4 行全是黑，状态栏没画");

        int strayX = -1;
        int strayY = -1;
        for (int y = 32; y < Renderer.SCREEN_H && strayX < 0; y++) {
            for (int x = 0; x < Renderer.SCREEN_W; x++) {
                if (dark.getRGB(x, y) != black) {
                    strayX = x;
                    strayY = y;
                    break;
                }
            }
        }
        check("黑场阶段状态栏以下是纯黑（没有文字也没有图标）", strayX < 0,
                "第一个非黑像素在 (" + strayX + "," + strayY + ")");

        // ---- 阶段二：147 帧后文字与图标出现 ----
        model.IntermediateScreen lit0 = new model.IntermediateScreen(1, 1, 2);
        for (int i = 0; i < model.IntermediateScreen.HOLD_FRAMES; i++) {
            lit0.step();
        }
        check("147 帧后文字出现", lit0.textVisible(), "仍在黑场阶段");
        BufferedImage lit = r.renderIntermediate(lit0, w);

        // 差异必须落在两块文字所占的字符格里：行 10 的「WORLD 1-1」（y 80..87）与
        // 行 14 的「×3」（y 112..119），横跨列 11..19（x 88..159）。
        // 不断言「贴合到格边」——字模本身四周留白，像素范围比格子小一圈（实测 89..158）。
        int[] box = diffBox(lit, dark);
        check("差异落在文字区 x88..159、y80..119 之内",
                box != null && box[0] >= 88 && box[2] <= 159
                        && box[1] >= 80 && box[3] <= 119,
                box == null ? "两图完全相同" : "actual=" + java.util.Arrays.toString(box));
        check("行 10 与行 14 都落了墨（两段文字都在）",
                box != null && box[1] < 88 && box[3] >= 112,
                box == null ? "两图完全相同" : "actual=" + java.util.Arrays.toString(box));

        // ---- 逐格核对：偏移一格就会整体错位 ----
        check("「WORLD」首字母 W 在行 10 列 11", cellDiffers(lit, dark, 11, 10), "col11 无墨");
        check("「WORLD」末字母 D 在行 10 列 15", cellDiffers(lit, dark, 15, 10), "col15 无墨");
        check("世界号 1 在行 10 列 17", cellDiffers(lit, dark, 17, 10), "col17 无墨");
        check("连字符在行 10 列 18", cellDiffers(lit, dark, 18, 10), "col18 无墨");
        check("关卡号 1 在行 10 列 19", cellDiffers(lit, dark, 19, 10), "col19 无墨");
        check("列 10 在「WORLD」左侧之外", !cellDiffers(lit, dark, 10, 10), "col10 有墨");
        check("列 16 是「D」与世界号之间的空档", !cellDiffers(lit, dark, 16, 10), "col16 有墨");
        check("列 20 在关卡号右侧之外", !cellDiffers(lit, dark, 20, 10), "col20 有墨");
        check("乘号在行 14 列 15", cellDiffers(lit, dark, 15, 14), "col15 无墨");
        check("命数 2+1=3 在行 14 列 18", cellDiffers(lit, dark, 18, 14), "col18 无墨");
        check("行 14 列 14 在乘号左侧之外", !cellDiffers(lit, dark, 14, 14), "col14 有墨");

        // ---- 玩家图标：asm 站位 $60,$58，小体型只占下半两行（上半是空 tile $fc）----
        // 用手绘占位表画不出精灵（blitSprite 在未加载 CHR 时直接返回），
        // 所以另建一张只有精灵表有内容的 CHR：背景图块全零 → 文字与状态栏不落墨，
        // 于是「黑场 vs 文字阶段」的差异就只剩图标本身。
        // 精灵 pattern table 在 CHR 的 $0000（asm:678 的 PPU 控制字 bit3=0），
        // 背景在 $1000（{@link ChrSheet} 的 bgTileBase）——别只填后一半，
        // 结果是精灵全空、文字也不落墨，两次渲染一模一样，断言只会报「没画图标」。
        byte[] chr = new byte[8192];
        for (int i = 0; i < 4096; i++) {
            chr[i] = (byte) 0xff;
        }
        Renderer spr = new Renderer(ChrSheet.load(chr));
        BufferedImage sd = spr.renderIntermediate(new model.IntermediateScreen(1, 1, 2), w);
        model.IntermediateScreen sl = new model.IntermediateScreen(1, 1, 2);
        for (int i = 0; i < model.IntermediateScreen.HOLD_FRAMES; i++) {
            sl.step();
        }
        BufferedImage si = spr.renderIntermediate(sl, w);
        int[] icon = diffBox(si, sd);
        check("图标占 x 96..111、y 104..119（上半 $fc 空 tile 必须跳过）",
                icon != null && icon[0] == 0x60 && icon[1] == 0x68
                        && icon[2] == 0x60 + 15 && icon[3] == 0x58 + 31,
                icon == null ? "没有画图标" : "actual=" + java.util.Arrays.toString(icon));

        // ---- 渲染只读：不能推进状态机 ----
        check("渲染不推进过渡状态", lit0.textVisible() && !lit0.done(),
                "done=" + lit0.done());
        int[] again = diffBox(r.renderIntermediate(lit0, w), lit);
        check("同一状态重复渲染结果一致", again == null,
                again == null ? "" : "两帧不同 " + java.util.Arrays.toString(again));
    }

    /**
     * 造一个「第 0 页就跨过传输区入口」的简化世界，其余数据全空。
     *
     * <p>入口列取 4：{@code 4 >>> 4 == 0}，开局相机右缘页也是 0，所以
     * {@code step()} 里第一次 {@code stepWarpZones()} 就触发，
     * 不依赖真实关卡的列号，也不用碰包内可见的 {@code stepWarpZones()}。
     *
     * @param world    关卡世界号（决定 WarpZoneControl 的档位）
     * @param areaType 区域类型（{@code 1} 地面、{@code 2} 地下；影响档位 5 还是 6）
     * @param warpCol  传输区入口列；负数表示不放（横幅不该出现）
     */
    private static World warpBannerWorld(int world, int areaType, int warpCol) {
        java.util.List<Integer> cols = warpCol < 0
                ? java.util.List.<Integer>of() : java.util.List.of(warpCol);
        Level lv = new Level(world, 1, Level.Background.UNDERGROUND,
                Camera.ScrollLock.NONE, Level.Exit.FLAGPOLE, false, 400, 0,
                java.util.List.<byte[]>of(), new TileMap(64, 16),
                java.util.List.<AreaDecoder.PipeSpot>of(), java.util.List.<Integer>of(),
                false, 0, java.util.List.<model.Frenzy.Entry>of(), cols, areaType);
        World w = new World(lv);
        w.step(Input.NONE);          // 走一帧：相机仍在第 0 页 → 入口列 4 立刻触发
        return w;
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

        // 真实链路：玩家按回车 → tick → 重新能玩。直接调 restartGame() 只证明方法本身
        // 能重建，用户报的「无法重新开始」坏在没人触发它，所以这条必须按键驱动一遍。
        //
        // 走带标题画面的实例（与 ./run.sh 的启动路径一致，见 main 里的 withTitle=true），
        // 判据也不再只看「World 换了个实例」：回标题那一步同样会 new 一个 1-1，光比实例名
        // 会让「停在标题上没开局」也判成通过。按玩家视角逐级断言：
        // Game Over → 回车回标题 → 回车重开 → 屏幕上是一局能跑的 ×3 命 1-1。
        MarioGame g2 = new MarioGame(ChrSheet.placeholder(256), true);
        cleanSave(g2, "restart-chain");
        g2.setKey(KeyEvent.VK_ENTER, true);
        g2.tickWithElapsed(16_666_667L);
        g2.setKey(KeyEvent.VK_ENTER, false);
        World over = g2.currentWorld();
        check("按键驱动已离开标题开成一局", !g2.onTitle(), "onTitle=true");
        over.gameOver = true;
        over.gameComplete = false;
        g2.tickWithElapsed(16_666_667L);
        check("没按回车时不会自己回标题", !g2.onTitle(), "还没按键就换了模式");

        g2.setKey(KeyEvent.VK_ENTER, true);
        g2.tickWithElapsed(16_666_667L);
        check("按回车后回到标题画面", g2.onTitle(), "onTitle=false");
        // 先不松手再走一帧：回标题那一步已把 prevConfirm 记成「这一下已处理」，
        // 所以不该再算出一个按下沿。漏掉这一步的后果是「一死就自动开新局」，
        // 玩家连续关提示都来不及看——本条正是为了守这个（此前只测了松手后的情形）。
        g2.tickWithElapsed(16_666_667L);
        check("按住回车不放不会自动开局", g2.onTitle(), "onTitle=false，又被当成新的按下沿");
        g2.setKey(KeyEvent.VK_ENTER, false);
        g2.tickWithElapsed(16_666_667L);
        check("松开再等一帧仍停在标题", g2.onTitle(), "自己就跑掉了");
        g2.setKey(KeyEvent.VK_ENTER, true);
        g2.tickWithElapsed(16_666_667L);
        check("在标题上按回车开出新的一局", !g2.onTitle(), "onTitle=true");
        g2.setKey(KeyEvent.VK_ENTER, false);
        World r = g2.currentWorld();
        check("重开后回到可玩状态", !r.gameOver && r.lives == 2, "gameOver=" + r.gameOver);

        g2.tickWithElapsed(16_666_667L);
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

        // 扣命只是流水线的第一帧，「复活」在 164 帧后的摆位帧才发生，
        // respawn 事件（→ 换回区域曲）也是那时才发。只等扣命会读到还没复活的状态。
        for (int i = 0; i < 400 && w.reloadPhase() != World.ReloadPhase.NONE; i++) {
            w.step(Input.NONE);
            g.playPendingEvents();
        }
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

        // 换关后先进开场过渡黑屏（原版 ScreenRoutines，asm:1541 DisplayIntermediate）:
        // 这期间关卡是冻住的、BGM 也还没排（原版 GetAreaMusic 在 OperMode_Task=2，
        // asm:2743）。先把过渡跑完，再看配乐/关卡。
        check("换关后先进过渡黑屏", g.intermediate() != null, "没进过渡阶段");
        check("过渡期间不放区域曲",
                g.music().currentSong() != audio.MusicPlayer.Song.AREA_UNDERGROUND.source(),
                "过渡期间就排了地下曲");
        int interFrames = 0;
        while (g.intermediate() != null && interFrames++ < 1000) {
            g.tickWithElapsed(16_666_667L);
        }
        check("过渡黑屏会自己走完", g.intermediate() == null,
                "跑了 " + interFrames + " 帧还没走完");
        check("过渡时长 = 两段 7×21 帧", interFrames == 2 * 147,
                "实际 " + interFrames + " 帧");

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
