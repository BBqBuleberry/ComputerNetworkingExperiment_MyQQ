package myqq.cs.server;

import com.formdev.flatlaf.FlatLightLaf;
import myqq.cs.shared.Protocol;

import javax.swing.JOptionPane;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import java.awt.Color;
import java.awt.Font;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.concurrent.CountDownLatch;

/**
 * GUI/headless entry point for the C/S server.
 *
 * <pre>
 * java -jar myqq-server.jar
 * java -jar myqq-server.jar --headless --port=19091 --db=data/myqq.db
 * </pre>
 */
public final class ServerMain {
    private ServerMain() {
    }

    public static void main(String[] args) {
        final Options options;
        try {
            options = Options.parse(args);
        } catch (IllegalArgumentException e) {
            System.err.println("参数错误：" + e.getMessage());
            System.err.println("使用 --help 查看用法。");
            System.exit(2);
            return;
        }
        if (options.help) {
            printHelp();
            return;
        }
        configureSqliteNativeTemp();
        if (options.headless) {
            runHeadless(options);
            return;
        }
        try {
            FlatLightLaf.setup();
            UIManager.put("defaultFont", new Font("Microsoft YaHei UI", Font.PLAIN, 14));
            UIManager.put("Component.arc", 14);
            UIManager.put("Button.arc", 14);
            UIManager.put("TextComponent.arc", 12);
            UIManager.put("Component.focusWidth", 1);
            UIManager.put("Component.innerFocusWidth", 1);
            UIManager.put("ScrollBar.thumbArc", 999);
            UIManager.put("ScrollBar.width", 12);
            UIManager.put("OptionPane.okButtonText", "知道了");
            UIManager.put("Panel.background", new Color(0xF3F6FB));
        } catch (Throwable ignored) {
            // Built-in Swing look and feel is an acceptable fallback.
        }
        SwingUtilities.invokeLater(new Runnable() {
            @Override
            public void run() {
                Database database = null;
                try {
                    database = openDatabase(options);
                    ServerFrame frame = new ServerFrame(database, options);
                    frame.setVisible(true);
                } catch (Throwable error) {
                    if (database != null) {
                        database.close();
                    }
                    error.printStackTrace();
                    JOptionPane.showMessageDialog(null, "服务端启动失败：\n" + rootMessage(error)
                                    + "\n\nSQLite 演示请使用 dist 目录下的 run-server.bat；"
                                    + "SQL Server 请检查驱动、环境变量和建表脚本。",
                            "MyQQ 服务端", JOptionPane.ERROR_MESSAGE);
                    System.exit(1);
                }
            }
        });
    }

    private static Database openDatabase(Options options) throws Exception {
        return new Database(options.dbUrl, options.driver, options.dbUser, options.dbPassword, options.autoInit);
    }

    /**
     * sqlite-jdbc extracts its small native library to a temporary directory.
     * Prefer a writable folder next to the application data so the portable
     * package also works when the system TEMP is locked down by policy.
     */
    private static void configureSqliteNativeTemp() {
        if (System.getProperty("org.sqlite.tmpdir") != null) {
            return;
        }
        try {
            Path dir = Paths.get(System.getProperty("user.dir"), "data", ".sqlite-tmp").toAbsolutePath();
            Files.createDirectories(dir);
            System.setProperty("org.sqlite.tmpdir", dir.toString());
        } catch (Exception ignored) {
            // Fall back to sqlite-jdbc's default java.io.tmpdir handling.
        }
    }

    private static void runHeadless(final Options options) {
        final DateTimeFormatter clock = DateTimeFormatter.ofPattern("HH:mm:ss");
        Database database = null;
        try {
            database = openDatabase(options);
            final ChatServer server = new ChatServer(database, new ChatServer.Listener() {
                private void print(String level, String message) {
                    System.out.println("[" + LocalTime.now().format(clock) + "] [" + level + "] " + message);
                    System.out.flush();
                }

                @Override
                public void onLog(String message) {
                    print("INFO", message);
                }

                @Override
                public void onStateChanged(boolean running) {
                    if (running) {
                        print("READY", "MYQQ_SERVER_READY " + options.bind + ":" + options.port);
                    } else {
                        print("INFO", "MYQQ_SERVER_STOPPED");
                    }
                }

                @Override
                public void onDataChanged() {
                    // Headless mode relies on request responses and console logs.
                }
            });
            server.start(options.bind, options.port);
            final Database toClose = database;
            final CountDownLatch keepAlive = new CountDownLatch(1);
            Runtime.getRuntime().addShutdownHook(new Thread(new Runnable() {
                @Override
                public void run() {
                    try {
                        server.stop();
                    } finally {
                        toClose.close();
                        keepAlive.countDown();
                    }
                }
            }, "myqq-server-shutdown"));
            keepAlive.await();
        } catch (Exception e) {
            System.err.println("MYQQ_SERVER_START_FAILED " + rootMessage(e));
            e.printStackTrace();
            if (database != null) {
                database.close();
            }
            System.exit(1);
        }
    }

    private static void printHelp() {
        System.out.println("MyQQ 服务端（C/S）");
        System.out.println("  java -jar myqq-server.jar [选项]");
        System.out.println();
        System.out.println("  --port=19091        监听端口，默认 19091（也可用环境变量 MYQQ_PORT）");
        System.out.println("  --bind=0.0.0.0      监听地址，默认 0.0.0.0（所有 IPv4 网卡）");
        System.out.println("  --db=<SQLite路径>   SQLite 文件，默认 data/myqq.db");
        System.out.println("  --headless          不打开 Swing 窗口，只打印日志");
        System.out.println("  --help              显示本帮助");
        System.out.println();
        System.out.println("SQL Server（需教师提供 mssql-jdbc 驱动 jar）使用环境变量：");
        System.out.println("  MYQQ_DB_URL=jdbc:sqlserver://服务器IP:1433;databaseName=MyQQ;encrypt=false");
        System.out.println("  MYQQ_DB_DRIVER=com.microsoft.sqlserver.jdbc.SQLServerDriver");
        System.out.println("  MYQQ_DB_USER=sa  MYQQ_DB_PASSWORD=你的密码");
        System.out.println("先执行 sql/sqlserver-schema.sql；SQL Server 适配未在本机实测，SQLite 为演示主路径。");
    }

    private static String rootMessage(Throwable error) {
        Throwable current = error;
        while (current.getCause() != null && current.getCause() != current) {
            current = current.getCause();
        }
        String message = current.getMessage();
        return message == null || message.trim().length() == 0 ? current.getClass().getSimpleName() : message;
    }

    /** Immutable launch options read from arguments/environment. */
    public static final class Options {
        final int port;
        final String bind;
        final String dbUrl;
        final String driver;
        final String dbUser;
        final String dbPassword;
        final boolean autoInit;
        final boolean headless;
        final boolean help;

        private Options(int port, String bind, String dbUrl, String driver, String dbUser,
                        String dbPassword, boolean autoInit, boolean headless, boolean help) {
            this.port = port;
            this.bind = bind;
            this.dbUrl = dbUrl;
            this.driver = driver;
            this.dbUser = dbUser;
            this.dbPassword = dbPassword;
            this.autoInit = autoInit;
            this.headless = headless;
            this.help = help;
        }

        static Options parse(String[] args) {
            int port = intEnv("MYQQ_PORT", Protocol.DEFAULT_PORT);
            String bind = env("MYQQ_BIND", "0.0.0.0");
            String dbUrl = env("MYQQ_DB_URL", defaultSqliteUrl());
            String driver = env("MYQQ_DB_DRIVER", defaultDriver(dbUrl));
            String dbUser = env("MYQQ_DB_USER", null);
            String dbPassword = env("MYQQ_DB_PASSWORD", "");
            boolean autoInit = boolEnv("MYQQ_DB_AUTO_INIT", true);
            boolean headless = false;
            boolean help = false;
            for (int i = 0; i < args.length; i++) {
                String arg = args[i];
                if ("--help".equals(arg) || "-h".equals(arg)) {
                    help = true;
                } else if ("--headless".equals(arg)) {
                    headless = true;
                } else if ("--no-init".equals(arg)) {
                    autoInit = false;
                } else if (arg.startsWith("--port=")) {
                    port = parsePort(arg.substring("--port=".length()));
                } else if (arg.startsWith("--bind=")) {
                    bind = arg.substring("--bind=".length()).trim();
                } else if (arg.startsWith("--db=")) {
                    String value = arg.substring("--db=".length()).trim();
                    dbUrl = value.startsWith("jdbc:") ? value : "jdbc:sqlite:" + value.replace('\\', '/');
                    if (!value.startsWith("jdbc:") && env("MYQQ_DB_DRIVER", null) == null
                            && driver != null && driver.startsWith("com.microsoft")) {
                        driver = "org.sqlite.JDBC";
                    }
                } else if (arg.startsWith("--driver=")) {
                    driver = arg.substring("--driver=".length()).trim();
                } else if (arg.startsWith("--db-user=")) {
                    dbUser = arg.substring("--db-user=".length());
                } else if (arg.startsWith("--db-password=")) {
                    dbPassword = arg.substring("--db-password=".length());
                } else {
                    throw new IllegalArgumentException("未知选项 " + arg);
                }
            }
            if (bind.length() == 0) {
                throw new IllegalArgumentException("--bind 不能为空");
            }
            if (!dbUrl.startsWith("jdbc:")) {
                throw new IllegalArgumentException("数据库 URL 必须以 jdbc: 开头");
            }
            return new Options(port, bind, dbUrl, driver, dbUser, dbPassword, autoInit, headless, help);
        }

        private static int parsePort(String value) {
            try {
                int port = Integer.parseInt(value.trim());
                if (port < 1 || port > 65535) {
                    throw new NumberFormatException();
                }
                return port;
            } catch (NumberFormatException e) {
                throw new IllegalArgumentException("端口必须是 1～65535 的整数");
            }
        }

        private static String defaultSqliteUrl() {
            return "jdbc:sqlite:" + new File("data/myqq.db").getAbsolutePath().replace('\\', '/');
        }

        private static String defaultDriver(String url) {
            if (url.startsWith("jdbc:sqlite:")) {
                return "org.sqlite.JDBC";
            }
            if (url.startsWith("jdbc:sqlserver:")) {
                return "com.microsoft.sqlserver.jdbc.SQLServerDriver";
            }
            return "";
        }

        private static String env(String key, String fallback) {
            String value = System.getenv(key);
            return value == null || value.trim().length() == 0 ? fallback : value;
        }

        private static int intEnv(String key, int fallback) {
            String value = System.getenv(key);
            if (value == null || value.trim().length() == 0) {
                return fallback;
            }
            try {
                int parsed = Integer.parseInt(value.trim());
                return parsed >= 1 && parsed <= 65535 ? parsed : fallback;
            } catch (NumberFormatException e) {
                return fallback;
            }
        }

        private static boolean boolEnv(String key, boolean fallback) {
            String value = System.getenv(key);
            if (value == null || value.trim().length() == 0) {
                return fallback;
            }
            return !("false".equalsIgnoreCase(value.trim()) || "0".equals(value.trim()));
        }
    }
}
