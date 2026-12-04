package probe;

/**
 * 逐帧差分比对器（02-architecture.md §7「差分层」，04-detailed-design.md §9）。
 *
 * <p><b>这是唯一能证明「完全一致」的手段</b>（需求 R2.1~R2.3）。
 * 没有它，所有「一致」判断都是主观的。
 *
 * <p>工作方式：原版 ROM 在 FCEUX 里用 Lua 逐帧导出 RAM 快照成 CSV（基准），
 * 本作也用探针逐帧导出同格式 CSV，然后逐帧逐字段比对，
 * <b>精确定位第一个分叉帧</b>——这是调试帧级逻辑的唯一有效办法（§9.4）。
 *
 * <p>P0 阶段：比对核心已完整实现且<b>不依赖 ROM</b>（纯字符串比较），
 * 因此可以真实自测；缺的只是基准 CSV 与探测地址（待 ROM 核准）。
 *
 * <p>比对必须是<b>严格相等</b>：不做容差。任何「差不多」都会掩盖真实分叉。
 */
public final class DiffRunner {

    private DiffRunner() {}

    /** 比对结果。 */
    public static final class Result {
        /** 是否完全一致。 */
        public final boolean identical;
        /** 首个分叉帧的行号（0 基，对应数据行，不含表头）。无分叉时为 -1。 */
        public final int firstDivergentRow;
        /** 首个分叉帧的帧号（取自 frame 列），无分叉时为 -1。 */
        public final int firstDivergentFrame;
        /** 首个分叉的字段名。 */
        public final String field;
        /** 基准值。 */
        public final String expected;
        /** 本作值。 */
        public final String actual;
        /** 人类可读的说明。 */
        public final String message;

        private Result(boolean identical, int row, int frame,
                       String field, String expected, String actual, String message) {
            this.identical = identical;
            this.firstDivergentRow = row;
            this.firstDivergentFrame = frame;
            this.field = field;
            this.expected = expected;
            this.actual = actual;
            this.message = message;
        }

        static Result same(int rows) {
            return new Result(true, -1, -1, null, null, null,
                    "逐帧完全一致，共 " + rows + " 帧");
        }

        static Result diverge(int row, int frame, String field, String expected, String actual) {
            return new Result(false, row, frame, field, expected, actual,
                    "第 " + frame + " 帧（数据行 " + row + "）字段 " + field
                            + " 分叉：基准=" + expected + " 本作=" + actual);
        }

        @Override
        public String toString() {
            return (identical ? "[一致] " : "[分叉] ") + message;
        }
    }

    /**
     * 比对两份帧表。
     *
     * @param header   表头（字段名），两份必须一致
     * @param baseline 基准帧表（每行一个 {@link String} 数组，长度与 header 相同）
     * @param actual   本作帧表
     * @return 比对结果，首个分叉位置
     */
    public static Result compare(String[] header, java.util.List<String[]> baseline,
                                 java.util.List<String[]> actual) {
        if (header == null || header.length == 0) {
            throw new IllegalArgumentException("表头不能为空");
        }
        int frameCol = indexOf(header, "frame");

        // 帧数不同本身就是分叉：少一帧说明某一方提前结束（死亡/卡死/掉坑时机不同）
        int min = Math.min(baseline.size(), actual.size());
        if (baseline.size() != actual.size()) {
            int row = min;
            int frame = frameCol >= 0 && row < actual.size() && row < baseline.size()
                    ? parseIntOr(actual.get(row)[frameCol], -1) : row;
            return Result.diverge(row, frame, "<帧数>",
                    String.valueOf(baseline.size()), String.valueOf(actual.size()));
        }

        // 先找列数/字段级差异
        for (int r = 0; r < min; r++) {
            String[] b = baseline.get(r);
            String[] a = actual.get(r);
            if (b.length != header.length || a.length != header.length) {
                return Result.diverge(r, frameOf(a, frameCol, r), "<列数>",
                        String.valueOf(b.length), String.valueOf(a.length));
            }
            // 逐字段比对，字段顺序按表头固定，保证「首个分叉」稳定可复现
            for (int c = 0; c < header.length; c++) {
                if (!b[c].equals(a[c])) {
                    return Result.diverge(r, frameOf(a, frameCol, r), header[c], b[c], a[c]);
                }
            }
        }
        return Result.same(min);
    }

    /**
     * 解析 CSV 文本（首行为表头）。
     *
     * <p>只支持最基本的逗号分隔与无引号字段——探测输出由我们自己控制，
     * 不需要完整 CSV 规范。保留此约束以免引入复杂度。
     */
    public static Csv parse(String text) {
        if (text == null || text.isBlank()) {
            throw new IllegalArgumentException("CSV 内容为空");
        }
        String[] lines = text.strip().split("\\R");
        java.util.List<String[]> rows = new java.util.ArrayList<>();
        for (String line : lines) {
            if (line.isBlank()) continue;
            rows.add(line.split(",", -1));
        }
        if (rows.isEmpty()) {
            throw new IllegalArgumentException("CSV 无有效行");
        }
        String[] header = rows.get(0);
        java.util.List<String[]> data = new java.util.ArrayList<>(rows.subList(1, rows.size()));
        return new Csv(header, data);
    }

    /** 解析后的 CSV。 */
    public static final class Csv {
        public final String[] header;
        public final java.util.List<String[]> rows;

        Csv(String[] header, java.util.List<String[]> rows) {
            this.header = header;
            this.rows = rows;
        }
    }

    private static int indexOf(String[] header, String name) {
        for (int i = 0; i < header.length; i++) {
            if (header[i].equals(name)) return i;
        }
        return -1;
    }

    private static int frameOf(String[] row, int frameCol, int fallback) {
        if (frameCol < 0 || frameCol >= row.length) return fallback;
        return parseIntOr(row[frameCol], fallback);
    }

    private static int parseIntOr(String s, int fallback) {
        try {
            return Integer.parseInt(s.trim());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }
}
