package probe;

/**
 * 差分比对器的自测。
 *
 * <p>为什么比对器要自测：它是整个项目的验收根基（04-detailed-design.md §9.4）。
 * 若比对器本身有 bug（比如漏比某列、分叉定位错位），会给出「通过」的假结论，
 * 这比没有测试更危险。所以这里用**手工构造的 CSV** 验证它确实能抓到每一类分叉。
 *
 * <p>这些用例不依赖 ROM：伪造两份帧表即可验证比对逻辑。
 */
public final class ProbeSelfTest {

    private ProbeSelfTest() {}

    private static int passed;
    private static int failed;

    public static void main(String[] args) {
        passed = 0;
        failed = 0;

        identicalTables();
        singleFieldDivergence();
        firstDivergenceWins();
        rowCountMismatch();
        columnCountMismatch();
        headerParsing();
        cliEntryPoint();

        System.out.println();
        System.out.println("  合计：通过 " + passed + " / 失败 " + failed);
        System.exit(failed == 0 ? 0 : 1);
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

    private static final String[] HEADER = {"frame", "playerXpx", "playerYpx", "cameraLeft"};

    private static String[] row(int frame, int px, int py, int cam) {
        return new String[]{String.valueOf(frame), String.valueOf(px),
                String.valueOf(py), String.valueOf(cam)};
    }

    private static void identicalTables() {
        System.out.println("[DiffRunner] 完全一致");
        java.util.List<String[]> a = java.util.List.of(
                row(0, 40, 180, 0), row(1, 41, 180, 0), row(2, 42, 180, 0));
        java.util.List<String[]> b = java.util.List.of(
                row(0, 40, 180, 0), row(1, 41, 180, 0), row(2, 42, 180, 0));

        DiffRunner.Result r = DiffRunner.compare(HEADER, a, b);
        check("同内容判定为一致", r.identical, r.toString());
        check("一致时无分叉帧", r.firstDivergentFrame == -1, "frame=" + r.firstDivergentFrame);
    }

    private static void singleFieldDivergence() {
        System.out.println("[DiffRunner] 单字段分叉");
        java.util.List<String[]> base = java.util.List.of(
                row(0, 40, 180, 0), row(1, 41, 180, 0));
        // 第 1 帧 x 差 1 个亚像素级别的差异也必须被抓到
        java.util.List<String[]> mine = java.util.List.of(
                row(0, 40, 180, 0), row(1, 42, 180, 0));

        DiffRunner.Result r = DiffRunner.compare(HEADER, base, mine);
        check("判定为分叉", !r.identical, r.toString());
        check("定位到第 1 帧", r.firstDivergentFrame == 1, "frame=" + r.firstDivergentFrame);
        check("定位到 playerXpx 字段", "playerXpx".equals(r.field), "field=" + r.field);
        check("报出基准值", "41".equals(r.expected), "expected=" + r.expected);
        check("报出本作值", "42".equals(r.actual), "actual=" + r.actual);
    }

    private static void firstDivergenceWins() {
        System.out.println("[DiffRunner] 只报首个分叉");
        java.util.List<String[]> base = java.util.List.of(
                row(0, 0, 0, 0), row(1, 0, 0, 0), row(2, 0, 0, 0));
        // 第 1 帧和第 2 帧都错，必须只报第 1 帧
        java.util.List<String[]> mine = java.util.List.of(
                row(0, 0, 0, 0), row(1, 9, 0, 0), row(2, 9, 0, 0));

        DiffRunner.Result r = DiffRunner.compare(HEADER, base, mine);
        check("只报最早的分叉帧", r.firstDivergentFrame == 1,
                "frame=" + r.firstDivergentFrame + "（应只报 1，不报 2）");
    }

    private static void rowCountMismatch() {
        System.out.println("[DiffRunner] 帧数不同");
        java.util.List<String[]> base = java.util.List.of(
                row(0, 0, 0, 0), row(1, 0, 0, 0), row(2, 0, 0, 0));
        java.util.List<String[]> mine = java.util.List.of(
                row(0, 0, 0, 0), row(1, 0, 0, 0));

        DiffRunner.Result r = DiffRunner.compare(HEADER, base, mine);
        check("帧数不同判为分叉", !r.identical, r.toString());
        check("帧数不同报 <帧数>", "<帧数>".equals(r.field), "field=" + r.field);
    }

    private static void columnCountMismatch() {
        System.out.println("[DiffRunner] 列数不同");
        java.util.List<String[]> base = java.util.List.<String[]>of(row(0, 0, 0, 0));
        java.util.List<String[]> mine = java.util.List.<String[]>of(new String[]{"0", "0", "0"});

        DiffRunner.Result r = DiffRunner.compare(HEADER, base, mine);
        check("列数不同判为分叉", !r.identical, r.toString());
        check("列数不同报 <列数>", "<列数>".equals(r.field), "field=" + r.field);
    }

    private static void headerParsing() {
        System.out.println("[DiffRunner] CSV 解析");
        String csv = "frame,playerXpx\n0,40\n1,41\n";
        DiffRunner.Csv p = DiffRunner.parse(csv);
        check("表头解析正确", p.header.length == 2 && "playerXpx".equals(p.header[1]),
                "header=" + String.join(",", p.header));
        check("数据行数正确", p.rows.size() == 2, "rows=" + p.rows.size());
        check("首行数据正确", "41".equals(p.rows.get(1)[1]),
                "actual=" + p.rows.get(1)[1]);

        // 空内容必须报错，不能静默返回空表（否则会假装「一致」）
        boolean threw = false;
        try {
            DiffRunner.parse("   ");
        } catch (IllegalArgumentException e) {
            threw = true;
        }
        check("空 CSV 抛异常", threw, "空内容被静默接受了");
    }

    /**
     * V6 命令行入口：只验证「不读文件的那部分」与「错误路径返回 USAGE」，
     * 避免测试依赖系统临时目录。真实文件读取由 run.sh --diff 手动验证。
     */
    private static void cliEntryPoint() {
        System.out.println("[DiffCli] 命令行入口");

        // 1) 表头一致 + 内容一致 → identical
        String csv = "frame,playerXpx\n0,40\n1,41\n";
        DiffRunner.Result same = DiffCli.compareTexts(csv, csv);
        check("同表头同内容判为一致", same.identical, same.toString());

        // 2) 表头不一致必须报 <表头>，不能拿基准表头去贴本作数据
        String otherHeader = "frame,playerYpx\n0,40\n1,41\n";
        DiffRunner.Result head = DiffCli.compareTexts(csv, otherHeader);
        check("表头不一致判为分叉", !head.identical, head.toString());
        check("表头不一致报 <表头>", "<表头>".equals(head.field), "field=" + head.field);
        check("表头分叉报出两侧表头",
                "frame,playerXpx".equals(head.expected)
                        && "frame,playerYpx".equals(head.actual),
                "expected=" + head.expected + " actual=" + head.actual);

        // 3) 参数个数不对 → USAGE，且不能是 SAME（否则脚本会误判为通过）
        java.io.PrintStream sink = new java.io.PrintStream(
                java.io.OutputStream.nullOutputStream());
        int rcArgs = DiffCli.run(new String[]{"only-one.csv"}, sink, sink);
        check("参数不足返回 USAGE", rcArgs == DiffCli.USAGE, "rc=" + rcArgs);
        check("USAGE 不等于 SAME", DiffCli.USAGE != DiffCli.SAME, "两者相等则无法区分失败");

        // 4) 文件不存在 → USAGE，不能抛异常退出也不能假装一致
        int rcMissing = DiffCli.run(
                new String[]{"no-such-baseline.csv", "no-such-actual.csv"}, sink, sink);
        check("文件不存在返回 USAGE", rcMissing == DiffCli.USAGE, "rc=" + rcMissing);

        // 5) 内容分叉 → DIVERGED
        String diverged = "frame,playerXpx\n0,40\n1,42\n";
        int rcDiff = DiffCli.run(new String[]{"-", "-"}, sink, sink);
        check("无法读取的路径不返回 SAME", rcDiff != DiffCli.SAME, "rc=" + rcDiff);
        check("分叉文本被判为分叉", !DiffCli.compareTexts(csv, diverged).identical,
                "第 1 帧 x 差 1 应被抓到");
    }
}
