package myqq.tests;

import myqq.cs.client.ChatFrame;
import myqq.cs.client.CsClient;
import myqq.cs.client.LoginFrame;
import myqq.cs.client.MainFrame;
import myqq.cs.client.ProfileDialog;
import myqq.cs.client.RegisterDialog;
import myqq.cs.client.UiKit;
import myqq.cs.client.SearchFriendDialog;
import myqq.cs.server.ChatServer;
import myqq.cs.server.Database;
import myqq.cs.server.ServerFrame;
import myqq.cs.server.ServerMain;
import myqq.cs.shared.Meta;
import myqq.cs.shared.Protocol;
import myqq.cs.shared.UserInfo;
import myqq.cs.shared.Values;
import myqq.p2p.P2PChatFrame;

import javax.imageio.ImageIO;
import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.SwingUtilities;
import java.awt.Graphics2D;
import java.awt.Window;
import java.awt.image.BufferedImage;
import java.io.File;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.Callable;

/**
 * Optional UI smoke/screenshot tool. Run with a real desktop (NOT -Djava.awt.headless=true):
 *
 *   powershell -ExecutionPolicy Bypass -File scripts\make-screenshots.ps1
 *
 * It constructs the real Swing windows with live data and paints their content
 * into PNG files. No screen capture, Robot or user input is used.
 */
public final class UiSnapshotTool {
    private UiSnapshotTool() {
    }

    public static void main(String[] args) throws Exception {
        if (java.awt.GraphicsEnvironment.isHeadless()) {
            throw new IllegalStateException("UiSnapshotTool needs a desktop; run without -Djava.awt.headless=true");
        }
        Path root = new File(System.getProperty("user.dir")).toPath();
        Path out = root.resolve("docs").resolve("screenshots");
        Files.createDirectories(out);
        UiKit.setupLookAndFeel();

        final LoginFrame login = onEdt(() -> new LoginFrame());
        render(login, out.resolve("01-login.png"));
        final RegisterDialog register = onEdt(() -> new RegisterDialog(login, "127.0.0.1", Protocol.DEFAULT_PORT));
        render(register, out.resolve("02-register.png"));
        register.dispose();

        final P2PChatFrame p2p = onEdt(P2PChatFrame::new);
        render(p2p, out.resolve("06-p2p.png"));
        p2p.dispose();

        Path uiDir = root.resolve("build").resolve("ui-snapshot");
        Files.createDirectories(uiDir);
        Path dbFile = uiDir.resolve("snapshot.db");
        Files.deleteIfExists(dbFile);
        Database database = Database.sqlite(dbFile.toString(), true);
        ServerMain.Options options = newServerOptions(19192, "jdbc:sqlite:" + dbFile.toString().replace('\\', '/'));
        final ServerFrame serverFrame = onEdt(() -> new ServerFrame(database, options));
        onEdt(() -> {
            ((JButton) field(serverFrame, "startButton")).doClick();
            return null;
        });
        waitFor("server listening", 5000, () -> field(serverFrame, "server") != null);

        final CsClient aliceClient = new CsClient("127.0.0.1", 19192);
        final CsClient bobClient = new CsClient("127.0.0.1", 19192);
        Map<String, Object> aliceReg = request(aliceClient, Protocol.REGISTER,
                "qq", 2001L, "password", "Demo#2026", "nickname", "小爱", "sex", "女", "age", 20);
        Map<String, Object> bobReg = request(bobClient, Protocol.REGISTER,
                "qq", 2002L, "password", "Demo#2026", "nickname", "阿博", "sex", "男", "age", 21);
        TestSupport.check(aliceReg.get("user") != null && bobReg.get("user") != null, "register snapshot users");
        Map<String, Object> aliceLogin = request(aliceClient, Protocol.LOGIN,
                "qq", 2001L, "password", "Demo#2026", "state", 1);
        request(bobClient, Protocol.LOGIN, "qq", 2002L, "password", "Demo#2026", "state", 2);
        final UserInfo alice = UserInfo.fromMap(Values.map(aliceLogin.get("user")));
        final Meta meta = Meta.fromMap(Values.map(aliceLogin.get("meta")));
        request(aliceClient, Protocol.ADD_FRIEND, "targetId", 2002L);
        request(aliceClient, Protocol.UPDATE_PROFILE, "nickname", "小爱", "faceId", 2, "sex", "女",
                "age", 20, "name", "林晓爱", "starId", 7, "bloodTypeId", 1);
        final Map<String, Object> loginAgain = request(aliceClient, Protocol.GET_META);
        Map<String, Object> friendsData = request(aliceClient, Protocol.GET_FRIENDS);
        final UserInfo bob = UserInfo.fromMap(Values.mapList(friendsData.get("friends")).get(0));

        request(aliceClient, Protocol.SEND_MESSAGE, "toUserId", 2002L,
                "message", "阿博，晚上好！C/S 版已经连上了，你那边能收到吗？");
        request(bobClient, Protocol.SEND_MESSAGE, "toUserId", 2001L,
                "message", "收到！界面和数据库都是真的，\n聊天记录也已经存进服务端了。");
        request(aliceClient, Protocol.SEND_MESSAGE, "toUserId", 2002L,
                "message", "太好了，明天线下演示就用这一套。");

        final CsClient mainClient = new CsClient("127.0.0.1", 19192);
        Map<String, Object> mainLogin = request(mainClient, Protocol.LOGIN,
                "qq", 2001L, "password", "Demo#2026", "state", 1);
        final UserInfo mainUser = UserInfo.fromMap(Values.map(mainLogin.get("user")));
        final Meta mainMeta = Meta.fromMap(Values.map(mainLogin.get("meta")));
        // The temporary Alice connection is no longer needed; the new login replaced it.
        aliceClient.close();
        final MainFrame main = onEdt(() -> new MainFrame(mainClient, mainUser, mainMeta, "127.0.0.1", 19192));
        waitFor("friend table loaded", 5000, () -> onEdt(() -> {
            JTable friends = (JTable) field(main, "friendTable");
            return friends.getRowCount() >= 1;
        }));
        onEdt(() -> {
            JTable friends = (JTable) field(main, "friendTable");
            friends.setRowSelectionInterval(0, 0);
            return null;
        });
        render(main, out.resolve("04-main.png"));

        final UserInfo aliceForChat = mainUser;
        final UserInfo bobForChat = bob;
        final ChatFrame chat = onEdt(() -> {
            Field field = main.getClass().getDeclaredField("friends");
            field.setAccessible(true);
            @SuppressWarnings("unchecked")
            Map<Long, UserInfo> friends = (Map<Long, UserInfo>) field.get(main);
            UserInfo friend = friends.get(Long.valueOf(2002L));
            ChatFrame frame = new ChatFrame(mainClient, aliceForChat, friend, null);
            frame.setTitle("MyQQ · 与 " + friend.getNickname() + " 聊天");
            return frame;
        });
        // create the native peer before the async history response arrives
        // (ChatFrame intentionally ignores callbacks after the window is disposed).
        onEdt(() -> {
            if (!chat.isDisplayable()) {
                chat.addNotify();
            }
            chat.validate();
            return null;
        });
        waitFor("chat history loaded", 5000, () -> {
            try {
                String text = ((javax.swing.JLabel) field(chat, "statusLabel")).getText();
                return text.startsWith("已加载") && text.contains("条");
            } catch (Exception e) {
                return false;
            }
        });
        render(chat, out.resolve("05-chat.png"));

        Thread.sleep(700L);
        render(serverFrame, out.resolve("03-server.png"));

        final SearchFriendDialog search = onEdt(() -> new SearchFriendDialog(main, mainClient));
        render(search, out.resolve("07-search-friend.png"));
        search.dispose();

        final ProfileDialog profile = onEdt(() -> {
            try {
                return new ProfileDialog(main, mainClient, mainUser, mainMeta);
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        });
        render(profile, out.resolve("08-profile.png"));
        profile.dispose();

        // Avoid MainFrame.onDisconnected opening a fresh login window while cleaning up.
        Field exiting = MainFrame.class.getDeclaredField("exiting");
        exiting.setAccessible(true);
        exiting.setBoolean(main, true);
        chat.dispose();
        main.dispose();
        serverFrame.dispose();
        try {
            ChatServer running = (ChatServer) field(serverFrame, "server");
            if (running != null) {
                running.stop();
            }
        } catch (Exception ignored) {
            // The snapshot process is about to exit.
        }
        bobClient.close();
        mainClient.close();
        database.close();
        login.dispose();
        System.out.println("UI_SNAPSHOTS_OK " + out.toAbsolutePath());
        System.exit(0);
    }

    @SuppressWarnings("unchecked")
    private static ServerMain.Options newServerOptions(int port, String dbUrl) throws Exception {
        Class<?> type = ServerMain.Options.class;
        Constructor<?> constructor = type.getDeclaredConstructors()[0];
        constructor.setAccessible(true);
        return (ServerMain.Options) constructor.newInstance(port, "127.0.0.1", dbUrl, "org.sqlite.JDBC",
                null, "", true, false, false);
    }

    private static Object field(Object target, String name) throws Exception {
        Field field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field.get(target);
    }

    private static Map<String, Object> request(CsClient client, String action, Object... pairs) throws Exception {
        Map<String, Object> data = new LinkedHashMap<String, Object>();
        for (int i = 0; i + 1 < pairs.length; i += 2) {
            data.put(String.valueOf(pairs[i]), pairs[i + 1]);
        }
        return client.request(action, data);
    }

    private static <T> T onEdt(final Callable<T> callable) throws Exception {
        final Object[] result = new Object[1];
        final Throwable[] failure = new Throwable[1];
        SwingUtilities.invokeAndWait(new Runnable() {
            @Override
            public void run() {
                try {
                    result[0] = callable.call();
                } catch (Throwable error) {
                    failure[0] = error;
                }
            }
        });
        if (failure[0] != null) {
            if (failure[0] instanceof Exception) {
                throw (Exception) failure[0];
            }
            throw new RuntimeException(failure[0]);
        }
        @SuppressWarnings("unchecked")
        T typed = (T) result[0];
        return typed;
    }

    private interface Condition {
        boolean test() throws Exception;
    }

    private static void waitFor(String what, long timeoutMs, final Condition condition) throws Exception {
        long deadline = System.nanoTime() + timeoutMs * 1000000L;
        while (System.nanoTime() < deadline) {
            if (condition.test()) {
                return;
            }
            Thread.sleep(60L);
        }
        throw new IllegalStateException("Timed out waiting for " + what);
    }

    private static void render(final Window window, final Path file) throws Exception {
        onEdt(() -> {
            if (!window.isDisplayable()) {
                window.addNotify();
            }
            window.validate();
            java.awt.Container content = ((javax.swing.RootPaneContainer) window).getContentPane();
            content.validate();
            int width = Math.max(1, content.getWidth());
            int height = Math.max(1, content.getHeight());
            BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
            Graphics2D g = image.createGraphics();
            try {
                g.setColor(content.getBackground());
                g.fillRect(0, 0, width, height);
                content.printAll(g);
            } finally {
                g.dispose();
            }
            ImageIO.write(image, "png", file.toFile());
            return null;
        });
        System.out.println("  wrote " + file.getFileName() + " (" + onEdt(() -> {
            // Re-open only for dimensions from the just-painted file.
            return ImageIO.read(file.toFile()).getWidth() + "x" + ImageIO.read(file.toFile()).getHeight();
        }) + ")");
    }
}
