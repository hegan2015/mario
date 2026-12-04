import java.awt.image.BufferedImage;
import java.io.File;

import javax.imageio.ImageIO;

import model.Input;
import model.LevelLoader;
import model.TileMap;
import model.World;
import ui.ChrSheet;
import ui.Renderer;

/**
 * 诊断用：把 1-1 的某一帧渲染成 PNG，并把可见瓦片区打成 ASCII，便于在没有编译器
 * 图形环境时核对版面对不对。不属于游戏本体，不进 run.sh 的常规流程。
 *
 * <p>用法：{@code java -cp out tools/FrameDump.java [帧数] [png路径] [right]}
 */
public final class FrameDump {

    public static void main(String[] args) throws Exception {
        int frames = args.length > 0 ? Integer.parseInt(args[0]) : 0;
        String png = args.length > 1 ? args[1] : "out/frame.png";
        boolean holdRight = args.length > 2 && "right".equals(args[2]);

        World world = new World(LevelLoader.load(1, 1));
        Input idle = new Input(false, false, false, false, false, false);
        Input run = new Input(false, true, false, false, true, false);
        for (int i = 0; i < frames; i++) {
            world.step(holdRight ? run : idle);
        }

        Renderer r = new Renderer(ChrSheet.placeholder(256));
        BufferedImage img = r.render(world);
        File f = new File(png);
        if (f.getParentFile() != null) {
            f.getParentFile().mkdirs();
        }
        ImageIO.write(img, "png", f);

        int left = world.camera.leftBound();
        System.out.println("frame=" + world.frame()
                + " cameraLeft=" + left
                + " playerPx=(" + (world.player.x >> 4) + "," + (world.player.y >> 4) + ")"
                + " mapW=" + world.tileMap.width()
                + " timeLeft=" + world.timeLeft
                + " coins=" + world.coins
                + " score=" + world.score);
        System.out.println("png -> " + f.getAbsolutePath());

        if (args.length > 3 && "map".equals(args[3])) {
            wholeMap(world.tileMap);
            return;
        }
        if (args.length > 3 && "runs".equals(args[3])) {
            runs(world.tileMap);
            return;
        }

        System.out.println("可见瓦片（1 格 = 1 字符，@ = 玩家，竖线 = 屏幕左边）");
        dump(world.tileMap, left, world.player);
    }

    /** 按「连续段」列出所有非空瓦片：{@code row=7 B[20-21] ?[23]}，便于精确对坐标。 */
    private static void runs(TileMap m) {
        for (int ty = 0; ty < m.height(); ty++) {
            StringBuilder sb = new StringBuilder("row=" + ty + " ");
            int tx = 0;
            while (tx < m.width()) {
                int t = m.tileAt(tx, ty);
                if (t == 0) {
                    tx++;
                    continue;
                }
                char g = glyph(t);
                int start = tx;
                while (tx + 1 < m.width() && m.tileAt(tx + 1, ty) == t) {
                    tx++;
                }
                sb.append(g).append('[').append(start);
                if (tx != start) {
                    sb.append('-').append(tx);
                }
                sb.append("] ");
                tx++;
            }
            String s = sb.toString().trim();
            if (!s.equals("row=" + ty)) {
                System.out.println(s);
            }
        }
    }

    /** 整关地图，按 64 列一段打印，便于跟原版 course map 逐行比对。 */
    private static void wholeMap(TileMap m) {
        System.out.println("整关地图（列号每 10 列标一次；glyph 见 glyph()）");
        StringBuilder ruler = new StringBuilder("  |");
        for (int tx = 0; tx < m.width(); tx++) {
            ruler.append(tx % 10 == 0 ? (char) ('0' + (tx / 10) % 10) : ' ');
        }
        System.out.println(ruler.append('|'));
        for (int ty = 0; ty < m.height(); ty++) {
            StringBuilder sb = new StringBuilder(String.format("%2d|", ty));
            for (int tx = 0; tx < m.width(); tx++) {
                int t = m.tileAt(tx, ty);
                sb.append(t == 0 ? '.' : glyph(t));
            }
            System.out.println(sb.append('|'));
        }
    }

    private static void dump(TileMap m, int cameraLeftPx, model.Player p) {
        int startCol = cameraLeftPx / 16;
        int playerCol = (p.x >> 4) / 16;
        int playerRow = (p.y >> 4) / 16;
        for (int ty = 0; ty < Math.min(15, m.height()); ty++) {
            StringBuilder sb = new StringBuilder();
            sb.append(String.format("%2d|", ty));
            for (int tx = startCol; tx < Math.min(startCol + 16, m.width()); tx++) {
                if (tx == playerCol && ty == playerRow) {
                    sb.append('@');
                    continue;
                }
                int t = m.tileAt(tx, ty);
                sb.append(t == 0 ? '.' : glyph(t));
            }
            sb.append('|');
            System.out.println(sb);
        }
    }

    private static char glyph(int t) {
        switch (t) {
            case 0x54: case 0x62: case 0x69: return '#';   // 地形（地面/平台）
            case 0x61: return 'H';                          // 硬块/楼梯
            case 0x51: case 0x22: case 0x52: case 0x88: return 'B'; // 砖
            case 0xc0: return '?';                          // 问号块（金币）
            case 0xc1: return 'M';                          // 问号块（道具：蘑菇/火花）
            case 0x5f: return 'h';                          // 隐藏块（金币）
            case 0x60: return 'u';                          // 隐藏 1-up
            case 0xc2: case 0xc3: return 'o';               // 金币
            case 0xc4: return 'x';                          // 空块
            case 0xc5: return 'A';                          // 斧头
            case 0x10: case 0x11: case 0x12:
            case 0x13: case 0x14: case 0x15: return 'P';    // 水管（见 AreaDecoder.renderPipe）
            default: break;
        }
        return '?';   // 未分类，先标出来好查
    }
}
