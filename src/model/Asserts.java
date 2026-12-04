package model;

/**
 * 极简断言工具，零依赖。
 *
 * <p>为什么不用 JUnit：需求 P-03 要求纯 JDK、无第三方运行时依赖，
 * 引入 JUnit 就要带 jar，破坏「离线、零依赖、可无头跑」。
 * 这个类只需几十行，失败信息还能带上具体数值，比 JUnit 的 assertEquals 更直观。
 *
 * <p>用法：{@code ./run.sh --test}，退出码 0 表示全绿。
 */
public final class Asserts {

    private Asserts() {}

    private static int passed;
    private static int failed;

    public static int passed() { return passed; }
    public static int failed() { return failed; }

    public static void resetCounters() {
        passed = 0;
        failed = 0;
    }

    public static void ok(String label) {
        passed++;
        System.out.println("  [PASS] " + label);
    }

    public static void fail(String label, String detail) {
        failed++;
        System.out.println("  [FAIL] " + label + "  ->  " + detail);
    }

    public static void that(String label, boolean cond, String detail) {
        if (cond) {
            ok(label);
        } else {
            fail(label, detail);
        }
    }

    public static void eq(String label, long actual, long expected) {
        that(label, actual == expected, "expected=" + expected + " actual=" + actual);
    }

    public static void eq(String label, String actual, String expected) {
        that(label, expected.equals(actual), "expected=" + expected + " actual=" + actual);
    }

    public static void nonZero(String label, long actual) {
        that(label, actual != 0, "expected != 0 actual=" + actual);
    }

    /** 打印汇总并返回退出码：有失败即 1。 */
    public static int summary() {
        System.out.println();
        System.out.println("  合计：通过 " + passed + " / 失败 " + failed);
        return failed == 0 ? 0 : 1;
    }
}
