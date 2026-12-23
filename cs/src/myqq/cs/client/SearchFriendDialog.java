package myqq.cs.client;

import myqq.cs.shared.Protocol;
import myqq.cs.shared.UserInfo;
import myqq.cs.shared.Values;

import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.border.EmptyBorder;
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
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Search by QQ/nickname, then add a result as a mutual friend. */
@SuppressWarnings("serial")
public final class SearchFriendDialog extends JDialog {
    private final CsClient client;
    private final JTextField keywordField = new JTextField(24);
    private final JButton searchButton = UiKit.primaryButton("查 找");
    private final JButton addButton = UiKit.primaryButton("添加所选为好友");
    private final JButton closeButton = UiKit.secondaryButton("关闭");
    private final JTextArea messageArea = new JTextArea(2, 50);
    private final DefaultTableModel resultModel;
    private final JTable resultTable;
    private final List<UserInfo> results = new ArrayList<UserInfo>();
    private boolean busy;

    public SearchFriendDialog(JFrame owner, CsClient client) {
        super(owner, "MyQQ · 查找 / 添加好友", true);
        this.client = client;
        this.resultModel = new DefaultTableModel(
                new Object[]{"QQ 号", "昵称", "状态", "性别", "年龄"}, 0) {
            private static final long serialVersionUID = 1L;

            @Override
            public boolean isCellEditable(int row, int column) {
                return false;
            }
        };
        this.resultTable = new JTable(resultModel);
        setDefaultCloseOperation(JDialog.DISPOSE_ON_CLOSE);
        setResizable(false);
        setSize(740, 575);
        setLocationRelativeTo(owner);
        buildUi();
        wireEvents();
        updateAddState();
        SwingUtilities.invokeLater(new Runnable() {
            @Override
            public void run() {
                keywordField.requestFocusInWindow();
            }
        });
    }

    private void buildUi() {
        JPanel root = new JPanel(new BorderLayout(0, 10));
        root.setBackground(UiKit.BACKGROUND);
        root.setBorder(new EmptyBorder(16, 22, 16, 22));
        setContentPane(root);

        JPanel top = new JPanel();
        top.setOpaque(false);
        top.setLayout(new BoxLayout(top, BoxLayout.Y_AXIS));
        JLabel title = new JLabel("查找并添加好友");
        title.setFont(UiKit.font(Font.BOLD, 22));
        title.setForeground(UiKit.INK);
        title.setAlignmentX(Component.LEFT_ALIGNMENT);
        JLabel subtitle = new JLabel("按 QQ 号精确查找，或按昵称 / 真实姓名模糊查找。添加后双方立即互为好友，可直接聊天。");
        subtitle.setFont(UiKit.font(Font.PLAIN, 12));
        subtitle.setForeground(UiKit.MUTED);
        subtitle.setAlignmentX(Component.LEFT_ALIGNMENT);
        top.add(title);
        top.add(Box.createVerticalStrut(3));
        top.add(subtitle);
        top.add(Box.createVerticalStrut(10));

        JPanel searchBar = UiKit.card(new BorderLayout(8, 0));
        searchBar.setAlignmentX(Component.LEFT_ALIGNMENT);
        UiKit.styleField(keywordField);
        keywordField.putClientProperty("JTextField.placeholderText", "输入 QQ 号、昵称或真实姓名");
        keywordField.setToolTipText("QQ 号范围 1000～999999999；其他文本按昵称、真实姓名匹配，最多返回 50 条");
        searchBar.add(keywordField, BorderLayout.CENTER);
        searchButton.setPreferredSize(new Dimension(100, 36));
        searchBar.add(searchButton, BorderLayout.EAST);
        searchBar.setMaximumSize(new Dimension(Integer.MAX_VALUE, 62));
        top.add(searchBar);
        root.add(top, BorderLayout.NORTH);

        JPanel resultCard = UiKit.card(new BorderLayout(0, 8));
        JLabel resultTitle = new JLabel("查找结果");
        resultTitle.setFont(UiKit.font(Font.BOLD, 14));
        resultTitle.setForeground(UiKit.INK);
        resultCard.add(resultTitle, BorderLayout.NORTH);
        UiKit.styleTable(resultTable);
        TableColumnModel columns = resultTable.getColumnModel();
        int[] widths = {110, 210, 90, 80, 80};
        for (int i = 0; i < widths.length; i++) {
            columns.getColumn(i).setPreferredWidth(widths[i]);
        }
        columns.getColumn(2).setCellRenderer(new StateRenderer());
        DefaultTableCellRenderer center = new DefaultTableCellRenderer();
        center.setHorizontalAlignment(SwingConstants.CENTER);
        columns.getColumn(0).setCellRenderer(center);
        columns.getColumn(3).setCellRenderer(center);
        columns.getColumn(4).setCellRenderer(center);
        JScrollPane scroll = UiKit.scroll(resultTable);
        scroll.setPreferredSize(new Dimension(650, 255));
        resultCard.add(scroll, BorderLayout.CENTER);
        root.add(resultCard, BorderLayout.CENTER);

        JPanel south = new JPanel();
        south.setOpaque(false);
        south.setLayout(new BoxLayout(south, BoxLayout.Y_AXIS));
        messageArea.setEditable(false);
        messageArea.setOpaque(false);
        messageArea.setFocusable(false);
        messageArea.setLineWrap(true);
        messageArea.setWrapStyleWord(true);
        messageArea.setFont(UiKit.font(Font.PLAIN, 12));
        messageArea.setForeground(UiKit.DANGER);
        messageArea.setBorder(new EmptyBorder(2, 2, 2, 2));
        messageArea.setAlignmentX(Component.LEFT_ALIGNMENT);
        messageArea.setMaximumSize(new Dimension(Integer.MAX_VALUE, 40));
        messageArea.setPreferredSize(new Dimension(650, 34));
        south.add(messageArea);
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        buttons.setOpaque(false);
        buttons.setAlignmentX(Component.LEFT_ALIGNMENT);
        closeButton.setPreferredSize(new Dimension(86, 38));
        addButton.setPreferredSize(new Dimension(158, 38));
        buttons.add(closeButton);
        buttons.add(addButton);
        south.add(buttons);
        root.add(south, BorderLayout.SOUTH);
    }

    private void wireEvents() {
        searchButton.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent e) {
                search();
            }
        });
        keywordField.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent e) {
                search();
            }
        });
        addButton.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent e) {
                addSelected();
            }
        });
        closeButton.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent e) {
                if (!busy) {
                    dispose();
                }
            }
        });
        resultTable.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                updateAddState();
            }
        });
    }

    private void search() {
        if (busy) {
            return;
        }
        final String keyword = keywordField.getText().trim();
        if (keyword.length() == 0) {
            setMessage("请输入要查找的 QQ 号、昵称或真实姓名。", UiKit.DANGER);
            keywordField.requestFocusInWindow();
            return;
        }
        if (keyword.length() > 50) {
            setMessage("查找关键词不能超过 50 个字符。", UiKit.DANGER);
            return;
        }
        setBusy(true);
        setMessage("正在查找…", UiKit.MUTED);
        UiKit.async(
                () -> {
                    Map<String, Object> data = new LinkedHashMap<String, Object>();
                    data.put("keyword", keyword);
                    return client.request(Protocol.SEARCH_USERS, data);
                },
                data -> {
                    setBusy(false);
                    if (!isDisplayable()) {
                        return;
                    }
                    results.clear();
                    for (Map<String, Object> item : Values.mapList(data.get("users"))) {
                        results.add(UserInfo.fromMap(item));
                    }
                    resultModel.setRowCount(0);
                    for (UserInfo user : results) {
                        resultModel.addRow(new Object[]{user.getId(), user.getNickname(), user.getDisplayState(),
                                user.getSex(), user.getAge() == 0 ? "" : String.valueOf(user.getAge())});
                    }
                    if (results.isEmpty()) {
                        setMessage("没有找到匹配的用户。可以换一个 QQ 号或关键词再试。", UiKit.WARNING);
                    } else {
                        setMessage("找到 " + results.size() + " 个用户。选中一行后点击“添加所选为好友”。", UiKit.MUTED);
                    }
                    updateAddState();
                },
                error -> {
                    setBusy(false);
                    if (!isDisplayable()) {
                        return;
                    }
                    setMessage(UiKit.userMessage(error), UiKit.DANGER);
                });
    }

    private void addSelected() {
        if (busy) {
            return;
        }
        final UserInfo target = selectedUser();
        if (target == null) {
            updateAddState();
            return;
        }
        setBusy(true);
        setMessage("正在添加 " + target.getNickname() + "（" + target.getId() + "）为好友…", UiKit.MUTED);
        UiKit.async(
                () -> {
                    Map<String, Object> data = new LinkedHashMap<String, Object>();
                    data.put("targetId", target.getId());
                    return client.request(Protocol.ADD_FRIEND, data);
                },
                data -> {
                    setBusy(false);
                    if (!isDisplayable()) {
                        return;
                    }
                    boolean already = Values.booleanValue(data, "already", false);
                    if (already) {
                        setMessage(target.getNickname() + "（" + target.getId() + "）已经是你的好友。", UiKit.MUTED);
                    } else {
                        setMessage("已添加 " + target.getNickname() + "（" + target.getId()
                                + "）为好友，双方立即互为好友，可直接聊天。", UiKit.SUCCESS);
                    }
                    updateAddState();
                },
                error -> {
                    setBusy(false);
                    if (!isDisplayable()) {
                        return;
                    }
                    setMessage(UiKit.userMessage(error), UiKit.DANGER);
                });
    }

    private UserInfo selectedUser() {
        int row = resultTable.getSelectedRow();
        if (row < 0 || row >= results.size()) {
            return null;
        }
        return results.get(row);
    }

    private void setBusy(boolean busy) {
        this.busy = busy;
        keywordField.setEnabled(!busy);
        searchButton.setEnabled(!busy);
        searchButton.setText(busy ? "请稍候…" : "查 找");
        closeButton.setEnabled(!busy);
        setCursor(Cursor.getPredefinedCursor(busy ? Cursor.WAIT_CURSOR : Cursor.DEFAULT_CURSOR));
        updateAddState();
    }

    private void updateAddState() {
        addButton.setEnabled(!busy && selectedUser() != null);
    }

    private void setMessage(String text, Color color) {
        messageArea.setForeground(color);
        messageArea.setText(text == null ? "" : text);
        messageArea.setCaretPosition(0);
    }

    private static final class StateRenderer extends DefaultTableCellRenderer {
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
