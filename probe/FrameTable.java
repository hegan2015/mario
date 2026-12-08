package probe;

import java.io.IOException;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;

import model.Fixed;
import model.Input;
import model.LevelLoader;
import model.World;

/**
 * 把本作的逐帧状态导出成 CSV，列与 {@link DiffRunner} 约定的格式一致：
 * {@code frame,playerXpx,playerYpx,cameraLeft}。
 *
 * <p>对应另一半是原版 ROM 的导出（{@code tools/oracle_frames.py}，走 nes-py 读 2KB RAM）。
 * 两侧同口径：
 * <ul>
 *   <li>{@code playerXpx}：玩家<b>世界</b>像素 X。原版是
 *       {@code Player_PageLoc<<8 | Player_X_Position}，本作 {@code Player.x} 本来就是世界坐标；</li>
 *   <li>{@code playerYpx}：玩家像素 Y。原版 {@code Player_Y_Position}（屏幕内，竖直方向不滚动），
 *       本作 {@code Player.y} 与此等价；</li>
 *   <li>{@code cameraLeft}：相机左边界世界像素。原版
 *       {@code ScreenLeft_PageLoc<<8 | ScreenLeft_X_Pos}，本作 {@code Camera.leftBound()}。</li>
 * </ul>
 *
 * <p>用法：{@code java -cp out probe.FrameTable <帧数> <right|runright|idle|jumpright> <输出.csv> [shift]}。
 *
 * <p><b>为什么第 0 帧是「刚创建世界、还没步进」</b>：原版那边把「进入游戏的第一帧」当第 0 帧，
 * 两侧都以「玩家尚未动作的初始状态」为起点，才能逐帧对齐——中间的黑屏过渡两边帧数不同，
 * 只能对齐到游戏开始的时刻，见 {@code tools/oracle_frames.py} 的 {@code --start-at-gameplay}。
 */
public final class FrameTable {

    private FrameTable() {}

    public static void main(String[] args) throws IOException {
        if (args.length < 3) {
            System.err.println("用法：java probe.FrameTable <帧数> <right|runright|idle> <输出.csv>");
            System.exit(2);
        }
        int frames = Integer.parseInt(args[0]);
        // 可选第 4 参数：跳跃脚本的 A 键整体延后帧数（取证用，默认 0）
        int shift = args.length >= 4 ? Integer.parseInt(args[3]) : 0;
        Input in = switch (args[1]) {
            case "right" -> new Input(false, true, false, false, false, false);
            case "runright" -> new Input(false, true, false, false, true, false);
            case "idle" -> Input.NONE;
            case "jumpright" -> null;   // 按帧号产生，见下
            case "stomp" -> null;       // 同上（单次跳，踩敌）
            case "pipe" -> null;        // 同上（周期脉冲 A + 常按下，进管）
            default -> throw new IllegalArgumentException("未知输入模式：" + args[1]);
        };
        Path out = Path.of(args[2]);
        int n;
        if ("pipe".equals(args[1])) {
            n = dumpPipe(frames, shift, out);
        } else if ("stomp".equals(args[1])) {
            n = dumpSegmented(frames, shift, FrameTable::stomp, out);
        } else if (in == null) {
            n = dumpSegmented(frames, shift, FrameTable::jumpRight, out);
        } else {
            n = dump(frames, f -> in, out);
        }
        System.out.println("导出 " + n + " 帧 → " + out);
    }

    /** 与 {@code tools/oracle_frames.py} 的 JUMP_PERIOD / JUMP_HOLD 必须逐字一致。 */
    public static final int JUMP_PERIOD = 60;
    public static final int JUMP_HOLD = 12;

    /**
     * 「右跑 + 周期跳」脚本：从 t=1 起，每 {@link #JUMP_PERIOD} 帧的前 {@link #JUMP_HOLD} 帧按住 A。
     *
     * <p>按键必须由**帧号**决定，两侧才能逐帧对齐：若按事件（如「一落地就跳」）驱动，
     * 两侧落地帧差一帧就会永久错相，测出来的分叉全是脚本造成的，不是物理差异。
     */
    public static Input jumpRight(int frame) {
        return jumpRightShifted(frame, 0);
    }

    /**
     * 同上，但 A 的按下整体延后 {@code shift} 帧。
     *
     * <p>仅用于取证：判定「本作与原版的跳跃差是否只是一个固定帧偏移」。
     * {@code shift=1} 使本作少位移一帧，若与基准 0 分叉即证明是纯时序口径差。
     */
    public static Input jumpRightShifted(int frame, int shift) {
        int t = frame - shift;
        boolean a = t > 0 && ((t - 1) % JUMP_PERIOD) < JUMP_HOLD;
        return new Input(false, true, false, false, false, a);
    }

    /**
     * 跳跃脚本的<b>两侧统一口径</b>：帧号一律相对「本段起点」，且本作比原版晚一帧生效。
     *
     * <p>两条都必须有，缺一条就会把脚本口径差算成物理差：
     * <ol>
     *   <li><b>相对段起点</b>：段起点 = 玩家被摆回出生点／半程点那一帧（重进流水线结束）。
     *       原版这一帧的第几帧由区间计时器相位决定（实测 1-1 黑屏 155…164 帧，同一段脚本
     *       两次死亡都能差十来帧），用绝对帧号驱动 A 键必然错相；</li>
     *   <li><b>晚一帧生效</b>：原版的按键在 NMI（帧末）由 {@code ReadJoypads} 写进
     *       {@code SavedJoypad1Bits}（asm:780，{@code NonMaskableInterrupt} 内），
     *       下一帧的 {@code GameCoreRoutine} 才消费；本作 {@code World.step} 当帧生效。
     *       故本作第 {@code f} 步要用脚本的第 {@code f-1} 帧值。</li>
     * </ol>
     * 重进流水线内的帧一律不按键（原版此时也不消费按键），流水线走完那一帧记为新的段起点。
     */
    public static int dumpJumpSegmented(int frames, int shift, Path out) throws IOException {
        return dumpSegmented(frames, shift, FrameTable::jumpRight, out);
    }

    /**
     * 「一直按右、只在第 {@link #STOMP_PHASE} 帧起按住 A {@link #JUMP_HOLD} 帧」的踩敌脚本。
     *
     * <p>相位与 {@code tools/oracle_frames.py} 的 {@code STOMP_PHASE} 必须逐字一致。
     * 原版实测：t=196 在 x=303 踩到 1-1 首屏那只 Goomba（{@code Enemy_State} 变 $04、
     * {@code StompChainCounter} 变 1、玩家 Y 速度转 $fc）。之所以要单独一条脚本——
     * {@code jumpright} 每 60 帧一次满跳会从那头 Goomba 上方**跨过去**，
     * 原版 900 帧内分数零跳变，踩敌判定的正向路径此前没有任何差分覆盖。
     */
    public static final int STOMP_PHASE = 160;

    /** 踩敌脚本：{@code t} 是脚本帧号（0 = 段起点，未按键）。 */
    public static Input stomp(int t) {
        boolean a = t > 0 && t >= STOMP_PHASE && t < STOMP_PHASE + JUMP_HOLD;
        return new Input(false, true, false, false, false, a);
    }

    /**
     * 进管脚本常数，必须与 {@code tools/oracle_frames.py} 的 PIPE_PERIOD/PIPE_HOLD/PIPE_PHASE
     * 逐字一致。
     *
     * <p>本条脚本要覆盖的是「按 ↓ 进竖管 → 换到奖励区」这条路径：右 + 跑 + 下常按，
     * A 按周期脉冲以越过挡路的那只 Goomba。相位是扫出来的（最早第 692 帧进管）。
     */
    public static final int PIPE_PERIOD = 37;
    public static final int PIPE_HOLD = 35;
    public static final int PIPE_PHASE = 4;

    /** 进管脚本：{@code t} 是脚本帧号（0 = 段起点，未按键）。 */
    public static Input pipe(int t) {
        boolean a = t > 0 && ((t - 1 + PIPE_PHASE) % PIPE_PERIOD) < PIPE_HOLD;
        return new Input(false, true, false, true, true, a);
    }

    /**
     * 进管脚本的导出：与 {@link #dumpSegmented} 同口径（段起点 + 晚一帧），
     * 区别是**跟随换区**——管口下钻结束会置 {@code pendingAreaChange}，
     * 届时按 {@code MarioGame.loadChangedArea} 的做法重建 World 并带上跨区状态，
     * 否则探针会僵在旧区，而原版那边已经进到奖励区，后面每一帧都会假分叉。
     */
    public static int dumpPipe(int frames, int shift, Path out) throws IOException {
        World w = new World(LevelLoader.load(1, 1));
        StringBuilder sb = new StringBuilder("frame,playerXpx,playerYpx,cameraLeft\n");
        int anchor = 0;
        int rows = 0;
        for (int f = 0; f <= frames; f++) {
            if (f > 0) {
                boolean inPipe = w.reloading();
                Input in = inPipe ? Input.NONE : pipe(f - anchor - shift - 1);
                w.step(in);
                if (w.pendingAreaChange != null) {
                    w = changedArea(w, w.pendingAreaChange);
                }
                if (inPipe && !w.reloading()) {
                    anchor = f;
                }
            }
            sb.append(f).append(',')
              .append(Fixed.px(w.player.x)).append(',')
              .append(Fixed.px(w.player.y)).append(',')
              .append(w.camera.leftBound()).append('\n');
            rows++;
        }
        if (out.getParent() != null) {
            Files.createDirectories(out.getParent());
        }
        Files.writeString(out, sb.toString());
        return rows;
    }

    /** 换区：与 {@code MarioGame.loadChangedArea} 同构，只实现帧表需要的部分。 */
    private static World changedArea(World prev, World.AreaChange change) {
        boolean hidden1Up = change.hidden1UpFlag;
        World next = new World(
                LevelLoader.loadByPointer(change.world - 1, change.areaPointer,
                        change.stage, hidden1Up),
                hidden1Up, change.altEntranceControl, change.entrancePage);
        next.lives = prev.lives;
        next.score = prev.score;
        next.coins = prev.coins;
        next.coinTallyFor1Ups = prev.coinTallyFor1Ups;
        next.player.form = prev.player.form;
        return next;
    }

    /**
     * 分段导出的通用实现：{@code script} 收「脚本帧号」= 段起点之后第几帧、
     * 且已按「本作晚一帧生效」扣掉 1 帧。
     */
    public static int dumpSegmented(int frames, int shift,
                                    java.util.function.IntFunction<Input> script, Path out)
            throws IOException {
        World w = new World(LevelLoader.load(1, 1));
        StringBuilder sb = new StringBuilder("frame,playerXpx,playerYpx,cameraLeft\n");
        int anchor = 0;          // 段起点帧号；第 1 段从第 0 帧起算
        int rows = 0;
        for (int f = 0; f <= frames; f++) {
            if (f > 0) {
                boolean inPipe = w.reloading();
                Input in = inPipe ? Input.NONE : script.apply(f - anchor - shift - 1);
                w.step(in);
                if (inPipe && !w.reloading()) {
                    anchor = f;      // 摆位帧：段起点
                }
            }
            sb.append(f).append(',')
              .append(Fixed.px(w.player.x)).append(',')
              .append(Fixed.px(w.player.y)).append(',')
              .append(w.camera.leftBound()).append('\n');
            rows++;
        }
        if (out.getParent() != null) {
            Files.createDirectories(out.getParent());
        }
        Files.writeString(out, sb.toString());
        return rows;
    }

    /**
     * 步进 {@code frames} 帧并写 CSV（第 0 帧是步进前的初始状态）。
     *
     * @param script 第 f 帧（1..frames）的输入；第 0 帧不按键
     */
    public static int dump(int frames, java.util.function.IntFunction<Input> script, Path out)
            throws IOException {
        World w = new World(LevelLoader.load(1, 1));
        StringBuilder sb = new StringBuilder("frame,playerXpx,playerYpx,cameraLeft\n");
        int rows = 0;
        for (int f = 0; f <= frames; f++) {
            if (f > 0) {
                w.step(script.apply(f));
            }
            sb.append(f).append(',')
              .append(Fixed.px(w.player.x)).append(',')
              .append(Fixed.px(w.player.y)).append(',')
              .append(w.camera.leftBound()).append('\n');
            rows++;
        }
        if (out.getParent() != null) {
            Files.createDirectories(out.getParent());
        }
        Files.writeString(out, sb.toString());
        return rows;
    }

    /** 恒定输入版本的便捷重载（自测用）。 */
    public static int dump(int frames, Input in, Path out) throws IOException {
        return dump(frames, f -> in, out);
    }

    /** 可测试入口：把 CSV 写进给定输出流（自测用，不落盘）。 */
    public static void dumpTo(int frames, Input in, PrintStream out) {
        World w = new World(LevelLoader.load(1, 1));
        out.println("frame,playerXpx,playerYpx,cameraLeft");
        for (int f = 0; f <= frames; f++) {
            if (f > 0) {
                w.step(in);
            }
            out.println(f + "," + Fixed.px(w.player.x) + "," + Fixed.px(w.player.y)
                    + "," + w.camera.leftBound());
        }
    }
}
