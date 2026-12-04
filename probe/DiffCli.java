package probe;

import java.io.IOException;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * 差分比对器的命令行入口（补上 {@code docs/06-verification-status.md} §4 的待补项 V6）。
 *
 * <p>为什么需要它：{@link DiffRunner} 此前只是库，没有 {@code main}，
 * 拿到 ROM 基准 CSV 后仍要现写 Java 才能跑一次 diff——这等于验收链路没有可用入口。
 * 本类只做「读两个文件 → 调用已自测的比对核心 → 打印首个分叉 → 用退出码表达结论」，
 * 比对逻辑一行都不复制，避免两份实现漂移。
 *
 * <p>退出码：
 * <ul>
 *   <li>{@code 0} 逐帧完全一致</li>
 *   <li>{@code 1} 存在分叉</li>
 *   <li>{@code 2} 参数/读文件/解析失败（这时<b>不能</b>用 0 表示「没问题」）</li>
 * </ul>
 *
 * <p>用法：
 * <pre>
 * ./run.sh --diff baseline.csv actual.csv
 * java -cp out probe.DiffCli baseline.csv actual.csv
 * </pre>
 */
public final class DiffCli {

    private DiffCli() {}

    /** 逐帧完全一致。 */
    public static final int SAME = 0;
    /** 存在分叉。 */
    public static final int DIVERGED = 1;
    /** 参数错误、读文件失败或 CSV 无法解析。 */
    public static final int USAGE = 2;

    public static void main(String[] args) {
        System.exit(run(args, System.out, System.err));
    }

    /**
     * 可测试的入口：不碰 {@code System.exit}，输出流可替换。
     *
     * @param args 恰好两个路径：基准 CSV、本作 CSV
     * @return {@link #SAME} / {@link #DIVERGED} / {@link #USAGE}
     */
    public static int run(String[] args, PrintStream out, PrintStream err) {
        if (args == null || args.length != 2) {
            err.println("用法：java probe.DiffCli <基准.csv> <本作.csv>");
            return USAGE;
        }
        String baselineText;
        String actualText;
        try {
            baselineText = Files.readString(Path.of(args[0]));
            actualText = Files.readString(Path.of(args[1]));
        } catch (IOException e) {
            err.println("读文件失败：" + e.getMessage());
            return USAGE;
        } catch (RuntimeException e) {
            // 路径非法（InvalidPathException 等）同样算用法错误，不能静默当「一致」
            err.println("路径无效：" + e.getMessage());
            return USAGE;
        }

        DiffRunner.Result result;
        try {
            result = compareTexts(baselineText, actualText);
        } catch (IllegalArgumentException e) {
            err.println("CSV 解析失败：" + e.getMessage());
            return USAGE;
        }
        out.println(result);
        return result.identical ? SAME : DIVERGED;
    }

    /**
     * 比对两份 CSV 文本。
     *
     * <p>表头不一致时直接判分叉：若拿基准表头去比本作数据，
     * 字段名会错位贴标签，给出的「第一个分叉字段」就是假的。
     */
    public static DiffRunner.Result compareTexts(String baselineText, String actualText) {
        DiffRunner.Csv baseline = DiffRunner.parse(baselineText);
        DiffRunner.Csv actual = DiffRunner.parse(actualText);
        if (!java.util.Arrays.equals(baseline.header, actual.header)) {
            return DiffRunner.Result.diverge(0, firstFrameOf(baseline), "<表头>",
                    String.join(",", baseline.header), String.join(",", actual.header));
        }
        return DiffRunner.compare(baseline.header, baseline.rows, actual.rows);
    }

    /** 表头分叉时用首帧帧号标注位置，取不到就退回 0。 */
    private static int firstFrameOf(DiffRunner.Csv csv) {
        if (csv.rows.isEmpty()) {
            return 0;
        }
        int frameCol = -1;
        for (int i = 0; i < csv.header.length; i++) {
            if ("frame".equals(csv.header[i])) {
                frameCol = i;
                break;
            }
        }
        if (frameCol < 0 || frameCol >= csv.rows.get(0).length) {
            return 0;
        }
        try {
            return Integer.parseInt(csv.rows.get(0)[frameCol].trim());
        } catch (NumberFormatException e) {
            return 0;
        }
    }
}
