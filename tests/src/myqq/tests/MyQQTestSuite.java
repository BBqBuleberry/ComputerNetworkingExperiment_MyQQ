package myqq.tests;

/** Offline test runner. Exit code 0 only when every test passes. */
public final class MyQQTestSuite {
    private MyQQTestSuite() {
    }

    public static void main(String[] args) {
        System.out.println("MyQQ automated tests - Java " + System.getProperty("java.version"));
        System.out.println("Headless mode expected; no real Swing window is created here.");
        JsonUnitTest.runAll();
        P2PTest.runAll();
        CsIntegrationTest.runAll();
        int exit = TestSupport.summary();
        if (exit != 0) {
            System.exit(exit);
        }
    }
}
