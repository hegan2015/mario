package ui;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import java.awt.image.BufferedImage;

/**
 * CHR 图块表（02-architecture.md §4.6、04-detailed-design.md）。
 *
 * <p>NES 的图形数据以 8×8 图块（tile）为单位存在 CHR ROM / CHR RAM 里。
 * 每个图块是 2bpp 平面格式：16 字节 = 两张 8 字节位平面。
 *
 * <p>两条数据通路：
 * <ul>
 *   <li>{@link #load} —— 真实 CHR 字节（2bpp 平面格式），像素级准确；</li>
 *   <li>{@link #placeholder} —— 无 CHR 时走 {@link TileArt} 手绘近似。</li>
 * </ul>
 * 选哪条由调用方在构造时定，本类运行时不再切换，避免两套真相。
 *
 * <p>为什么现在就要有 CHR 解码的骨架：渲染管线若等到有图块才搭，
 * 版面/HUD/滚动这些与图块无关的部分就无法提前对齐，会拖慢后续所有验证。
 */
public final class ChrSheet {

    /** 图块边长（NES 固定 8×8）。这不是待核准物理常量，是硬件规格。 */
    public static final int TILE_SIZE = 8;

    /** 一个图块的字节数（2bpp × 8 行）。 */
    public static final int TILE_BYTES = 16;

    /**
     * 完整 8KB 转储里的背景 pattern table 基址（tile 号）。
     *
     * <p>出处 asm:678-679：{@code lda #%00010000 / sta PPU_CTRL_REG1}，bit4=1 表示
     * 背景 pattern table 在 $1000。$1000 / 16 字节每 tile = 256。
     */
    public static final int BG_TILE_BASE_FULL = 256;

    /** 每行 8 像素的调色板索引缓存，避免每次绘制重复解码。 */
    private final int[][] paletteIndices;

    /**
     * 按象限缓存的点阵：{@code [quad][tile]}，quad 0..3 = 左上/左下/右上/右下。
     *
     * <p>砖缝错位、金币椭圆、水管管口都要跨 4 个 tile 才画得对，所以按象限分别
     * 生成并缓存；{@link #tileIndices(int)} 那个不带象限的缓存仍保留给
     * 「只画单个 8×8 图案」的调用方（<code>ChrFont</code> 等）。
     */
    private final int[][][] quadIndices = new int[4][][];

    /**
     * 精灵层专用缓存（PT0，<b>不加背景基址</b>）。
     *
     * <p>必须与 {@link #quadIndices} 分开：背景与精灵是两张 pattern table，
     * 同一个「表内相对号」在两个表里是完全不同的图。若共用缓存，先按背景解出的
     * 图案会被精灵当成自己的，反之亦然——画面会随绘制顺序随机错块。
     */
    private final int[][] spriteIndices;

    /**
     * 关卡子调色板表（8 组 × 4 色），决定 tile 里 4 个调色板索引各自的 RGB。
     *
     * <p>数据来自 smbdis.asm 的 {@code GroundPaletteData} 等（见 {@link NesPalette}），
     * 不是自创配色。默认地面关。
     */
    private int[][] paletteTable = NesPalette.GROUND;

    /** 是否已加载真实 CHR 数据。false 时绘制占位棋盘格，便于肉眼分辨「没有图块」。 */
    private final boolean loaded;

    /**
     * 背景 pattern table 在 CHR 里的起始 tile 号（默认 0 = 不偏移）。
     *
     * <p><b>为什么需要它</b>：SMB1 初始化时把 PPU 控制字写成 {@code %00010000}
     * （asm:678-679 {@code lda #%00010000 / sta PPU_CTRL_REG1}），bit4=1 即
     * 「背景 pattern table = $1000、精灵 = $0000」。所以 {@code smbdis.asm} 里
     * 全部背景 tile 号（{@link MetatileGraphics} 四张表、{@link GlyphTiles} 的
     * 状态栏文案字节）都是<b>相对 PT1</b> 的，在 8KB CHR 里要 +256 才是真实下标。
     *
     * <p>不设这个偏移时，每个背景图块都会错位 256 块：实测 tile {@code $24}
     * （原版注释「空白」）在偏移 0 下非零 59/64、在 +256 下全 0；{@code $27}
     * （纯黑实心）在 +256 下才是全 3。整屏背景因此糊成乱码。
     *
     * <p>默认 0 而不是 256：只有确知手里是「背景表在后半」的完整 8KB 转储才该启用，
     * 用 {@link #withBgTileBase} 显式设置，避免对单表 CHR 转储做二次偏移。
     */
    private int bgTileBase = 0;

    /**
     * 原始 CHR 字节，未加载真图块时为 null。
     *
     * <p>长度必须是 16 的整数倍（每 tile 16 字节），否则 {@link #load} 直接拒绝，
     * 免得把截断的数据当成合法图块画出一堆看不懂的碎块。
     */
    private final byte[] chr;

    private ChrSheet(int tileCount, boolean loaded, byte[] chr) {
        this.paletteIndices = new int[tileCount][];
        for (int q = 0; q < 4; q++) {
            this.quadIndices[q] = new int[tileCount][];
        }
        this.spriteIndices = new int[tileCount][];
        this.loaded = loaded;
        this.chr = chr;
    }

    /**
     * 指定该图块表使用的关卡子调色板。
     *
     * <p>地道关/城堡关的同一 tile 号颜色不同，必须按关卡传入对应表，
     * 否则地下关会用地面关的配色画（原版不会）。
     */
    public ChrSheet withPalette(int[][] table) {
        this.paletteTable = table;
        return this;
    }

    /** 当前使用的关卡子调色板表，供渲染器统一取色（如精灵配色）。 */
    public int[][] paletteTable() {
        return paletteTable;
    }

    /**
     * 设置背景 pattern table 在 CHR 里的起始 tile 号，并让已解码缓存失效。
     *
     * <p>等价于声明「本表里的背景 tile 号是相对 PT1 的」，见 {@link #bgTileBase} 的说明。
     * 只有确知数据是完整 8KB（背景 + 精灵两张表）时才应传 256。
     *
     * @param base 起始 tile 号，常见值 0（不偏移）或 256（PT1）
     * @throws IllegalArgumentException base 为负，或偏移后最小合法 tile 已越界
     */
    public ChrSheet withBgTileBase(int base) {
        if (base < 0) {
            throw new IllegalArgumentException("背景表基址不能为负：" + base);
        }
        if (base >= tileCount()) {
            throw new IllegalArgumentException("背景表基址 " + base
                    + " 超出 CHR 容量（共 " + tileCount() + " 块）");
        }
        this.bgTileBase = base;
        // 已按旧基址解码的点阵必须丢弃，否则换基址后仍画旧图
        for (int q = 0; q < 4; q++) {
            java.util.Arrays.fill(quadIndices[q], null);
        }
        java.util.Arrays.fill(paletteIndices, null);
        return this;
    }

    /** 当前背景 pattern table 的起始 tile 号（0 = 不偏移）。 */
    public int bgTileBase() {
        return bgTileBase;
    }

    /**
     * 创建占位图块表（无 ROM 时使用）。
     *
     * @param tileCount 图块数量，占位用 256（一个 pattern table）
     */
    public static ChrSheet placeholder(int tileCount) {
        return new ChrSheet(tileCount, false, null);
    }

    /**
     * 用真实 CHR 字节建表。
     *
     * <p>NES 的图块是 <b>2bpp 平面格式</b>，不是逐像素索引：每个 8×8 图块占 16 字节，
     * 前 8 字节是位平面 0（颜色的 bit0）、后 8 字节是位平面 1（颜色的 bit1）。
     * 每字节 8 位对应一行，<b>最高位是最左像素</b>。所以某像素的颜色号是
     * {@code ((plane1 >> (7-x)) & 1) * 2 | ((plane0 >> (7-x)) & 1)}。
     *
     * <p>返回值不含颜色，只含 0-3 的调色板槽位——取色交给 {@link #color}，
     * 这样同一份 CHR 能配地面/地下/城堡三套子调色板（原版行为）。
     *
     * @param chr CHR 数据，长度须为 16 的整数倍；4096 字节 = 256 块（一个 pattern
     *            table），8192 字节 = 512 块（背景表 + 精灵表，SMB1 即此规模）
     * @throws IllegalArgumentException 长度为 0 或不是 16 的整数倍
     */
    public static ChrSheet load(byte[] chr) {
        if (chr == null || chr.length == 0) {
            throw new IllegalArgumentException("CHR 数据为空，应改用 placeholder()");
        }
        if (chr.length % TILE_BYTES != 0) {
            throw new IllegalArgumentException("CHR 长度 " + chr.length
                    + " 不是 " + TILE_BYTES + " 的整数倍，疑似截断");
        }
        return new ChrSheet(chr.length / TILE_BYTES, true, chr);
    }

    /**
     * 从本地文件读入 CHR 并加载。
     *
     * <p>存在的理由：真实图块只能由<b>用户自己</b>从自己持有的卡带 dump 出来，
     * 仓库不收录、不下载、不分发任何版权像素数据（见 docs/01-requirements.md §0 决策 D3 与 §7 R7.1）。本方法只是把
     * 用户自备的文件接进渲染管线，不携带任何内容。
     *
     * <p>支持的形态：纯 CHR ROM 转储，或 {@code .nes} 镜像尾部的 8KB/16KB CHR
     * （按 iNES 头的 CHR 页数截取）。PRG 部分被忽略，不做任何拷贝。
     *
     * @param path 用户本地文件路径
     * @return 已加载的 ChrSheet
     * @throws IOException 文件不存在或读失败
     */
    public static ChrSheet fromFile(Path path) throws IOException {
        try {
            return fromBytes(Files.readAllBytes(path), path.toString());
        } catch (IllegalArgumentException e) {
            throw new IOException(path + "：" + e.getMessage(), e);
        }
    }

    /**
     * 从内存字节加载，自动识别 iNES 镜像与纯 CHR 转储。
     *
     * <p>拆成纯函数（不碰文件）是为了能被无头自测逐字节覆盖：真实 dump 不在仓库里，
     * 若解析逻辑只能靠读文件验证，就等于没有回归保护。
     *
     * <p>iNES 布局：16 字节头 + PRG（byte4 页 × 16KB）+ 可选 512 字节 trainer
     * + CHR（byte5 页 × 8KB）。PRG 属代码，不拷贝不保留，只截 CHR 段。
     * trainer 由 flags6 的 bit2 声明，存在时会把 CHR 整体后移 512 字节——
     * 不处理它不会报错，只会让每个图块都偏移半屏像素，因此必须按声明跳。
     *
     * @param raw  原始字节（完整镜像或纯 CHR）
     * @param name 出错信息里显示的名字
     */
    public static ChrSheet fromBytes(byte[] raw, String name) {
        if (raw == null || raw.length == 0) {
            throw new IllegalArgumentException("CHR 数据为空，应改用 placeholder()");
        }
        boolean isNes = raw.length >= 16 && raw[0] == 'N' && raw[1] == 'E'
                && raw[2] == 'S' && raw[3] == 0x1A;
        if (!isNes) {
            return load(raw);
        }
        int chrPages = raw[5] & 0xff;
        if (chrPages <= 0) {
            throw new IllegalArgumentException(name + " 的 iNES 头声明 CHR 为 0 页，取不到图块");
        }
        int off = 16 + (raw[4] & 0xff) * 16 * 1024;   // 跳过 PRG
        if ((raw[6] & 0x04) != 0) {
            off += 512;                               // flags6 bit2：存在 512B trainer
        }
        if (off >= raw.length) {
            throw new IllegalArgumentException(name + " 声明了 PRG 但镜像里没有 CHR 数据");
        }
        int chrLen = chrPages * 8 * 1024;
        if (off + chrLen > raw.length) {
            chrLen = raw.length - off;
            chrLen -= chrLen % TILE_BYTES;            // 尾部截断不可用，向下取整
        }
        if (chrLen <= 0) {
            throw new IllegalArgumentException(name + " 内取不到可用的 CHR 数据（镜像过短）");
        }
        byte[] chr = new byte[chrLen];
        System.arraycopy(raw, off, chr, 0, chrLen);
        return load(chr);
    }

    /**
     * 解出一个图块的 64 个调色板槽位（行优先）。
     *
     * @param index 图块号，超出范围直接抛异常（越界说明 table 尺寸选错，不能静默画 0）
     */
    public int[] decodeTile(int index) {
        if (chr == null) {
            throw new IllegalStateException("未加载真实 CHR，当前是占位图块表");
        }
        int base = index * TILE_BYTES;
        if (base < 0 || base + TILE_BYTES > chr.length) {
            throw new IllegalArgumentException("图块号 " + index + " 越出 CHR 范围，"
                    + "可用 0.." + (tileCount() - 1));
        }
        int[] px = new int[TILE_SIZE * TILE_SIZE];
        for (int y = 0; y < TILE_SIZE; y++) {
            int lo = chr[base + y] & 0xFF;        // 位平面 0 = 颜色 bit0
            int hi = chr[base + TILE_SIZE + y] & 0xFF; // 位平面 1 = 颜色 bit1
            for (int x = 0; x < TILE_SIZE; x++) {
                int bit = 7 - x;                  // 最高位是最左像素
                px[y * TILE_SIZE + x] = ((hi >> bit) & 1) * 2 | ((lo >> bit) & 1);
            }
        }
        return px;
    }

    public boolean isLoaded() {
        return loaded;
    }

    public int tileCount() {
        return paletteIndices.length;
    }

    /** 原始 CHR 字节长度；未加载真实图块时为 0。 */
    public int rawLength() {
        return chr == null ? 0 : chr.length;
    }

    /**
     * 按 <b>PPU 地址</b> 取一个原始 CHR 字节（0..255）。
     *
     * <p>为什么要按 PPU 地址而不是数组下标：CHR ROM 里的非图形数据（如 asm:645
     * {@code TitleScreenDataOffset = $1ec0} 的标题画面脚本）在原版里是用
     * {@code PPU_ADDRESS} + {@code PPU_DATA} 读出来的，地址就是 PPU 空间地址
     * $0000-$1FFF。8KB 完整转储恰好一一对应（{@code chr[$1ec0]}），
     * 而只 dump 了背景表的 4KB 文件要减掉 $1000，本方法替调用方处理这一层。
     *
     * @return 0..255；地址越界或未加载真实 CHR 时返回 -1
     */
    public int ppuByte(int addr) {
        if (chr == null) {
            return -1;
        }
        int off = ppuOffset(addr);
        if (off < 0 || off >= chr.length) {
            return -1;
        }
        return chr[off] & 0xFF;
    }

    /**
     * PPU 地址 → 本表数组下标。
     *
     * <p>判据是长度而不是 {@link #bgTileBase}：4KB 转储只可能有 PRG 背景表那一半
     * （PT1，$1000-$1FFF），所以按「表长 4096 ⇒ 减 $1000」换算；8KB 及以上直接等值。
     */
    public int ppuOffset(int addr) {
        if (chr == null) {
            return -1;
        }
        if (chr.length >= 0x2000) {
            return addr;
        }
        if (chr.length >= 0x1000) {
            return addr - 0x1000;
        }
        return -1;
    }

    /**
     * 取一个图块的 64 个调色板索引（行优先），不带象限（视作左上）。
     *
     * <p>无 ROM 时走 {@link TileArt} 的手绘图案：砖块画砖缝、地面画石块、水管画
     * 管身高光、金币画椭圆——原来的占位实现是棋盘格/纯色，导致各类图块在画面上
     * 无法区分。传入 {@link #load} 的 CHR 后本层自动让位。
     */
    public int[] tileIndices(int index) {
        return tileIndices(index, 0);
    }

    /**
     * 取一个图块在指定象限的点阵，quad 0=左上 1=左下 2=右上 3=右下。
     */
    public int[] tileIndices(int index, int quad) {
        int[] cached = quadIndices[quad][index];
        if (cached != null) {
            return cached;
        }
        // 真实 CHR 下 tile 号是「背景 pattern table 内的相对号」，要加基址才是 CHR 下标；
        // 占位表（TileArt）按 tile 号自身分类，不能加，否则查不到手绘图案。
        int[] px = (chr != null)
                ? decodeTile(index + bgTileBase)
                : TileArt.pattern(index, quad);
        quadIndices[quad][index] = px;
        if (quad == 0) {
            paletteIndices[index] = px;          // 兼容「只取一块图案」的旧调用
        }
        return px;
    }

    /**
     * 取精灵层一个图块的点阵：<b>不加背景基址</b>。
     *
     * <p>原位是 PPU 控制字的 bit3=0（asm:678-679 的 {@code %00010000}），
     * 精灵 pattern table = $0000，因此 asm 里精灵图块号（{@code PlayerGraphicsTable}、
     * {@code EnemyGraphicsTable}）就是 CHR 下标，不需要任何偏移。
     *
     * <p>未加载真实 CHR 时返回 null，调用方据此回退到手绘 {@link SpriteArt}/{@link EnemyArt}。
     * 返回 null 而不是抛异常：占位模式下「没有真实精灵点阵」是正常状态，不是错误。
     *
     * @param index 精灵 pattern table 内的图块号（0..255）
     * @return 64 个调色板索引（行优先）；占位模式下为 null
     */
    public int[] spriteIndices(int index) {
        if (chr == null) {
            return null;                          // 占位表：由调用方走手绘
        }
        int[] cached = spriteIndices[index];
        if (cached != null) {
            return cached;
        }
        int[] px = decodeTile(index);
        spriteIndices[index] = px;
        return px;
    }

    /**
     * 调色板颜色（ARGB），用子调色板 0。
     *
     * <p>颜色 0 统一显示为通用背景色，由 {@link NesPalette#color} 按硬件行为处理。
     */
    public int color(int slot) {
        return NesPalette.color(paletteTable, 0, slot);
    }

    /** 指定子调色板（0-3）与颜色号（0-3）取 ARGB。 */
    public int color(int subPalette, int slot) {
        return NesPalette.color(paletteTable, subPalette, slot);
    }

    /** 把一个图块画到目标图像左上角 (dx, dy)，尺寸为 CHR pattern 尺寸（8×8）。 */
    public void drawTile(BufferedImage dst, int index, int dx, int dy) {
        drawTileAt(dst, index, dx, dy, TILE_SIZE);
    }

    /**
     * 把一个 CHR pattern 放大后画到目标图像，用子调色板 0。
     *
     * <p>为什么需要放大：CHR pattern 固定 8×8，而 SMB 的<b>逻辑瓦片</b>是 16×16
     * （4 个 pattern 拼成）。P0 用占位图案，因此直接最近邻放大，不做四联拼接。
     *
     * @param size 目标边长（像素），必须是 8 的整数倍以便整块放大
     */
    public void drawTileAt(BufferedImage dst, int index, int dx, int dy, int size) {
        drawTileAt(dst, index, dx, dy, size, 0);
    }

    /**
     * 把一个 CHR pattern 放大后画到目标图像，指定子调色板。
     *
     * @param size       目标边长（像素），必须是 8 的整数倍以便整块放大
     * @param subPalette 子调色板号 0-3，来自 metatile 的高 2 位（asm:1817-1819）
     */
    public void drawTileAt(BufferedImage dst, int index, int dx, int dy, int size, int subPalette) {
        drawTileAt(dst, index, dx, dy, size, subPalette, 0);
    }

    /**
     * 把一个 CHR pattern 放大后画到目标图像，指定子调色板与象限。
     *
     * @param quad 该 tile 在所属 metatile 里的位置：0=左上 1=左下 2=右上 3=右下。
     *             跨 tile 的图案（砖缝错位、金币椭圆、水管管口）依赖它才能对齐。
     */
    public void drawTileAt(BufferedImage dst, int index, int dx, int dy, int size,
                           int subPalette, int quad) {
        if (size <= 0 || size % TILE_SIZE != 0) {
            throw new IllegalArgumentException(
                    "瓦片边长必须是 " + TILE_SIZE + " 的正整数倍，实际=" + size);
        }
        blitIndices(dst, tileIndices(index, quad), dx, dy, size, subPalette);
    }

    /**
     * 把精灵层的一个 CHR 图块画到目标图像（PT0，不加背景基址）。
     *
     * <p>精灵恒为 8×8 不缩放（原版 OAM 就是这样），所以本方法固定 size = {@link #TILE_SIZE}。
     *
     * @param subPalette 精灵子调色板号（OAM 属性的低 2 位，见 asm:15019 {@code Sprite_Attributes}）
     * @return true 表示画了真实 CHR 图块；false 表示占位模式下无点阵，调用方应回退手绘
     */
    public boolean drawSpriteTile(BufferedImage dst, int index, int dx, int dy, int subPalette) {
        return drawSpriteTile(dst, index, dx, dy, subPalette, false);
    }

    /**
     * 同上，但支持水平镜像。
     *
     * <p>原版精灵转向不是「换另一套图块」，而是同一组图块靠 OAM 的 {@code $40} 位
     * 硬件镜像：{@code DrawSpriteObject}（asm:15001-15022）在翻转时既交换左右两格的
     * 图块号，又给两个精灵都置上 {@code $40}。所以渲染必须能按格镜像。
     *
     * @param hflip 是否水平镜像（对应 asm 属性字节的 {@code %01000000}）
     */
    public boolean drawSpriteTile(BufferedImage dst, int index, int dx, int dy,
                                  int subPalette, boolean hflip) {
        int[] px = spriteIndices(index);
        if (px == null) {
            return false;                         // 占位表：交给 SpriteArt/EnemyArt
        }
        if (!hflip) {
            blitIndices(dst, px, dx, dy, TILE_SIZE, subPalette);
            return true;
        }
        for (int y = 0; y < TILE_SIZE; y++) {
            for (int x = 0; x < TILE_SIZE; x++) {
                int tx = dx + x;
                int ty = dy + y;
                if (tx < 0 || ty < 0 || tx >= dst.getWidth() || ty >= dst.getHeight()) {
                    continue;
                }
                int srcIndex = px[y * TILE_SIZE + (TILE_SIZE - 1 - x)];
                if (srcIndex == 0) {
                    continue;                     // 颜色 0 让底色透出，与正向路径同口径
                }
                dst.setRGB(tx, ty, color(subPalette, srcIndex));
            }
        }
        return true;
    }

    /**
     * 把 64 个调色板索引按 size 倍最近邻放大后画到目标图像。
     *
     * <p>抽出来是为了让背景路径（{@link #drawTileAt}）与精灵路径
     * （{@link #drawSpriteTile}）共用同一套裁剪与透明处理，
     * 避免两条路径在边界/透明口径上出现细微分歧。
     */
    private void blitIndices(BufferedImage dst, int[] px, int dx, int dy, int size, int subPalette) {
        int scale = size / TILE_SIZE;
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                int tx = dx + x;
                int ty = dy + y;
                if (tx < 0 || ty < 0 || tx >= dst.getWidth() || ty >= dst.getHeight()) {
                    continue;
                }
                int srcIndex = px[(y / scale) * TILE_SIZE + (x / scale)];
                // 颜色 0 是 NES 的通用背景色（$3F00）：硬件上它显示的是屏幕底色，
                // 不是某个固定色。这里直接跳过、让已经铺好的底色透出来，和精灵层
                // （Renderer 画精灵时同样跳过 0）一个口径。
                // 早先照 NesPalette 的 $0f 画成不透明黑，云、树、山这些「边缘不规则」的
                // 图块周围就全被填成黑框，画面上一眼就是方块。
                if (srcIndex == 0) {
                    continue;
                }
                dst.setRGB(tx, ty, color(subPalette, srcIndex));
            }
        }
    }

    /**
     * 画一个 metatile：2×2 个 8×8 tile，拼成 16×16。
     *
     * <p>tile 号与调色板组都来自 asm（{@link MetatileGraphics}），
     * 前者由 metatile 的低 6 位查表，后者由高 2 位决定。
     *
     * @param mt   metatile 号（关卡数据里存的就是它）
     * @param size 目标边长，应为 16（逻辑瓦片）
     */
    public void drawMetatile(BufferedImage dst, int mt, int dx, int dy, int size) {
        int[] t = MetatileGraphics.tiles(mt);
        int group = MetatileGraphics.paletteGroup(mt);
        int half = size / 2;
        // 象限编号与 MetatileGraphics 的 4 项顺序一致：0=左上 1=左下 2=右上 3=右下
        drawTileAt(dst, t[0], dx, dy, half, group, 0);                 // 左上
        drawTileAt(dst, t[1], dx, dy + half, half, group, 1);          // 左下
        drawTileAt(dst, t[2], dx + half, dy, half, group, 2);          // 右上
        drawTileAt(dst, t[3], dx + half, dy + half, half, group, 3);   // 右下
    }
}
