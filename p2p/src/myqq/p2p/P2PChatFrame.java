package myqq.p2p;

import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JFileChooser;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.JTextPane;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import javax.swing.border.EmptyBorder;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.filechooser.FileNameExtensionFilter;
import javax.swing.text.BadLocationException;
import javax.swing.text.SimpleAttributeSet;
import javax.swing.text.StyleConstants;
import javax.swing.text.StyledDocument;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.awt.event.KeyEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.File;
import java.io.IOException;
import java.net.Inet4Address;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Random;

/**
 * The complete Swing window for the one-to-one P2P version.
 */
public final class P2PChatFrame extends JFrame {
    private static final long serialVersionUID = 1L;
    private static final Color PRIMARY = new Color(0x2563EB);
    private static final Color PRIMARY_DARK = new Color(0x1D4ED8);
    private static final Color INK = new Color(0x0F172A);
    private static final Color MUTED = new Color(0x64748B);
    private static final Color BORDER = new Color(0xE2E8F0);
    private static final Color PEER_COLOR = new Color(0x0F766E);
    private static final Color OK_COLOR = new Color(0x15803D);
    private static final Color WARN_COLOR = new Color(0xB45309);
    private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final DateTimeFormatter FILE_STAMP = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");

    private final transient P2PEngine engine = new P2PEngine();
    private final JTextField nicknameField = new JTextField(10);
    private final JComboBox<String> localIpCombo = new JComboBox<String>();
    private final JTextField peerIpField = new JTextField(14);
    private final JTextField portField = new JTextField("19090", 5);
    private final JComboBox<RoleChoice> roleCombo = new JComboBox<RoleChoice>();
    private final JLabel roleHintLabel = new JLabel(" ");
    private final JLabel stateLabel = new JLabel(" ");
    private final JLabel statusBadge = new JLabel("● 未连接");
    private final JButton startButton = new JButton("开始连接");
    private final JButton stopButton = new JButton("断开 / 停止");
    private final JButton chooseLocalButton = new JButton("自动选本机 IP");
    private final JButton saveButton = new JButton("保存记录");
    private final JTextPane transcript = new JTextPane();
    private final JTextArea inputArea = new JTextArea(3, 40);
    private final JButton sendButton = new JButton("发送");
    private boolean sessionInProgress = false;
    private boolean uiReady = false;

    public P2PChatFrame() {
        super("MyQQ · P2P 直连聊天");
        setDefaultCloseOperation(JFrame.DO_NOTHING_ON_CLOSE);
        setMinimumSize(new Dimension(940, 680));
        setSize(1040, 760);
        setLocationRelativeTo(null);
        buildUi();
        wireEvents();
        loadInitialValues();
        uiReady = true;
        updateRoleHint();
        applyState(P2PEngine.State.IDLE, "填写昵称、本机 IP、对方 IP 和端口后，点击“开始连接”。");
    }

    private void buildUi() {
        JPanel root = new JPanel(new BorderLayout(0, 12));
        root.setBackground(new Color(0xF3F6FB));
        root.setBorder(new EmptyBorder(16, 18, 16, 18));
        setContentPane(root);

        JPanel header = new JPanel(new BorderLayout());
        header.setOpaque(false);
        header.setBorder(new EmptyBorder(0, 4, 0, 4));
        JLabel title = new JLabel("MyQQ · P2P 直连聊天");
        title.setFont(new Font("Microsoft YaHei UI", Font.BOLD, 25));
        title.setForeground(INK);
        JLabel subtitle = new JLabel("两台电脑 · 一条 TCP 长连接 · 不经过中心服务器");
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
        top.add(buildConnectionCard());
        root.add(top, BorderLayout.NORTH);

        root.add(buildTranscriptCard(), BorderLayout.CENTER);
        root.add(buildComposerCard(), BorderLayout.SOUTH);
    }

    private JPanel buildConnectionCard() {
        JPanel card = card(new GridBagLayout());
        GridBagConstraints g = new GridBagConstraints();
        g.insets = new Insets(4, 5, 4, 5);
        g.anchor = GridBagConstraints.WEST;
        g.fill = GridBagConstraints.HORIZONTAL;

        styleField(nicknameField);
        styleField(peerIpField);
        styleField(portField);
        nicknameField.setToolTipText("对方在聊天记录里看到的名字，最多 24 个字符");
        localIpCombo.setToolTipText("选择本机实际连接路由器的 IPv4 地址；有多个网卡时先点“自动选本机 IP”");
        peerIpField.setToolTipText("另一台电脑的本机 IPv4 地址，例如 192.168.1.20");
        portField.setToolTipText("两端必须填写同一个端口，默认 19090");
        roleHintLabel.setFont(new Font("Microsoft YaHei UI", Font.PLAIN, 12));
        roleHintLabel.setForeground(MUTED);

        addLabel(card, g, "昵称", 0, 0);
        add(card, g, nicknameField, 1, 0, 1, 0);
        addLabel(card, g, "本机 IP", 2, 0);
        add(card, g, localIpCombo, 3, 0, 1, 0);
        add(card, g, smallButton(chooseLocalButton), 4, 0, 1, 0);
        addLabel(card, g, "对方 IP", 5, 0);
        add(card, g, peerIpField, 6, 0, 1, 0);
        addLabel(card, g, "端口", 7, 0);
        add(card, g, portField, 8, 0, 1, 0);

        addLabel(card, g, "连接角色", 0, 1);
        g.gridx = 1;
        g.gridy = 1;
        g.gridwidth = 2;
        g.weightx = 0;
        card.add(roleCombo, g);
        g.gridx = 3;
        g.gridwidth = 3;
        g.weightx = 1.0;
        card.add(roleHintLabel, g);
        g.weightx = 0;
        g.gridwidth = 1;
        add(card, g, primaryButton(startButton), 6, 1, 1, 0);
        add(card, g, secondaryButton(stopButton), 7, 1, 2, 0);

        g.gridx = 0;
        g.gridy = 2;
        g.gridwidth = 9;
        g.weightx = 1.0;
        g.insets = new Insets(7, 6, 1, 6);
        stateLabel.setForeground(MUTED);
        stateLabel.setFont(new Font("Microsoft YaHei UI", Font.PLAIN, 12));
        card.add(stateLabel, g);
        return card;
    }

    private JPanel buildTranscriptCard() {
        JPanel card = card(new BorderLayout(0, 8));
        JPanel head = new JPanel(new BorderLayout());
        head.setOpaque(false);
        JLabel label = new JLabel("聊天记录");
        label.setFont(new Font("Microsoft YaHei UI", Font.BOLD, 15));
        label.setForeground(INK);
        head.add(label, BorderLayout.WEST);
        head.add(smallButton(saveButton), BorderLayout.EAST);
        card.add(head, BorderLayout.NORTH);

        transcript.setEditable(false);
        transcript.setFont(new Font("Microsoft YaHei UI", Font.PLAIN, 15));
        transcript.setForeground(INK);
        transcript.setBackground(Color.WHITE);
        transcript.setBorder(null);
        transcript.setMargin(new Insets(4, 6, 4, 6));
        JScrollPane scroll = scroll(transcript);
        scroll.setPreferredSize(new Dimension(800, 330));
        card.add(scroll, BorderLayout.CENTER);
        return card;
    }

    private JPanel buildComposerCard() {
        JPanel card = card(new BorderLayout(10, 0));
        inputArea.setFont(new Font("Microsoft YaHei UI", Font.PLAIN, 15));
        inputArea.setForeground(INK);
        inputArea.setBackground(Color.WHITE);
        inputArea.setLineWrap(true);
        inputArea.setWrapStyleWord(true);
        inputArea.setBorder(new EmptyBorder(8, 8, 8, 8));
        inputArea.setToolTipText("Enter 发送，Shift+Enter 换行，单条最多 2000 个字符");
        JScrollPane scroll = scroll(inputArea);
        scroll.setPreferredSize(new Dimension(760, 90));
        card.add(scroll, BorderLayout.CENTER);

        sendButton.setFont(new Font("Microsoft YaHei UI", Font.BOLD, 15));
        sendButton.setBackground(PRIMARY);
        sendButton.setForeground(Color.WHITE);
        sendButton.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        sendButton.setPreferredSize(new Dimension(104, 88));
        sendButton.setFocusPainted(false);
        sendButton.putClientProperty("JButton.buttonType", "roundRect");
        card.add(sendButton, BorderLayout.EAST);
        return card;
    }

    private void wireEvents() {
        startButton.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent e) {
                startConnection();
            }
        });
        stopButton.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent e) {
                engine.stop();
                appendSystem("已请求停止当前连接…");
            }
        });
        chooseLocalButton.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent e) {
                reloadLocalAddresses();
            }
        });
        sendButton.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent e) {
                sendCurrentText();
            }
        });
        saveButton.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent e) {
                saveTranscript();
            }
        });
        inputArea.getInputMap().put(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0), "myqq-send");
        inputArea.getActionMap().put("myqq-send", new AbstractAction() {
            private static final long serialVersionUID = 1L;

            @Override
            public void actionPerformed(ActionEvent e) {
                sendCurrentText();
            }
        });

        DocumentListener peerListener = new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent e) {
                updateRoleHint();
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
                updateRoleHint();
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
                updateRoleHint();
            }
        };
        peerIpField.getDocument().addDocumentListener(peerListener);
        localIpCombo.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent e) {
                updateRoleHint();
            }
        });
        roleCombo.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent e) {
                updateRoleHint();
            }
        });
        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                engine.stop();
                dispose();
            }
        });

        engine.setListener(new P2PEngine.Listener() {
            @Override
            public void onStateChanged(final P2PEngine.State state, final String message) {
                SwingUtilities.invokeLater(new Runnable() {
                    @Override
                    public void run() {
                        handleEngineState(state, message);
                    }
                });
            }

            @Override
            public void onConnected(final String peerName, final P2PEngine.Role actualRole) {
                SwingUtilities.invokeLater(new Runnable() {
                    @Override
                    public void run() {
                        setTitle("MyQQ P2P - 与 " + peerName + " 聊天中");
                        appendSystem("已与 " + peerName + " 建立直连（本机 "
                                + (actualRole == P2PEngine.Role.LISTEN ? "监听" : "主动连接") + "）。现在可以互发消息。");
                        inputArea.requestFocusInWindow();
                    }
                });
            }

            @Override
            public void onMessage(final P2PEngine.Message message) {
                SwingUtilities.invokeLater(new Runnable() {
                    @Override
                    public void run() {
                        appendEntry(message.getFrom(), message.getTime(), message.getText(), PEER_COLOR);
                    }
                });
            }

            @Override
            public void onError(final String message) {
                SwingUtilities.invokeLater(new Runnable() {
                    @Override
                    public void run() {
                        JOptionPane.showMessageDialog(P2PChatFrame.this, message, "P2P 连接提示",
                                JOptionPane.WARNING_MESSAGE);
                    }
                });
            }
        });
    }

    private void loadInitialValues() {
        roleCombo.addItem(new RoleChoice("自动判断（比较 IP）", P2PEngine.Role.AUTO));
        roleCombo.addItem(new RoleChoice("本机监听", P2PEngine.Role.LISTEN));
        roleCombo.addItem(new RoleChoice("主动连接", P2PEngine.Role.CONNECT));
        roleCombo.setSelectedIndex(0);
        nicknameField.setText("同学" + (100 + new Random().nextInt(900)));
        reloadLocalAddresses();
        localIpCombo.setSelectedItem(NetworkUtil.recommendedLocalAddress(""));
    }

    private void reloadLocalAddresses() {
        Object previous = localIpCombo.getSelectedItem();
        List<String> addresses = NetworkUtil.localIPv4Addresses();
        localIpCombo.removeAllItems();
        for (String address : addresses) {
            localIpCombo.addItem(address);
        }
        String peerText = peerIpField.getText().trim();
        String recommended = peerText.length() == 0 ? (previous == null ? null : String.valueOf(previous))
                : NetworkUtil.recommendedLocalAddress(peerText);
        if (recommended != null && !addresses.contains(recommended)) {
            localIpCombo.addItem(recommended);
        }
        if (recommended != null) {
            localIpCombo.setSelectedItem(recommended);
        }
        updateRoleHint();
    }

    private void updateRoleHint() {
        if (!uiReady) {
            return;
        }
        try {
            Inet4Address local = NetworkUtil.parseIPv4(selectedLocalIp());
            Inet4Address peer = NetworkUtil.parseIPv4(peerIpField.getText());
            RoleChoice choice = (RoleChoice) roleCombo.getSelectedItem();
            P2PEngine.Role role = choice == null ? P2PEngine.Role.AUTO : choice.role;
            if (role == P2PEngine.Role.AUTO) {
                int compare = NetworkUtil.compareIPv4(local, peer);
                if (compare == 0) {
                    setHint("本机 IP 与对方 IP 相同：请手动选择监听方和连接方。", WARN_COLOR);
                } else {
                    setHint("自动判定：本机 IP 较" + (compare < 0 ? "小 → 本机监听" : "大 → 本机主动连接")
                            + "（" + local.getHostAddress() + (compare < 0 ? " < " : " > ") + peer.getHostAddress() + "）",
                            PRIMARY_DARK);
                }
            } else if (role == P2PEngine.Role.LISTEN) {
                setHint("手动角色：本机监听，等待对方主动连接。", MUTED);
            } else {
                setHint("手动角色：本机主动连接，连接失败会每秒自动重试。", MUTED);
            }
        } catch (RuntimeException e) {
            setHint("请填写有效的 IPv4：本机与对方地址。", MUTED);
        }
    }

    private void setHint(String text, Color color) {
        roleHintLabel.setText(text);
        roleHintLabel.setForeground(color);
        roleHintLabel.setToolTipText(text);
    }

    private void startConnection() {
        P2PEngine.Config config;
        try {
            int port = Integer.parseInt(portField.getText().trim());
            RoleChoice choice = (RoleChoice) roleCombo.getSelectedItem();
            P2PEngine.Role role = choice == null ? P2PEngine.Role.AUTO : choice.role;
            config = new P2PEngine.Config(selectedLocalIp(), peerIpField.getText().trim(), port,
                    nicknameField.getText(), role);
            P2PEngine.resolveRole(config);
        } catch (NumberFormatException e) {
            showError("端口必须是 1～65535 的整数。");
            return;
        } catch (IllegalArgumentException e) {
            showError(e.getMessage());
            return;
        }
        try {
            sessionInProgress = true;
            appendSystem("开始新的连接：" + config.getLocalIp().getHostAddress() + " → "
                    + config.getPeerIp().getHostAddress() + ":" + config.getPort());
            engine.start(config);
            setTitle("MyQQ P2P - 等待建立连接…");
            setFormEnabled(false);
            startButton.setEnabled(false);
            stopButton.setEnabled(true);
        } catch (IllegalStateException e) {
            sessionInProgress = false;
            showError(e.getMessage());
        }
    }

    private void handleEngineState(P2PEngine.State state, String message) {
        boolean wasInProgress = sessionInProgress;
        applyState(state, message);
        if (state == P2PEngine.State.IDLE && wasInProgress) {
            sessionInProgress = false;
            appendSystem(message);
            setTitle("MyQQ · P2P 直连聊天");
        }
    }

    private void applyState(P2PEngine.State state, String message) {
        stateLabel.setText(message == null ? " " : message);
        boolean idle = state == P2PEngine.State.IDLE;
        boolean connected = state == P2PEngine.State.CONNECTED;
        setFormEnabled(idle);
        startButton.setEnabled(idle);
        stopButton.setEnabled(!idle);
        inputArea.setEnabled(connected);
        sendButton.setEnabled(connected);
        if (idle) {
            statusBadge.setText("● 未连接");
            statusBadge.setBackground(new Color(0xE2E8F0));
            statusBadge.setForeground(new Color(0x475569));
        } else if (state == P2PEngine.State.WAITING) {
            statusBadge.setText("● 等待连接");
            statusBadge.setBackground(new Color(0xFEF3C7));
            statusBadge.setForeground(WARN_COLOR);
        } else if (state == P2PEngine.State.CONNECTING) {
            statusBadge.setText("● 正在连接");
            statusBadge.setBackground(new Color(0xDBEAFE));
            statusBadge.setForeground(PRIMARY_DARK);
        } else {
            statusBadge.setText("● 已连接");
            statusBadge.setBackground(new Color(0xDCFCE7));
            statusBadge.setForeground(OK_COLOR);
        }
    }

    private void setFormEnabled(boolean enabled) {
        nicknameField.setEnabled(enabled);
        localIpCombo.setEnabled(enabled);
        peerIpField.setEnabled(enabled);
        portField.setEnabled(enabled);
        roleCombo.setEnabled(enabled);
        chooseLocalButton.setEnabled(enabled);
    }

    private void sendCurrentText() {
        String text = inputArea.getText();
        if (text == null || text.trim().length() == 0) {
            inputArea.requestFocusInWindow();
            return;
        }
        if (text.length() > P2PEngine.MAX_MESSAGE_CHARS) {
            showError("单条消息不能超过 " + P2PEngine.MAX_MESSAGE_CHARS + " 个字符，当前 " + text.length() + " 个。");
            return;
        }
        boolean sent;
        try {
            sent = engine.send(text);
        } catch (IllegalArgumentException e) {
            showError(e.getMessage());
            return;
        }
        if (sent) {
            appendEntry("我", LocalDateTime.now().format(CLOCK), text, PRIMARY);
            inputArea.setText("");
            inputArea.requestFocusInWindow();
        } else {
            appendSystem("发送失败：当前没有可用的连接。");
            showError("当前未连接，消息没有发出。请等待对方连接，或重新开始连接。");
        }
    }

    private String selectedLocalIp() {
        Object item = localIpCombo.getSelectedItem();
        return item == null ? "" : String.valueOf(item);
    }

    private void appendEntry(String speaker, String time, String text, Color speakerColor) {
        StyledDocument doc = transcript.getStyledDocument();
        try {
            SimpleAttributeSet nameStyle = new SimpleAttributeSet();
            StyleConstants.setForeground(nameStyle, speakerColor);
            StyleConstants.setBold(nameStyle, true);
            StyleConstants.setFontFamily(nameStyle, "Microsoft YaHei UI");
            StyleConstants.setFontSize(nameStyle, 14);
            doc.insertString(doc.getLength(), speaker, nameStyle);

            SimpleAttributeSet timeStyle = new SimpleAttributeSet();
            StyleConstants.setForeground(timeStyle, new Color(0x94A3B8));
            StyleConstants.setFontFamily(timeStyle, "Microsoft YaHei UI");
            StyleConstants.setFontSize(timeStyle, 12);
            doc.insertString(doc.getLength(), "  " + (time == null ? "" : time) + "\n", timeStyle);

            SimpleAttributeSet bodyStyle = new SimpleAttributeSet();
            StyleConstants.setForeground(bodyStyle, INK);
            StyleConstants.setFontFamily(bodyStyle, "Microsoft YaHei UI");
            StyleConstants.setFontSize(bodyStyle, 15);
            StyleConstants.setLineSpacing(bodyStyle, 0.12f);
            doc.insertString(doc.getLength(), text + "\n\n", bodyStyle);
            transcript.setCaretPosition(doc.getLength());
        } catch (BadLocationException ignored) {
            // Document is local and append-only, so this should not occur.
        }
    }

    private void appendSystem(String text) {
        StyledDocument doc = transcript.getStyledDocument();
        try {
            SimpleAttributeSet style = new SimpleAttributeSet();
            StyleConstants.setForeground(style, MUTED);
            StyleConstants.setItalic(style, true);
            StyleConstants.setFontFamily(style, "Microsoft YaHei UI");
            StyleConstants.setFontSize(style, 12);
            doc.insertString(doc.getLength(), "· " + text + "\n\n", style);
            transcript.setCaretPosition(doc.getLength());
        } catch (BadLocationException ignored) {
            // Ignore local append failure.
        }
    }

    private void saveTranscript() {
        JFileChooser chooser = new JFileChooser();
        chooser.setDialogTitle("保存当前聊天记录");
        chooser.setFileFilter(new FileNameExtensionFilter("文本文件 (*.txt)", "txt"));
        chooser.setSelectedFile(new File("myqq-p2p-" + LocalDateTime.now().format(FILE_STAMP) + ".txt"));
        if (chooser.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) {
            return;
        }
        File selected = chooser.getSelectedFile();
        if (!selected.getName().toLowerCase().endsWith(".txt")) {
            selected = new File(selected.getParentFile(), selected.getName() + ".txt");
        }
        if (selected.exists()) {
            int answer = JOptionPane.showConfirmDialog(this, "文件已存在，是否覆盖？\n" + selected.getAbsolutePath(),
                    "确认覆盖", JOptionPane.YES_NO_OPTION, JOptionPane.QUESTION_MESSAGE);
            if (answer != JOptionPane.YES_OPTION) {
                return;
            }
        }
        try {
            File parent = selected.getAbsoluteFile().getParentFile();
            if (parent != null && !parent.exists() && !parent.mkdirs()) {
                throw new IOException("无法创建目录 " + parent);
            }
            Files.write(selected.toPath(), transcript.getText().getBytes(StandardCharsets.UTF_8));
            JOptionPane.showMessageDialog(this, "已保存到：\n" + selected.getAbsolutePath(),
                    "保存成功", JOptionPane.INFORMATION_MESSAGE);
        } catch (IOException e) {
            showError("保存失败：" + e.getMessage());
        }
    }

    private void showError(String message) {
        JOptionPane.showMessageDialog(this, message, "MyQQ 提示", JOptionPane.WARNING_MESSAGE);
    }

    private static JPanel card(java.awt.LayoutManager layout) {
        JPanel panel = new JPanel(layout);
        panel.setBackground(Color.WHITE);
        panel.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(BORDER, 1, true),
                new EmptyBorder(12, 14, 12, 14)));
        return panel;
    }

    private static void addLabel(JPanel panel, GridBagConstraints g, String text, int x, int y) {
        g.gridx = x;
        g.gridy = y;
        g.gridwidth = 1;
        g.weightx = 0;
        JLabel label = new JLabel(text);
        label.setForeground(new Color(0x334155));
        panel.add(label, g);
    }

    private static void add(JPanel panel, GridBagConstraints g, Component c, int x, int y, int width, double weight) {
        g.gridx = x;
        g.gridy = y;
        g.gridwidth = width;
        g.weightx = weight;
        panel.add(c, g);
    }

    private static void styleField(JTextField field) {
        field.setFont(new Font("Microsoft YaHei UI", Font.PLAIN, 14));
    }

    private static JButton primaryButton(JButton button) {
        button.setBackground(PRIMARY);
        button.setForeground(Color.WHITE);
        button.setFont(new Font("Microsoft YaHei UI", Font.BOLD, 13));
        button.setFocusPainted(false);
        button.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        button.putClientProperty("JButton.buttonType", "roundRect");
        button.setBorder(new EmptyBorder(7, 18, 7, 18));
        return button;
    }

    private static JButton secondaryButton(JButton button) {
        button.setBackground(new Color(0xF1F5F9));
        button.setForeground(INK);
        button.setFont(new Font("Microsoft YaHei UI", Font.PLAIN, 13));
        button.setFocusPainted(false);
        button.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        button.putClientProperty("JButton.buttonType", "roundRect");
        button.setBorder(new EmptyBorder(7, 14, 7, 14));
        return button;
    }

    private static JButton smallButton(JButton button) {
        button.setBackground(new Color(0xF1F5F9));
        button.setForeground(INK);
        button.setFont(new Font("Microsoft YaHei UI", Font.PLAIN, 12));
        button.setFocusPainted(false);
        button.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        button.putClientProperty("JButton.buttonType", "roundRect");
        button.setBorder(new EmptyBorder(5, 10, 5, 10));
        return button;
    }

    private static JScrollPane scroll(JComponent component) {
        JScrollPane pane = new JScrollPane(component);
        pane.setBorder(BorderFactory.createLineBorder(BORDER, 1, true));
        pane.getViewport().setBackground(Color.WHITE);
        pane.setOpaque(false);
        return pane;
    }

    private static final class RoleChoice {
        private final String label;
        private final P2PEngine.Role role;

        private RoleChoice(String label, P2PEngine.Role role) {
            this.label = label;
            this.role = role;
        }

        @Override
        public String toString() {
            return label;
        }
    }
}
