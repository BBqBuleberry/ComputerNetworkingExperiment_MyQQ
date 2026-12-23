package myqq.cs.client;

import myqq.cs.shared.ChatMessage;
import myqq.cs.shared.Meta;
import myqq.cs.shared.Protocol;
import myqq.cs.shared.UserInfo;
import myqq.cs.shared.Values;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.border.EmptyBorder;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.TableColumnModel;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridLayout;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

/** Main window: own profile, friend list, add/search, chat entry, logout. */
@SuppressWarnings("serial")
public final class MainFrame extends JFrame {
    private final CsClient client;
    private UserInfo me;
    private final Meta meta;
    private final String host;
    private final int port;

    private final JLabel avatarLabel = new JLabel();
    private final JLabel nameLabel = new JLabel(" ");
    private final JLabel qqLabel = new JLabel(" ");
    private final JLabel stateLabel = new JLabel(" ");
    private final JLabel realNameValue = new JLabel(" ");
    private final JLabel sexValue = new JLabel(" ");
    private final JLabel ageValue = new JLabel(" ");
    private final JLabel starValue = new JLabel(" ");
    private final JLabel bloodValue = new JLabel(" ");
    private final JLabel countLabel = new JLabel("共 0 位好友");
    private final JButton editButton = UiKit.secondaryButton("编辑资料");
    private final JButton logoutButton = UiKit.secondaryButton("退出登录");
    private final JButton searchButton = UiKit.primaryButton("查找 / 添加好友");
    private final JButton refreshButton = UiKit.smallButton("刷新");
    private final JButton chatButton = UiKit.primaryButton("开始聊天");
    private final DefaultTableModel friendModel;
    private final JTable friendTable;
    private final Map<Long, UserInfo> friends = new LinkedHashMap<Long, UserInfo>();
    private final Map<Long, ChatFrame> chatFrames = new LinkedHashMap<Long, ChatFrame>();
    private final Timer friendsRefreshTimer;
    private final AtomicBoolean ending = new AtomicBoolean(false);
    private boolean friendsLoading;
    private boolean friendsRefreshPending;
    private volatile boolean loggingOut;
    private volatile boolean exiting;

    public MainFrame(CsClient client, UserInfo me, Meta meta, String host, int port) {
        super("MyQQ · " + me.getNickname());
        this.client = client;
        this.me = me;
        this.meta = meta;
        this.host = host;
        this.port = port;
        this.friendModel = new DefaultTableModel(
                new Object[]{"QQ 号", "昵称", "状态", "性别", "年龄", "IP 地址"}, 0) {
            private static final long serialVersionUID = 1L;

            @Override
            public boolean isCellEditable(int row, int column) {
                return false;
            }
        };
        this.friendTable = new JTable(friendModel);
        this.friendsRefreshTimer = new Timer(180, new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent e) {
                loadFriends(false);
            }
        });
        this.friendsRefreshTimer.setRepeats(false);
        setDefaultCloseOperation(JFrame.DO_NOTHING_ON_CLOSE);
        setMinimumSize(new Dimension(960, 620));
        setSize(1100, 710);
        setLocationRelativeTo(null);
        buildUi();
        wireEvents();
        installClientListener();
        updateProfileUi();
        SwingUtilities.invokeLater(new Runnable() {
            @Override
            public void run() {
                loadFriends(false);
            }
        });
    }

    private void buildUi() {
        JPanel root = new JPanel(new BorderLayout(0, 12));
        root.setBackground(UiKit.BACKGROUND);
        root.setBorder(new EmptyBorder(16, 18, 16, 18));
        setContentPane(root);

        JPanel header = new JPanel(new BorderLayout());
        header.setOpaque(false);
        header.setBorder(new EmptyBorder(0, 4, 0, 4));
        JLabel title = new JLabel("MyQQ");
        title.setFont(new Font(UiKit.FONT_FAMILY, Font.BOLD, 30));
        title.setForeground(UiKit.INK);
        JLabel subtitle = new JLabel("好友列表 · 即时聊天 · 服务端统一保存记录");
        subtitle.setFont(UiKit.font(Font.PLAIN, 13));
        subtitle.setForeground(UiKit.MUTED);
        JPanel titleBox = new JPanel();
        titleBox.setOpaque(false);
        titleBox.setLayout(new BoxLayout(titleBox, BoxLayout.Y_AXIS));
        titleBox.add(title);
        titleBox.add(Box.createVerticalStrut(2));
        titleBox.add(subtitle);
        header.add(titleBox, BorderLayout.WEST);

        JPanel headerButtons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 10));
        headerButtons.setOpaque(false);
        editButton.setPreferredSize(new Dimension(102, 36));
        logoutButton.setPreferredSize(new Dimension(102, 36));
        headerButtons.add(editButton);
        headerButtons.add(logoutButton);
        header.add(headerButtons, BorderLayout.EAST);
        root.add(header, BorderLayout.NORTH);

        JPanel center = new JPanel(new BorderLayout(12, 0));
        center.setOpaque(false);
        center.add(buildProfileCard(), BorderLayout.WEST);
        center.add(buildFriendsCard(), BorderLayout.CENTER);
        root.add(center, BorderLayout.CENTER);
    }

    private JPanel buildProfileCard() {
        JPanel card = UiKit.card(null);
        card.setLayout(new BoxLayout(card, BoxLayout.Y_AXIS));
        card.setPreferredSize(new Dimension(272, 500));
        card.setMinimumSize(new Dimension(250, 400));

        avatarLabel.setAlignmentX(Component.CENTER_ALIGNMENT);
        avatarLabel.setHorizontalAlignment(SwingConstants.CENTER);
        avatarLabel.setMaximumSize(new Dimension(92, 92));
        card.add(Box.createVerticalStrut(4));
        card.add(avatarLabel);
        card.add(Box.createVerticalStrut(10));

        nameLabel.setFont(UiKit.font(Font.BOLD, 22));
        nameLabel.setForeground(UiKit.INK);
        nameLabel.setAlignmentX(Component.CENTER_ALIGNMENT);
        nameLabel.setMaximumSize(new Dimension(Integer.MAX_VALUE, 34));
        nameLabel.setHorizontalAlignment(SwingConstants.CENTER);
        card.add(nameLabel);
        qqLabel.setFont(UiKit.font(Font.PLAIN, 13));
        qqLabel.setForeground(UiKit.MUTED);
        qqLabel.setAlignmentX(Component.CENTER_ALIGNMENT);
        qqLabel.setMaximumSize(new Dimension(Integer.MAX_VALUE, 22));
        qqLabel.setHorizontalAlignment(SwingConstants.CENTER);
        card.add(qqLabel);
        card.add(Box.createVerticalStrut(4));
        stateLabel.setFont(UiKit.font(Font.BOLD, 13));
        stateLabel.setAlignmentX(Component.CENTER_ALIGNMENT);
        stateLabel.setMaximumSize(new Dimension(Integer.MAX_VALUE, 24));
        stateLabel.setHorizontalAlignment(SwingConstants.CENTER);
        card.add(stateLabel);
        card.add(Box.createVerticalStrut(14));

        JPanel info = new JPanel(new GridLayout(0, 2, 8, 10));
        info.setOpaque(false);
        info.setAlignmentX(Component.CENTER_ALIGNMENT);
        info.setMaximumSize(new Dimension(Integer.MAX_VALUE, 180));
        addInfoRow(info, "真实姓名", realNameValue);
        addInfoRow(info, "性别", sexValue);
        addInfoRow(info, "年龄", ageValue);
        addInfoRow(info, "星座", starValue);
        addInfoRow(info, "血型", bloodValue);
        card.add(info);
        card.add(Box.createVerticalGlue());

        JPanel tip = new JPanel(new BorderLayout());
        tip.setOpaque(true);
        tip.setBackground(new Color(0xEFF6FF));
        tip.setBorder(new EmptyBorder(9, 11, 9, 11));
        tip.setAlignmentX(Component.CENTER_ALIGNMENT);
        tip.setMaximumSize(new Dimension(Integer.MAX_VALUE, 92));
        JLabel tipText = new JLabel("<html><b>演示顺序</b><br>1. 查找 / 添加好友　2. 双击好友聊天<br>3. 服务端“聊天记录”查看入库结果</html>");
        tipText.setFont(UiKit.font(Font.PLAIN, 12));
        tipText.setForeground(new Color(0x1E40AF));
        tip.add(tipText, BorderLayout.CENTER);
        card.add(tip);
        return card;
    }

    private static void addInfoRow(JPanel grid, String label, JLabel valueLabel) {
        JLabel key = new JLabel(label);
        key.setFont(UiKit.font(Font.PLAIN, 13));
        key.setForeground(UiKit.MUTED);
        valueLabel.setFont(UiKit.font(Font.PLAIN, 13));
        valueLabel.setForeground(UiKit.INK);
        grid.add(key);
        grid.add(valueLabel);
    }

    private JPanel buildFriendsCard() {
        JPanel card = UiKit.card(new BorderLayout(0, 9));

        JPanel top = new JPanel(new BorderLayout());
        top.setOpaque(false);
        JPanel titleGroup = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        titleGroup.setOpaque(false);
        JLabel title = new JLabel("好友列表");
        title.setFont(UiKit.font(Font.BOLD, 18));
        title.setForeground(UiKit.INK);
        countLabel.setFont(UiKit.font(Font.PLAIN, 12));
        countLabel.setForeground(UiKit.MUTED);
        titleGroup.add(title);
        titleGroup.add(countLabel);
        top.add(titleGroup, BorderLayout.WEST);

        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        buttons.setOpaque(false);
        searchButton.setPreferredSize(new Dimension(158, 36));
        refreshButton.setPreferredSize(new Dimension(70, 36));
        buttons.add(searchButton);
        buttons.add(refreshButton);
        top.add(buttons, BorderLayout.EAST);
        card.add(top, BorderLayout.NORTH);

        UiKit.styleTable(friendTable);
        TableColumnModel columns = friendTable.getColumnModel();
        int[] widths = {105, 175, 80, 65, 60, 145};
        for (int i = 0; i < widths.length; i++) {
            columns.getColumn(i).setPreferredWidth(widths[i]);
        }
        columns.getColumn(2).setCellRenderer(new FriendStateRenderer());
        DefaultTableCellRenderer center = new DefaultTableCellRenderer();
        center.setHorizontalAlignment(SwingConstants.CENTER);
        columns.getColumn(0).setCellRenderer(center);
        columns.getColumn(3).setCellRenderer(center);
        columns.getColumn(4).setCellRenderer(center);
        JScrollPane scroll = UiKit.scroll(friendTable);
        card.add(scroll, BorderLayout.CENTER);

        JPanel bottom = new JPanel(new BorderLayout());
        bottom.setOpaque(false);
        JLabel hint = new JLabel("双击好友，或选中后点击“开始聊天”。消息与聊天记录由服务端保存。");
        hint.setFont(UiKit.font(Font.PLAIN, 12));
        hint.setForeground(UiKit.MUTED);
        bottom.add(hint, BorderLayout.CENTER);
        chatButton.setPreferredSize(new Dimension(115, 36));
        chatButton.setEnabled(false);
        bottom.add(chatButton, BorderLayout.EAST);
        card.add(bottom, BorderLayout.SOUTH);
        return card;
    }

    private void wireEvents() {
        editButton.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent e) {
                openProfileEditor();
            }
        });
        logoutButton.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent e) {
                requestLogout();
            }
        });
        searchButton.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent e) {
                if (ending.get()) {
                    return;
                }
                SearchFriendDialog dialog = new SearchFriendDialog(MainFrame.this, client);
                dialog.setVisible(true);
                loadFriends(false);
            }
        });
        refreshButton.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent e) {
                loadFriends(true);
            }
        });
        chatButton.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent e) {
                Long id = selectedFriendId();
                if (id != null) {
                    openChat(id);
                }
            }
        });
        friendTable.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting() && !ending.get()) {
                chatButton.setEnabled(selectedFriendId() != null);
            }
        });
        friendTable.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() == 2 && !ending.get()) {
                    int row = friendTable.getSelectedRow();
                    if (row >= 0) {
                        Object id = friendModel.getValueAt(row, 0);
                        if (id instanceof Number) {
                            openChat(((Number) id).longValue());
                        }
                    }
                }
            }
        });
        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                requestExit();
            }
        });
    }

    private void installClientListener() {
        client.setListener(new CsClient.Listener() {
            @Override
            public void onEvent(String event, Map<String, Object> data) {
                if (Protocol.EVENT_CHAT.equals(event)) {
                    final ChatMessage message = ChatMessage.fromMap(data);
                    SwingUtilities.invokeLater(new Runnable() {
                        @Override
                        public void run() {
                            onIncomingChat(message);
                        }
                    });
                } else if (Protocol.EVENT_FRIENDS_CHANGED.equals(event)) {
                    SwingUtilities.invokeLater(new Runnable() {
                        @Override
                        public void run() {
                            scheduleFriendsRefresh();
                        }
                    });
                } else if (Protocol.EVENT_KICKED.equals(event)) {
                    loggingOut = true;
                    final String reason = Values.string(data, "message", "账号在其他设备登录，当前连接已下线。");
                    SwingUtilities.invokeLater(new Runnable() {
                        @Override
                        public void run() {
                            finishToLogin(reason);
                        }
                    });
                }
            }

            @Override
            public void onDisconnected(final String reason) {
                if (exiting) {
                    return;
                }
                final boolean expected = loggingOut;
                SwingUtilities.invokeLater(new Runnable() {
                    @Override
                    public void run() {
                        finishToLogin(expected ? null : reason);
                    }
                });
            }
        });
    }

    private void openProfileEditor() {
        if (ending.get()) {
            return;
        }
        ProfileDialog dialog = new ProfileDialog(this, client, me, meta);
        dialog.setVisible(true);
        UserInfo updated = dialog.getUpdatedUser();
        if (updated != null) {
            me = updated;
            updateProfileUi();
        }
    }

    private void updateProfileUi() {
        avatarLabel.setIcon(new AvatarIcon(me.getNickname(), me.getFaceId(), 86));
        nameLabel.setText(me.getNickname());
        qqLabel.setText("QQ  " + me.getId());
        stateLabel.setText("●  " + me.getDisplayState());
        if (me.getUserState() == 1) {
            stateLabel.setForeground(UiKit.SUCCESS);
        } else if (me.getUserState() == 2) {
            stateLabel.setForeground(UiKit.WARNING);
        } else {
            stateLabel.setForeground(UiKit.MUTED);
        }
        realNameValue.setText(me.getName().length() == 0 ? "未填写" : me.getName());
        sexValue.setText(me.getSex());
        ageValue.setText(me.getAge() == 0 ? "未填写" : String.valueOf(me.getAge()));
        starValue.setText(me.getStarName().length() == 0 ? "未选择" : me.getStarName());
        bloodValue.setText(me.getBloodTypeName().length() == 0 ? "未选择" : me.getBloodTypeName());
        setTitle("MyQQ · " + me.getNickname() + "（" + me.getId() + "）");
    }

    private void loadFriends(final boolean showFailureDialog) {
        if (ending.get()) {
            return;
        }
        if (friendsLoading) {
            friendsRefreshPending = true;
            return;
        }
        friendsLoading = true;
        UiKit.async(
                () -> client.request(Protocol.GET_FRIENDS),
                data -> {
                    friendsLoading = false;
                    if (ending.get()) {
                        return;
                    }
                    List<UserInfo> loaded = new ArrayList<UserInfo>();
                    for (Map<String, Object> item : Values.mapList(data.get("friends"))) {
                        loaded.add(UserInfo.fromMap(item));
                    }
                    applyFriends(loaded);
                    if (friendsRefreshPending) {
                        friendsRefreshPending = false;
                        loadFriends(false);
                    }
                },
                error -> {
                    friendsLoading = false;
                    friendsRefreshPending = false;
                    if (!ending.get() && showFailureDialog) {
                        UiKit.showError(this, "刷新好友失败", error);
                    }
                });
    }

    private void applyFriends(List<UserInfo> loaded) {
        Long selectedId = selectedFriendId();
        friends.clear();
        friendModel.setRowCount(0);
        for (UserInfo friend : loaded) {
            friends.put(friend.getId(), friend);
            friendModel.addRow(new Object[]{friend.getId(), friend.getNickname(), friend.getDisplayState(),
                    friend.getSex(), friend.getAge() == 0 ? "" : String.valueOf(friend.getAge()),
                    friend.getUserIp() == null ? "" : friend.getUserIp()});
        }
        countLabel.setText("共 " + loaded.size() + " 位好友");
        for (int row = 0; row < friendModel.getRowCount(); row++) {
            Object id = friendModel.getValueAt(row, 0);
            if (selectedId != null && id instanceof Number && ((Number) id).longValue() == selectedId.longValue()) {
                friendTable.setRowSelectionInterval(row, row);
                break;
            }
        }
        chatButton.setEnabled(selectedFriendId() != null && !ending.get());
        for (Map.Entry<Long, ChatFrame> entry : chatFrames.entrySet()) {
            UserInfo latest = friends.get(entry.getKey());
            if (latest != null) {
                entry.getValue().updateFriend(latest);
            }
        }
    }

    private Long selectedFriendId() {
        int row = friendTable.getSelectedRow();
        if (row < 0 || row >= friendModel.getRowCount()) {
            return null;
        }
        Object id = friendModel.getValueAt(row, 0);
        return id instanceof Number ? Long.valueOf(((Number) id).longValue()) : null;
    }

    private void openChat(long friendId) {
        if (ending.get()) {
            return;
        }
        final UserInfo friend = friends.get(Long.valueOf(friendId));
        if (friend == null) {
            loadFriends(false);
            return;
        }
        ChatFrame frame = ensureChatFrame(friend);
        frame.setVisible(true);
        frame.toFront();
    }

    private ChatFrame ensureChatFrame(final UserInfo friend) {
        ChatFrame frame = chatFrames.get(Long.valueOf(friend.getId()));
        if (frame == null || !frame.isDisplayable()) {
            frame = new ChatFrame(client, me, friend, new Runnable() {
                @Override
                public void run() {
                    chatFrames.remove(Long.valueOf(friend.getId()));
                }
            });
            chatFrames.put(Long.valueOf(friend.getId()), frame);
        }
        return frame;
    }

    private void onIncomingChat(final ChatMessage message) {
        if (ending.get() || exiting) {
            return;
        }
        long friendId = message.getFromUserId() == me.getId() ? message.getToUserId() : message.getFromUserId();
        UserInfo friend = friends.get(Long.valueOf(friendId));
        if (friend == null) {
            // The friend list may be one event behind (e.g. just accepted). Reload and
            // leave the persisted message available when the user opens the chat.
            loadFriends(false);
            return;
        }
        ChatFrame frame = ensureChatFrame(friend);
        frame.receive(message);
        frame.setVisible(true);
        frame.toFront();
        try {
            java.awt.Toolkit.getDefaultToolkit().beep();
        } catch (RuntimeException ignored) {
            // Sound is optional.
        }
    }

    private void scheduleFriendsRefresh() {
        if (ending.get() || exiting) {
            return;
        }
        if (friendsRefreshTimer.isRunning()) {
            friendsRefreshTimer.restart();
        } else {
            friendsRefreshTimer.start();
        }
    }

    private void requestLogout() {
        if (ending.get() || exiting) {
            return;
        }
        loggingOut = true;
        setActionsEnabled(false);
        UiKit.async(
                () -> {
                    try {
                        if (!client.isClosed()) {
                            client.request(Protocol.LOGOUT);
                        }
                    } catch (Exception ignored) {
                        // Local window must still return to the login screen.
                    } finally {
                        client.close();
                    }
                    return null;
                },
                ignored -> finishToLogin(null),
                error -> finishToLogin(null));
    }

    private void requestExit() {
        if (exiting) {
            return;
        }
        int choice = JOptionPane.showConfirmDialog(this, "确定退出 MyQQ 吗？", "退出确认",
                JOptionPane.YES_NO_OPTION, JOptionPane.QUESTION_MESSAGE);
        if (choice != JOptionPane.YES_OPTION) {
            return;
        }
        exiting = true;
        loggingOut = true;
        setActionsEnabled(false);
        UiKit.async(
                () -> {
                    try {
                        if (!client.isClosed()) {
                            client.request(Protocol.LOGOUT);
                        }
                    } catch (Exception ignored) {
                        // Exit even if the network has already failed.
                    } finally {
                        client.close();
                    }
                    return null;
                },
                ignored -> exitApplication(),
                error -> exitApplication());
    }

    private void exitApplication() {
        friendsRefreshTimer.stop();
        for (ChatFrame frame : new ArrayList<ChatFrame>(chatFrames.values())) {
            frame.dispose();
        }
        chatFrames.clear();
        client.close();
        dispose();
        System.exit(0);
    }

    /** Must be called on the EDT. Idempotent; closes chats and shows a fresh login window. */
    private void finishToLogin(String reason) {
        if (exiting || !ending.compareAndSet(false, true)) {
            return;
        }
        loggingOut = true;
        friendsRefreshTimer.stop();
        for (ChatFrame frame : new ArrayList<ChatFrame>(chatFrames.values())) {
            frame.dispose();
        }
        chatFrames.clear();
        client.close();
        dispose();
        LoginFrame login = new LoginFrame(host, port, me.getId());
        login.setVisible(true);
        if (reason != null && reason.trim().length() > 0) {
            final String finalReason = reason;
            SwingUtilities.invokeLater(new Runnable() {
                @Override
                public void run() {
                    JOptionPane.showMessageDialog(login, finalReason, "登录状态已结束",
                            JOptionPane.WARNING_MESSAGE);
                }
            });
        }
    }

    private void setActionsEnabled(boolean enabled) {
        editButton.setEnabled(enabled);
        logoutButton.setEnabled(enabled);
        searchButton.setEnabled(enabled);
        refreshButton.setEnabled(enabled);
        chatButton.setEnabled(enabled && selectedFriendId() != null);
    }

    private static final class FriendStateRenderer extends DefaultTableCellRenderer {
        private static final long serialVersionUID = 1L;

        @Override
        public Component getTableCellRendererComponent(JTable table, Object value, boolean isSelected,
                                                       boolean hasFocus, int row, int column) {
            Component component = super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, column);
            setHorizontalAlignment(SwingConstants.CENTER);
            String text = value == null ? "" : value.toString();
            if (!isSelected) {
                if ("在线".equals(text)) {
                    component.setForeground(UiKit.SUCCESS);
                } else if ("忙碌".equals(text)) {
                    component.setForeground(UiKit.WARNING);
                } else {
                    component.setForeground(UiKit.MUTED);
                }
            }
            setFont(getFont().deriveFont(Font.BOLD));
            return component;
        }
    }
}
