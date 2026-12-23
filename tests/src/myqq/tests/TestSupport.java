package myqq.tests;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** Tiny test harness: no JUnit download needed for an offline course demo. */
final class TestSupport {
    interface TestBody {
        void run() throws Exception;
    }

    private static int passed;
    private static final List<String> failed = new ArrayList<String>();
    private static final List<String> allNames = new ArrayList<String>();

    private TestSupport() {
    }

    static void run(String name, TestBody body) {
        allNames.add(name);
        try {
            body.run();
            passed++;
            System.out.println("[PASS] " + name);
        } catch (Throwable error) {
            failed.add(name);
            System.out.println("[FAIL] " + name + " -> " + error);
            error.printStackTrace(System.out);
        }
    }

    static void section(String title) {
        System.out.println();
        System.out.println("== " + title + " ==");
    }

    static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }

    static void equal(Object expected, Object actual, String message) {
        if (!Objects.equals(expected, actual)) {
            throw new AssertionError(message + "：期望 <" + expected + ">，实际 <" + actual + ">");
        }
    }

    static void truthy(MapLike map, String key, String message) {
        check(Boolean.TRUE.equals(map.value(key)), message + "（" + key + "=" + map.value(key) + "）");
    }

    interface MapLike {
        Object value(String key);
    }

    static int summary() {
        System.out.println();
        System.out.println("============================================================");
        System.out.println("MyQQ 自动化测试：通过 " + passed + " 项，失败 " + failed.size()
                + " 项，共 " + allNames.size() + " 项");
        if (!failed.isEmpty()) {
            System.out.println("失败项：" + failed);
        }
        System.out.println("============================================================");
        return failed.isEmpty() ? 0 : 1;
    }
}
