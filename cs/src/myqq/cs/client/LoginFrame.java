package myqq.cs.client;

import myqq.cs.shared.Meta;
import myqq.cs.shared.Protocol;
import myqq.cs.shared.UserInfo;
import myqq.cs.shared.Values;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.border.EmptyBorder;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GradientPaint;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.RenderingHints;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.util.LinkedHashMap;
import java.util.Map;

/** Login window and gateway to registration and the main friend-list window. */
@SuppressWarnings("serial")
public final class LoginFrame extends JFrame {
    private final JTextField hostField = new JTextField(15);
    private final JTextField portField = new JTextField(5);
    private final JTextField qqField = new JTextField(15);
    private final JPasswordField passwordField = new JPasswordField(15);
    private final JComboBox<String> stateCombo = new JComboBox<String>(new String[]{"在线", "忙碌"});
    private final JButton loginButton = UiKit.primaryButton("登 录");
    private final JButton registerLink = UiKit.linkButton("立即注册");
    private final JTextArea messageArea = new JTextArea(2, 30);
    private boolean busy;

    public LoginFrame() {
        this(null, -1, -1L);
    }

    public LoginFrame(String host, int port, long qq) {
        super("MyQQ · 登录");
        boolean returning = host != null;
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setResizable(false);
        setSize(530, 700);
        setLocationRelativeTo(null);
        buildUi();
        wireEvents();

        String initialHost = returning ? host : ClientPrefs.get("host", "127.0.0.1");
        int initialPort = returning ? port : ClientPrefs.getInt("port", Protocol.DEFAULT_PORT);
        if (initialPort < 1 || initialPort > 65535) {
            initialPort = Protocol.DEFAULT_PORT;
        }
        long initialQq = qq;
        if (!returning && initialQq <= 0) {
            try {
                initialQq = Long.parseLong(ClientPrefs.get("lastQq", ""));
            } catch (NumberFormatException ignored) {
                initialQq = -1L;
            }
        }
        hostField.setText(initialHost);
        portField.setText(String.valueOf(initialPort));
        qqField.setText(initialQq > 0 ? String.valueOf(initialQq) : "");
        getRootPane().setDefaultButton(loginButton);
        final boolean focusPassword = initialQq > 0;
        SwingUtilities.invokeLater(new Runnable() {
            @Override
            public void run() {
                if (focusPassword) {
                    passwordField.requestFocusInWindow();
                } else {
                    qqField.requestFocusInWindow();
                }
            }
        });
    }

    private void buildUi() {
        JPanel root = new JPanel(new BorderLayout());
        root.setBackground(UiKit.BACKGROUND);
        setContentPane(root);
        root.add(new HeaderPanel(), BorderLayout.NORTH);

        JPanel body = new JPanel(new GridBagLayout());
        body.setOpaque(false);
        body.setBorder(new EmptyBorder(16, 28, 16, 28));
        GridBagConstraints bodyGbc = new GridBagConstraints();
        bodyGbc.gridx = 0;
        bodyGbc.gridy = 0;
        bodyGbc.weightx = 1.0;
        bodyGbc.weighty = 1.0;
        bodyGbc.fill = GridBagConstraints.NONE;
        bodyGbc.anchor = GridBagConstraints.CENTER;

        JPanel card = UiKit.card(null);
        card.setLayout(new BoxLayout(card, BoxLayout.Y_AXIS));
        card.setPreferredSize(new Dimension(440, 485));
        body.add(card, bodyGbc);
        root.add(body, BorderLayout.CENTER);

        JLabel heading = new JLabel("登录你的账号");
        heading.setFont(UiKit.font(Font.BOLD, 21));
        heading.setForeground(UiKit.INK);
        heading.setAlignmentX(Component.LEFT_ALIGNMENT);
        card.add(heading);
        card.add(Box.createVerticalStrut(3));
        JLabel description = new JLabel("连接到同学或自己运行的 MyQQ 服务端");
        description.setFont(UiKit.font(Font.PLAIN, 13));
        description.setForeground(UiKit.MUTED);
        description.setAlignmentX(Component.LEFT_ALIGNMENT);
        card.add(description);
        card.add(Box.createVerticalStrut(12));

        UiKit.styleField(hostField);
        UiKit.styleField(portField);
        UiKit.styleField(qqField);
        UiKit.styleField(passwordField);
        hostField.setToolTipText("服务端电脑的局域网 IPv4 地址；本机测试填 127.0.0.1");
        portField.setToolTipText("默认 19091，必须与服务端窗口显示的端口一致");
        qqField.setToolTipText("注册时填写的 QQ 号（1000～999999999）");
        passwordField.setToolTipText("注册时设置的密码，长度 6～64");
        stateCombo.setFont(UiKit.font(Font.PLAIN, 14));
        stateCombo.setMaximumSize(new Dimension(Integer.MAX_VALUE, 38));

        JPanel serverRow = new JPanel(new BorderLayout(8, 0));
        serverRow.setOpaque(false);
        serverRow.setAlignmentX(Component.LEFT_ALIGNMENT);
        serverRow.setMaximumSize(new Dimension(Integer.MAX_VALUE, 38));
        serverRow.add(hostField, BorderLayout.CENTER);
        JPanel portBox = new JPanel(new BorderLayout(6, 0));
        portBox.setOpaque(false);
        JLabel portLabel = new JLabel("端口");
        portLabel.setForeground(UiKit.MUTED);
        portLabel.setFont(UiKit.font(Font.PLAIN, 13));
        portBox.add(portLabel, BorderLayout.WEST);
        portField.setPreferredSize(new Dimension(64, 36));
        portBox.add(portField, BorderLayout.CENTER);
        serverRow.add(portBox, BorderLayout.EAST);
        addLabeled(card, "服务端地址", serverRow);
        addStrut(card, 9);
        addLabeled(card, "QQ 号", styledMax(qqField));
        addStrut(card, 9);
        addLabeled(card, "密码", styledMax(passwordField));
        addStrut(card, 9);
        addLabeled(card, "登录状态", stateCombo);
        card.add(Box.createVerticalStrut(5));

        messageArea.setEditable(false);
        messageArea.setOpaque(false);
        messageArea.setFocusable(false);
        messageArea.setLineWrap(true);
        messageArea.setWrapStyleWord(true);
        messageArea.setFont(UiKit.font(Font.PLAIN, 12));
        messageArea.setForeground(UiKit.DANGER);
        messageArea.setBorder(new EmptyBorder(2, 0, 2, 0));
        messageArea.setAlignmentX(Component.LEFT_ALIGNMENT);
        messageArea.setMaximumSize(new Dimension(Integer.MAX_VALUE, 44));
        messageArea.setPreferredSize(new Dimension(360, 34));
        messageArea.setMinimumSize(new Dimension(100, 34));
        card.add(messageArea);
        card.add(Box.createVerticalStrut(3));

        loginButton.setAlignmentX(Component.LEFT_ALIGNMENT);
        loginButton.setMaximumSize(new Dimension(Integer.MAX_VALUE, 42));
        loginButton.setPreferredSize(new Dimension(360, 42));
        card.add(loginButton);
        card.add(Box.createVerticalStrut(9));

        JPanel registerRow = new JPanel(new FlowLayout(FlowLayout.CENTER, 2, 0));
        registerRow.setOpaque(false);
        registerRow.setAlignmentX(Component.LEFT_ALIGNMENT);
        registerRow.setMaximumSize(new Dimension(Integer.MAX_VALUE, 30));
        JLabel noAccount = new JLabel("还没有账号？");
        noAccount.setFont(UiKit.font(Font.PLAIN, 13));
        noAccount.setForeground(UiKit.MUTED);
        registerRow.add(noAccount);
        registerRow.add(registerLink);
        card.add(registerRow);
        card.add(Box.createVerticalGlue());

        JLabel tip = new JLabel("默认端口 19091 · 两台电脑需能互相访问局域网 / 手机热点", SwingConstants.CENTER);
        tip.setFont(UiKit.font(Font.PLAIN, 11));
        tip.setForeground(new Color(0x94A3B8));
        tip.setAlignmentX(Component.LEFT_ALIGNMENT);
        tip.setMaximumSize(new Dimension(Integer.MAX_VALUE, 20));
        card.add(tip);
    }

    private void wireEvents() {
        loginButton.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent e) {
                attemptLogin();
            }
        });
        registerLink.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent e) {
                openRegisterDialog();
            }
        });
    }

    private JTextField styledMax(JTextField field) {
        field.setAlignmentX(Component.LEFT_ALIGNMENT);
        field.setMaximumSize(new Dimension(Integer.MAX_VALUE, 38));
        field.setPreferredSize(new Dimension(360, 38));
        return field;
    }

    private static void addLabeled(JPanel card, String labelText, Component component) {
        JLabel label = new JLabel(labelText);
        label.setFont(UiKit.font(Font.PLAIN, 13));
        label.setForeground(new Color(0x334155));
        label.setAlignmentX(Component.LEFT_ALIGNMENT);
        label.setMaximumSize(new Dimension(Integer.MAX_VALUE, 21));
        card.add(label);
        card.add(Box.createVerticalStrut(4));
        if (component instanceof javax.swing.JComponent) {
            ((javax.swing.JComponent) component).setAlignmentX(Component.LEFT_ALIGNMENT);
        }
        card.add(component);
    }

    private static void addStrut(JPanel panel, int height) {
        panel.add(Box.createVerticalStrut(height));
    }

    private void attemptLogin() {
        if (busy) {
            return;
        }
        final String host = hostField.getText().trim();
        final int port;
        final long qq;
        try {
            port = parsePort(portField.getText());
            qq = Long.parseLong(qqField.getText().trim());
            if (qq < Protocol.MIN_QQ || qq > Protocol.MAX_QQ) {
                throw new NumberFormatException();
            }
        } catch (NumberFormatException e) {
            setMessage("请检查端口（1～65535）和 QQ 号（" + Protocol.MIN_QQ + "～" + Protocol.MAX_QQ + "）。", UiKit.DANGER);
            return;
        }
        if (host.length() == 0) {
            setMessage("请填写服务端地址。", UiKit.DANGER);
            return;
        }
        final String password = new String(passwordField.getPassword());
        if (password.length() == 0) {
            setMessage("请输入密码。", UiKit.DANGER);
            return;
        }
        final int state = stateCombo.getSelectedIndex() + 1;
        setBusy(true);
        setMessage("正在连接服务器，请稍候…", UiKit.MUTED);
        UiKit.async(
                new java.util.concurrent.Callable<LoginResult>() {
                    @Override
                    public LoginResult call() throws Exception {
                        CsClient client = new CsClient(host, port);
                        try {
                            Map<String, Object> data = new LinkedHashMap<String, Object>();
                            data.put("qq", qq);
                            data.put("password", password);
                            data.put("state", state);
                            Map<String, Object> result = client.request(Protocol.LOGIN, data);
                            UserInfo user = UserInfo.fromMap(Values.map(result.get("user")));
                            Meta meta = Meta.fromMap(Values.map(result.get("meta")));
                            return new LoginResult(client, user, meta, host, port);
                        } catch (Exception e) {
                            client.close();
                            throw e;
                        }
                    }
                },
                new java.util.function.Consumer<LoginResult>() {
                    @Override
                    public void accept(LoginResult result) {
                        setBusy(false);
                        if (!isDisplayable()) {
                            result.client.close();
                            return;
                        }
                        ClientPrefs.put("host", host);
                        ClientPrefs.putInt("port", port);
                        ClientPrefs.put("lastQq", String.valueOf(qq));
                        MainFrame main = new MainFrame(result.client, result.user, result.meta, host, port);
                        main.setVisible(true);
                        dispose();
                    }
                },
                new java.util.function.Consumer<Throwable>() {
                    @Override
                    public void accept(Throwable error) {
                        setBusy(false);
                        setMessage(UiKit.userMessage(error), UiKit.DANGER);
                        passwordField.selectAll();
                        passwordField.requestFocusInWindow();
                    }
                });
    }

    private void openRegisterDialog() {
        if (busy) {
            return;
        }
        final int port;
        try {
            port = parsePort(portField.getText());
        } catch (NumberFormatException e) {
            setMessage("注册前请先把服务端端口填写为 1～65535 的整数。", UiKit.DANGER);
            portField.requestFocusInWindow();
            return;
        }
        String host = hostField.getText().trim();
        if (host.length() == 0) {
            setMessage("注册前请先填写服务端地址。", UiKit.DANGER);
            hostField.requestFocusInWindow();
            return;
        }
        RegisterDialog dialog = new RegisterDialog(this, host, port);
        dialog.setVisible(true);
        Long registered = dialog.getRegisteredQq();
        if (registered != null) {
            qqField.setText(String.valueOf(registered));
            passwordField.setText("");
            setMessage("注册成功！请使用新账号和密码登录。", UiKit.SUCCESS);
            passwordField.requestFocusInWindow();
        }
    }

    private void setBusy(boolean busy) {
        this.busy = busy;
        hostField.setEnabled(!busy);
        portField.setEnabled(!busy);
        qqField.setEnabled(!busy);
        passwordField.setEnabled(!busy);
        stateCombo.setEnabled(!busy);
        loginButton.setEnabled(!busy);
        registerLink.setEnabled(!busy);
        loginButton.setText(busy ? "正在登录…" : "登 录");
        setCursor(Cursor.getPredefinedCursor(busy ? Cursor.WAIT_CURSOR : Cursor.DEFAULT_CURSOR));
    }

    private void setMessage(String text, Color color) {
        messageArea.setForeground(color);
        messageArea.setText(text == null ? "" : text);
        messageArea.setCaretPosition(0);
    }

    private static int parsePort(String text) {
        int port = Integer.parseInt(text.trim());
        if (port < 1 || port > 65535) {
            throw new NumberFormatException("port");
        }
        return port;
    }

    private static final class LoginResult {
        private final CsClient client;
        private final UserInfo user;
        private final Meta meta;
        private final String host;
        private final int port;

        private LoginResult(CsClient client, UserInfo user, Meta meta, String host, int port) {
            this.client = client;
            this.user = user;
            this.meta = meta;
            this.host = host;
            this.port = port;
        }
    }

    /** Blue brand header painted without image assets. */
    private static final class HeaderPanel extends JPanel {
        private static final long serialVersionUID = 1L;

        HeaderPanel() {
            super(new BorderLayout());
            setOpaque(false);
            setPreferredSize(new Dimension(530, 152));
            setBorder(new EmptyBorder(22, 30, 18, 30));

            JLabel title = new JLabel("MyQQ");
            title.setFont(new Font(UiKit.FONT_FAMILY, Font.BOLD, 42));
            title.setForeground(Color.WHITE);
            JLabel subtitle = new JLabel("局域网聊天工具 · Java Swing 课程设计");
            subtitle.setFont(UiKit.font(Font.PLAIN, 14));
            subtitle.setForeground(new Color(0xDBEAFE));
            JPanel text = new JPanel();
            text.setOpaque(false);
            text.setLayout(new BoxLayout(text, BoxLayout.Y_AXIS));
            text.add(title);
            text.add(Box.createVerticalStrut(2));
            text.add(subtitle);
            add(text, BorderLayout.WEST);

            JLabel badge = new JLabel("C / S 版", SwingConstants.CENTER);
            badge.setOpaque(true);
            badge.setBackground(new Color(255, 255, 255, 45));
            badge.setForeground(Color.WHITE);
            badge.setFont(UiKit.font(Font.BOLD, 13));
            badge.setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createLineBorder(new Color(255, 255, 255, 85), 1, true),
                    new EmptyBorder(5, 12, 5, 12)));
            JPanel badgeWrap = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
            badgeWrap.setOpaque(false);
            badgeWrap.add(badge);
            add(badgeWrap, BorderLayout.EAST);
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            try {
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g.setPaint(new GradientPaint(0, 0, new Color(0x1D4ED8), getWidth(), getHeight(), new Color(0x0EA5E9)));
                g.fillRect(0, 0, getWidth(), getHeight());
                g.setColor(new Color(255, 255, 255, 18));
                g.fillOval(getWidth() - 190, -95, 270, 270);
                g.setColor(new Color(255, 255, 255, 13));
                g.fillOval(getWidth() - 320, 55, 180, 180);
            } finally {
                g.dispose();
            }
            super.paintComponent(graphics);
        }
    }
}
