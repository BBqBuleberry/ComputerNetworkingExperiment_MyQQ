package myqq.cs.client;

import myqq.cs.shared.Protocol;

import javax.swing.SwingUtilities;

/** Entry point for the C/S Swing client. */
public final class ClientMain {
    private ClientMain() {
    }

    public static void main(String[] args) {
        if (args.length > 0 && ("--help".equals(args[0]) || "-h".equals(args[0]))) {
            System.out.println("MyQQ C/S 客户端（Swing）");
            System.out.println("启动: java -jar myqq-client.jar");
            System.out.println("在登录窗口填写服务端 IP（默认 127.0.0.1）与端口（默认 " + Protocol.DEFAULT_PORT + "）。");
            System.out.println("也可以直接运行: java -jar myqq-client.jar <服务端IP> <端口>");
            return;
        }
        final String host = args.length >= 1 && args[0].trim().length() > 0 ? args[0].trim() : null;
        int port = Protocol.DEFAULT_PORT;
        if (args.length >= 2) {
            try {
                int parsed = Integer.parseInt(args[1].trim());
                if (parsed >= 1 && parsed <= 65535) {
                    port = parsed;
                }
            } catch (NumberFormatException ignored) {
                // Fall back to default port; the login window can still be edited.
            }
        }
        UiKit.setupLookAndFeel();
        final String initialHost = host;
        final int initialPort = port;
        SwingUtilities.invokeLater(new Runnable() {
            @Override
            public void run() {
                new LoginFrame(initialHost, initialPort, -1L).setVisible(true);
            }
        });
    }
}
