package myqq.cs.server;

import myqq.cs.shared.ChatMessage;
import myqq.cs.shared.NetInfo;
import myqq.cs.shared.Protocol;
import myqq.cs.shared.UserInfo;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTabbedPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.border.EmptyBorder;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.TableColumnModel;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.sql.SQLException;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/**
 * Server administration window: start/stop the TCP service, inspect online
 * users, browse persisted chat records and read server logs.
 */
@SuppressWarnings("serial")
public final class ServerFrame extends JFrame {
    private static final long serialVersionUID = 1L;
    private static final Color PRIMARY = new Color(0x2563EB);
    private static final Color PRIMARY_DARK = new Color(0x1D4ED8);
    private static final Color INK = new Color(0x0F172A);
    private static final Color MUTED = new Color(0x64748B);
    private static final Color BORDER = new Color(0xE2E8F0);
    private static final Color OK_COLOR = new Color(0x15803D);
    private static final Color WARN_COLOR = new Color(0xB45309);
    private static final DateTimeFormatter LOG_CLOCK = DateTimeFormatter.ofPattern("HH:mm:ss");

    private final Database database;
    private final ServerMain.Options options;
    private volatile transient ChatServer server;
    private final JTextField portField;
    private final JButton startButton = new JButton("启动服务");
    private final JButton stopButton = new JButton("停止服务");
    private final JButton refreshButton = new JButton("刷新数据");
    private final JLabel statusBadge = new JLabel("● 已停止");
    private final JLabel addressHint = new JLabel(" ");
    private final DefaultTableModel onlineModel;
    private final DefaultTableModel messageModel;
    private final JTable onlineTable;
    private final JTable messageTable;
    private final JTextArea logArea = new JTextArea(6, 100);
    private final List<ChatMessage> recentMessages = new ArrayList<ChatMessage>();
    private final Timer refreshTimer;

    public ServerFrame(Database database, ServerMain.Options options) {
        super("MyQQ 服务端 · 局域网聊天");
        this.database = database;
        this.options = options;
        this.portField = new JTextField(String.valueOf(options.port), 6);
        this.onlineModel = new DefaultTableModel(
                new Object[]{"QQ 号", "昵称", "状态", "IP 地址", "性别", "年龄"}, 0) {
            private static final long serialVersionUID = 1L;

            @Override
            public boolean isCellEditable(int row, int column) {
                return false;
            }
        };
        this.messageModel = new DefaultTableModel(
                new Object[]{"消息 Id", "时间", "发送者", "接收者", "内容"}, 0) {
            private static final long serialVersionUID = 1L;

            @Override
            public boolean isCellEditable(int row, int column) {
                return false;
            }
        };
        this.onlineTable = new JTable(onlineModel);
        this.messageTable = new JTable(messageModel);
        this.refreshTimer = new Timer(250, new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent e) {
                refreshData();
            }
        });
        this.refreshTimer.setRepeats(false);

        setDefaultCloseOperation(JFrame.DO_NOTHING_ON_CLOSE);
        setMinimumSize(new Dimension(980, 680));
        setSize(1160, 790);
        setLocationRelativeTo(null);
        buildUi();
        wireEvents();
        wireServerListener();
        setRunningUi(false);
        updateAddressHint();
        refreshData();
    }

    private void buildUi() {
        JPanel root = new JPanel(new BorderLayout(0, 12));
        root.setBackground(new Color(0xF3F6FB));
        root.setBorder(new EmptyBorder(16, 18, 16, 18));
        setContentPane(root);

        JPanel header = new JPanel(new BorderLayout());
        header.setOpaque(false);
        header.setBorder(new EmptyBorder(0, 4, 0, 4));
        JLabel title = new JLabel("MyQQ · C/S 服务端");
        title.setFont(new Font("Microsoft YaHei UI", Font.BOLD, 25));
        title.setForeground(INK);
        JLabel subtitle = new JLabel("Swing 服务端 + SQLite · 客户端只走 TCP，不直接连接数据库");
        subtitle.setFont(new Font("Microsoft YaHei UI", Font.PLAIN, 13));
        subtitle.setForeground(MUTED);
        JPanel titleBox = new JPanel();
        titleBox.setOpaque(false);
        titleBox.setLayout(new BoxLayout(titleBox, BoxLayout.Y_AXIS));
        titleBox.add(title);
        titleBox.add(Box.createVerticalStrut(3));
        titleBox.add(subtitle);
        header.add(titleBox, BorderLayout.WEST);
        statusBadge.setOpaque(true);
        statusBadge.setFont(new Font("Microsoft YaHei UI", Font.BOLD, 14));
        statusBadge.setBorder(new EmptyBorder(6, 14, 6, 14));
        header.add(statusBadge, BorderLayout.EAST);

        JPanel top = new JPanel();
        top.setOpaque(false);
        top.setLayout(new BoxLayout(top, BoxLayout.Y_AXIS));
        top.add(header);
        top.add(Box.createVerticalStrut(10));
        top.add(buildControlCard());
        root.add(top, BorderLayout.NORTH);
        root.add(buildTabs(), BorderLayout.CENTER);
        root.add(buildLogCard(), BorderLayout.SOUTH);
    }

    private JPanel buildControlCard() {
        JPanel card = card(new BorderLayout(8, 8));
        JPanel controls = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        controls.setOpaque(false);
        JLabel bindLabel = new JLabel("绑定地址  " + options.bind);
        bindLabel.setForeground(new Color(0x334155));
        controls.add(bindLabel);
        controls.add(Box.createHorizontalStrut(8));
        JLabel portLabel = new JLabel("TCP 端口");
        portLabel.setForeground(new Color(0x334155));
        controls.add(portLabel);
        portField.setFont(new Font("Microsoft YaHei UI", Font.PLAIN, 14));
        portField.setToolTipText("默认 19091；客户端必须填写相同端口");
        controls.add(portField);
        controls.add(Box.createHorizontalStrut(4));
        stylePrimary(startButton);
        styleSecondary(stopButton);
        styleSmall(refreshButton);
        controls.add(startButton);
        controls.add(stopButton);
        controls.add(refreshButton);
        card.add(controls, BorderLayout.NORTH);
        addressHint.setFont(new Font("Microsoft YaHei UI", Font.PLAIN, 13));
        addressHint.setForeground(PRIMARY_DARK);
        card.add(addressHint, BorderLayout.SOUTH);
        return card;
    }

    private JTabbedPane buildTabs() {
        JTabbedPane tabs = new JTabbedPane();
        tabs.setFont(new Font("Microsoft YaHei UI", Font.BOLD, 14));
        tabs.addTab("在线用户", buildOnlinePanel());
        tabs.addTab("聊天记录", buildMessagePanel());
        return tabs;
    }

    private JPanel buildOnlinePanel() {
        JPanel panel = new JPanel(new BorderLayout(0, 6));
        panel.setOpaque(false);
        JLabel hint = new JLabel("当前在线 / 忙碌的账号。登录、退出或异常断开时，服务端会自动维护 UserState 与 UserIp。");
        hint.setForeground(MUTED);
        hint.setBorder(new EmptyBorder(6, 6, 2, 6));
        panel.add(hint, BorderLayout.NORTH);
        styleTable(onlineTable);
        setColumnWidths(onlineTable, 110, 170, 80, 180, 70, 70);
        TableColumnModel columns = onlineTable.getColumnModel();
        columns.getColumn(2).setCellRenderer(new StateCellRenderer());
        DefaultTableCellRenderer center = new DefaultTableCellRenderer();
        center.setHorizontalAlignment(SwingConstants.CENTER);
        columns.getColumn(0).setCellRenderer(center);
        columns.getColumn(4).setCellRenderer(center);
        columns.getColumn(5).setCellRenderer(center);
        panel.add(scroll(onlineTable), BorderLayout.CENTER);
        return panel;
    }

    private JPanel buildMessagePanel() {
        JPanel panel = new JPanel(new BorderLayout(0, 6));
        panel.setOpaque(false);
        JLabel hint = new JLabel("最近 " + Protocol.RECENT_LOG_ROWS
                + " 条聊天记录（新消息在前）。双击任意一行查看全文；完整记录保存在 SQLite 的 Messages 表。");
        hint.setForeground(MUTED);
        hint.setBorder(new EmptyBorder(6, 6, 2, 6));
        panel.add(hint, BorderLayout.NORTH);
        styleTable(messageTable);
        setColumnWidths(messageTable, 76, 190, 165, 165, 480);
        DefaultTableCellRenderer center = new DefaultTableCellRenderer();
        center.setHorizontalAlignment(SwingConstants.CENTER);
        messageTable.getColumnModel().getColumn(0).setCellRenderer(center);
        panel.add(scroll(messageTable), BorderLayout.CENTER);
        return panel;
    }

    private JPanel buildLogCard() {
        JPanel card = card(new BorderLayout(0, 6));
        JLabel title = new JLabel("服务端日志");
        title.setFont(new Font("Microsoft YaHei UI", Font.BOLD, 14));
        title.setForeground(INK);
        card.add(title, BorderLayout.NORTH);
        logArea.setEditable(false);
        logArea.setFont(new Font("Microsoft YaHei UI", Font.PLAIN, 12));
        logArea.setForeground(new Color(0x334155));
        logArea.setBackground(new Color(0xF8FAFC));
        logArea.setBorder(new EmptyBorder(6, 8, 6, 8));
        JScrollPane logScroll = scroll(logArea);
        logScroll.setPreferredSize(new Dimension(900, 120));
        card.add(logScroll, BorderLayout.CENTER);
        return card;
    }

    private void wireEvents() {
        startButton.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent e) {
                startServer();
            }
        });
        stopButton.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent e) {
                stopServer();
            }
        });
        refreshButton.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent e) {
                refreshData();
            }
        });
        portField.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent e) {
                updateAddressHint();
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
                updateAddressHint();
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
                updateAddressHint();
            }
        });
        messageTable.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() == 2 && messageTable.getSelectedRow() >= 0) {
                    int row = messageTable.convertRowIndexToModel(messageTable.getSelectedRow());
                    if (row >= 0 && row < recentMessages.size()) {
                        showMessage(recentMessages.get(row));
                    }
                }
            }
        });
        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                refreshTimer.stop();
                stopServer();
                database.close();
                dispose();
                System.exit(0);
            }
        });
    }

    private void wireServerListener() {
        // The actual listener is installed on every new ChatServer in startServer().
    }

    private ChatServer.Listener newServerListener() {
        return new ChatServer.Listener() {
            @Override
            public void onLog(final String message) {
                SwingUtilities.invokeLater(new Runnable() {
                    @Override
                    public void run() {
                        appendLog(message);
                    }
                });
            }

            @Override
            public void onStateChanged(final boolean running) {
                SwingUtilities.invokeLater(new Runnable() {
                    @Override
                    public void run() {
                        setRunningUi(running);
                        scheduleRefresh();
                    }
                });
            }

            @Override
            public void onDataChanged() {
                SwingUtilities.invokeLater(new Runnable() {
                    @Override
                    public void run() {
                        scheduleRefresh();
                    }
                });
            }
        };
    }

    private void startServer() {
        if (server != null && server.isRunning()) {
            return;
        }
        final int port;
        try {
            port = Integer.parseInt(portField.getText().trim());
            if (port < 1 || port > 65535) {
                throw new NumberFormatException();
            }
        } catch (NumberFormatException e) {
            showError("端口必须是 1～65535 的整数。");
            return;
        }
        ChatServer candidate = new ChatServer(database, newServerListener());
        try {
            candidate.start(options.bind, port);
            server = candidate;
            setRunningUi(true);
            updateAddressHint();
            scheduleRefresh();
        } catch (Exception e) {
            JOptionPane.showMessageDialog(this, "服务启动失败：\n" + rootMessage(e),
                    "MyQQ 服务端", JOptionPane.WARNING_MESSAGE);
            appendLog("启动失败：" + rootMessage(e));
        }
    }

    private void stopServer() {
        ChatServer current = server;
        server = null;
        if (current != null) {
            current.stop();
        }
        setRunningUi(false);
        scheduleRefresh();
    }

    private void setRunningUi(boolean running) {
        portField.setEnabled(!running);
        startButton.setEnabled(!running);
        stopButton.setEnabled(running);
        if (running) {
            statusBadge.setText("● 正在监听");
            statusBadge.setBackground(new Color(0xDCFCE7));
            statusBadge.setForeground(OK_COLOR);
        } else {
            statusBadge.setText("● 已停止");
            statusBadge.setBackground(new Color(0xE2E8F0));
            statusBadge.setForeground(new Color(0x475569));
        }
    }

    private void updateAddressHint() {
        String portText;
        try {
            int port = Integer.parseInt(portField.getText().trim());
            portText = (port >= 1 && port <= 65535) ? String.valueOf(port) : "（端口未填好）";
        } catch (NumberFormatException e) {
            portText = "（端口未填好）";
        }
        if ("0.0.0.0".equals(options.bind)) {
            List<String> all = NetInfo.localIPv4Addresses();
            List<String> lan = new ArrayList<String>();
            for (String address : all) {
                if (!"127.0.0.1".equals(address)) {
                    lan.add(address);
                }
            }
            String ipText;
            if (lan.isEmpty()) {
                ipText = "仅检测到回环地址，请先让电脑连接路由器、热点或网线";
            } else {
                StringBuilder builder = new StringBuilder();
                for (int i = 0; i < lan.size() && i < 4; i++) {
                    if (i > 0) {
                        builder.append(" / ");
                    }
                    builder.append(lan.get(i));
                }
                ipText = builder.toString();
            }
            addressHint.setText("客户端填写服务器 IP：" + ipText + "　·　端口：" + portText
                    + "　（同一台电脑测试可填 127.0.0.1）");
        } else {
            addressHint.setText("当前只绑定 " + options.bind + "，客户端需连接该地址，端口：" + portText);
        }
        addressHint.setToolTipText("监听地址由启动参数 --bind 控制；默认 0.0.0.0 表示监听所有 IPv4 网卡。");
    }

    private void scheduleRefresh() {
        if (refreshTimer.isRunning()) {
            refreshTimer.restart();
        } else {
            refreshTimer.start();
        }
    }

    private void refreshData() {
        try {
            List<UserInfo> online = database.listOnlineUsers();
            onlineModel.setRowCount(0);
            for (UserInfo user : online) {
                onlineModel.addRow(new Object[]{user.getId(), user.getNickname(), user.getDisplayState(),
                        user.getUserIp() == null ? "" : user.getUserIp(), user.getSex(), user.getAge()});
            }
            List<ChatMessage> messages = database.listRecentMessages(Protocol.RECENT_LOG_ROWS);
            recentMessages.clear();
            recentMessages.addAll(messages);
            messageModel.setRowCount(0);
            for (ChatMessage message : messages) {
                String preview = message.getMessage().replace("\r", " ").replace("\n", " ");
                if (preview.length() > 140) {
                    preview = preview.substring(0, 140) + "…";
                }
                messageModel.addRow(new Object[]{message.getId(), message.getMessageTime(),
                        message.getFromName() + "（" + message.getFromUserId() + "）",
                        message.getToName() + "（" + message.getToUserId() + "）", preview});
            }
        } catch (SQLException e) {
            appendLog("刷新数据失败：" + e.getMessage());
        }
    }

    private void showMessage(ChatMessage message) {
        JPanel panel = new JPanel(new BorderLayout(0, 8));
        JLabel meta = new JLabel("时间：" + message.getMessageTime() + "　　"
                + message.getFromName() + "（" + message.getFromUserId() + "） → "
                + message.getToName() + "（" + message.getToUserId() + "）");
        meta.setForeground(MUTED);
        panel.add(meta, BorderLayout.NORTH);
        JTextArea text = new JTextArea(message.getMessage());
        text.setEditable(false);
        text.setLineWrap(true);
        text.setWrapStyleWord(true);
        text.setFont(new Font("Microsoft YaHei UI", Font.PLAIN, 15));
        text.setForeground(INK);
        text.setBackground(Color.WHITE);
        text.setBorder(new EmptyBorder(10, 10, 10, 10));
        text.setCaretPosition(0);
        JScrollPane scroll = new JScrollPane(text);
        scroll.setPreferredSize(new Dimension(580, 280));
        scroll.setBorder(BorderFactory.createLineBorder(BORDER, 1, true));
        panel.add(scroll, BorderLayout.CENTER);
        JOptionPane.showMessageDialog(this, panel, "消息全文 · Id " + message.getId(),
                JOptionPane.PLAIN_MESSAGE);
    }

    private void appendLog(String message) {
        logArea.append("[" + LocalTime.now().format(LOG_CLOCK) + "] " + message + "\n");
        logArea.setCaretPosition(logArea.getDocument().getLength());
    }

    private void showError(String message) {
        JOptionPane.showMessageDialog(this, message, "MyQQ 服务端", JOptionPane.WARNING_MESSAGE);
    }

    private static String rootMessage(Throwable error) {
        Throwable current = error;
        while (current.getCause() != null && current.getCause() != current) {
            current = current.getCause();
        }
        String message = current.getMessage();
        return message == null || message.trim().length() == 0
                ? current.getClass().getSimpleName() : message;
    }

    private static JPanel card(java.awt.LayoutManager layout) {
        JPanel panel = new JPanel(layout);
        panel.setBackground(Color.WHITE);
        panel.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(BORDER, 1, true),
                new EmptyBorder(12, 14, 12, 14)));
        return panel;
    }

    private static JScrollPane scroll(Component component) {
        JScrollPane pane = new JScrollPane(component);
        pane.setBorder(BorderFactory.createLineBorder(BORDER, 1, true));
        pane.getViewport().setBackground(Color.WHITE);
        return pane;
    }

    private static void styleTable(JTable table) {
        table.setRowHeight(30);
        table.setShowGrid(false);
        table.setIntercellSpacing(new Dimension(0, 0));
        table.setFillsViewportHeight(true);
        table.setFont(new Font("Microsoft YaHei UI", Font.PLAIN, 13));
        table.getTableHeader().setFont(new Font("Microsoft YaHei UI", Font.BOLD, 13));
        table.getTableHeader().setReorderingAllowed(false);
        table.setSelectionBackground(new Color(0xDBEAFE));
        table.setSelectionForeground(INK);
    }

    private static void setColumnWidths(JTable table, int... widths) {
        TableColumnModel columns = table.getColumnModel();
        for (int i = 0; i < widths.length && i < columns.getColumnCount(); i++) {
            columns.getColumn(i).setPreferredWidth(widths[i]);
        }
    }

    private static void stylePrimary(JButton button) {
        button.setBackground(PRIMARY);
        button.setForeground(Color.WHITE);
        button.setFont(new Font("Microsoft YaHei UI", Font.BOLD, 13));
        button.setFocusPainted(false);
        button.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        button.putClientProperty("JButton.buttonType", "roundRect");
        button.setBorder(new EmptyBorder(7, 18, 7, 18));
    }

    private static void styleSecondary(JButton button) {
        button.setBackground(new Color(0xF1F5F9));
        button.setForeground(INK);
        button.setFont(new Font("Microsoft YaHei UI", Font.PLAIN, 13));
        button.setFocusPainted(false);
        button.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        button.putClientProperty("JButton.buttonType", "roundRect");
        button.setBorder(new EmptyBorder(7, 14, 7, 14));
    }

    private static void styleSmall(JButton button) {
        button.setBackground(new Color(0xF1F5F9));
        button.setForeground(INK);
        button.setFont(new Font("Microsoft YaHei UI", Font.PLAIN, 12));
        button.setFocusPainted(false);
        button.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        button.putClientProperty("JButton.buttonType", "roundRect");
        button.setBorder(new EmptyBorder(7, 12, 7, 12));
    }

    private static final class StateCellRenderer extends DefaultTableCellRenderer {
        private static final long serialVersionUID = 1L;

        @Override
        public Component getTableCellRendererComponent(JTable table, Object value, boolean isSelected,
                                                       boolean hasFocus, int row, int column) {
            Component component = super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, column);
            setHorizontalAlignment(SwingConstants.CENTER);
            String text = value == null ? "" : value.toString();
            if (!isSelected) {
                if ("在线".equals(text)) {
                    component.setForeground(OK_COLOR);
                } else if ("忙碌".equals(text)) {
                    component.setForeground(WARN_COLOR);
                } else {
                    component.setForeground(MUTED);
                }
            }
            setFont(getFont().deriveFont(Font.BOLD));
            return component;
        }
    }
}
