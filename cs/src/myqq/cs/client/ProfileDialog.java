package myqq.cs.client;

import myqq.cs.shared.LookupItem;
import myqq.cs.shared.Meta;
import myqq.cs.shared.Protocol;
import myqq.cs.shared.UserInfo;
import myqq.cs.shared.Values;

import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JSpinner;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.SpinnerNumberModel;
import javax.swing.border.EmptyBorder;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridLayout;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.util.LinkedHashMap;
import java.util.Map;

/** Edits the non-key profile fields; QQ id and password are deliberately not changed here. */
@SuppressWarnings("serial")
public final class ProfileDialog extends JDialog {
    private final CsClient client;
    private final UserInfo original;
    private final Meta meta;
    private final JTextField nicknameField = new JTextField(18);
    private final JComboBox<String> faceCombo = new JComboBox<String>(
            new String[]{"头像 1", "头像 2", "头像 3", "头像 4", "头像 5", "头像 6", "头像 7", "头像 8"});
    private final JComboBox<String> sexCombo = new JComboBox<String>(new String[]{"保密", "男", "女"});
    private final JSpinner ageSpinner = new JSpinner(new SpinnerNumberModel(18, 0, 120, 1));
    private final JTextField realNameField = new JTextField(18);
    private final JComboBox<LookupItem> starCombo = new JComboBox<LookupItem>();
    private final JComboBox<LookupItem> bloodCombo = new JComboBox<LookupItem>();
    private final JLabel previewLabel = new JLabel();
    private final JLabel qqValueLabel = new JLabel();
    private final JButton saveButton = UiKit.primaryButton("保存资料");
    private final JButton cancelButton = UiKit.secondaryButton("取消");
    private final JTextArea messageArea = new JTextArea(2, 36);
    private UserInfo updatedUser;
    private boolean busy;

    public ProfileDialog(JFrame owner, CsClient client, UserInfo user, Meta meta) {
        super(owner, "MyQQ · 编辑个人资料", true);
        this.client = client;
        this.original = user;
        this.meta = meta;
        setDefaultCloseOperation(JDialog.DISPOSE_ON_CLOSE);
        setResizable(false);
        setSize(540, 680);
        setLocationRelativeTo(owner);
        buildUi();
        fillValues();
        wireEvents();
        updatePreview();
        getRootPane().setDefaultButton(saveButton);
    }

    public UserInfo getUpdatedUser() {
        return updatedUser;
    }

    private void buildUi() {
        JPanel root = new JPanel(new BorderLayout(0, 10));
        root.setBackground(UiKit.BACKGROUND);
        root.setBorder(new EmptyBorder(16, 22, 16, 22));
        setContentPane(root);

        JPanel header = new JPanel();
        header.setOpaque(false);
        header.setLayout(new BoxLayout(header, BoxLayout.Y_AXIS));
        JLabel title = new JLabel("编辑个人资料");
        title.setFont(UiKit.font(Font.BOLD, 22));
        title.setForeground(UiKit.INK);
        title.setAlignmentX(Component.LEFT_ALIGNMENT);
        JLabel subtitle = new JLabel("修改后的昵称、头像等资料会同步给在线好友。QQ 号码不可修改。");
        subtitle.setFont(UiKit.font(Font.PLAIN, 12));
        subtitle.setForeground(UiKit.MUTED);
        subtitle.setAlignmentX(Component.LEFT_ALIGNMENT);
        header.add(title);
        header.add(Box.createVerticalStrut(3));
        header.add(subtitle);
        root.add(header, BorderLayout.NORTH);

        JPanel card = UiKit.card(null);
        card.setLayout(new BoxLayout(card, BoxLayout.Y_AXIS));
        root.add(card, BorderLayout.CENTER);

        JPanel previewRow = new JPanel(new BorderLayout(12, 0));
        previewRow.setOpaque(false);
        previewRow.setAlignmentX(Component.LEFT_ALIGNMENT);
        previewRow.setMaximumSize(new Dimension(Integer.MAX_VALUE, 66));
        previewLabel.setPreferredSize(new Dimension(64, 64));
        previewLabel.setMaximumSize(new Dimension(64, 64));
        previewLabel.setHorizontalAlignment(JLabel.CENTER);
        previewRow.add(previewLabel, BorderLayout.WEST);
        JPanel faceBox = new JPanel();
        faceBox.setOpaque(false);
        faceBox.setLayout(new BoxLayout(faceBox, BoxLayout.Y_AXIS));
        JLabel faceLabel = smallLabel("头像样式（数字对应 FaceId 1～8）");
        faceLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
        faceBox.add(faceLabel);
        faceBox.add(Box.createVerticalStrut(4));
        faceCombo.setFont(UiKit.font(Font.PLAIN, 14));
        faceCombo.setMaximumSize(new Dimension(220, 34));
        faceCombo.setAlignmentX(Component.LEFT_ALIGNMENT);
        faceBox.add(faceCombo);
        previewRow.add(faceBox, BorderLayout.CENTER);
        card.add(previewRow);
        card.add(Box.createVerticalStrut(8));

        UiKit.styleField(nicknameField);
        UiKit.styleField(realNameField);
        nicknameField.setToolTipText("1～24 个字符，不能含换行符");
        realNameField.setToolTipText("可选，最多 24 个字符");
        sexCombo.setFont(UiKit.font(Font.PLAIN, 14));
        ageSpinner.setFont(UiKit.font(Font.PLAIN, 14));

        addLabeled(card, "昵称", nicknameField);
        card.add(Box.createVerticalStrut(8));
        JPanel two = new JPanel(new GridLayout(1, 2, 14, 0));
        two.setOpaque(false);
        two.setAlignmentX(Component.LEFT_ALIGNMENT);
        two.setMaximumSize(new Dimension(Integer.MAX_VALUE, 64));
        two.add(verticalField("性别", sexCombo));
        two.add(verticalField("年龄", ageSpinner));
        card.add(two);
        card.add(Box.createVerticalStrut(8));
        addLabeled(card, "真实姓名（可选）", realNameField);
        card.add(Box.createVerticalStrut(8));

        JPanel twoLookup = new JPanel(new GridLayout(1, 2, 14, 0));
        twoLookup.setOpaque(false);
        twoLookup.setAlignmentX(Component.LEFT_ALIGNMENT);
        twoLookup.setMaximumSize(new Dimension(Integer.MAX_VALUE, 64));
        starCombo.setFont(UiKit.font(Font.PLAIN, 14));
        bloodCombo.setFont(UiKit.font(Font.PLAIN, 14));
        twoLookup.add(verticalField("星座", starCombo));
        twoLookup.add(verticalField("血型", bloodCombo));
        card.add(twoLookup);
        card.add(Box.createVerticalStrut(6));

        qqValueLabel.setFont(UiKit.font(Font.PLAIN, 12));
        qqValueLabel.setForeground(UiKit.MUTED);
        qqValueLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
        card.add(qqValueLabel);
        card.add(Box.createVerticalStrut(3));
        messageArea.setEditable(false);
        messageArea.setOpaque(false);
        messageArea.setFocusable(false);
        messageArea.setLineWrap(true);
        messageArea.setWrapStyleWord(true);
        messageArea.setFont(UiKit.font(Font.PLAIN, 12));
        messageArea.setForeground(UiKit.DANGER);
        messageArea.setBorder(new EmptyBorder(2, 0, 2, 0));
        messageArea.setAlignmentX(Component.LEFT_ALIGNMENT);
        messageArea.setMaximumSize(new Dimension(Integer.MAX_VALUE, 42));
        messageArea.setPreferredSize(new Dimension(420, 32));
        card.add(messageArea);
        card.add(Box.createVerticalGlue());

        JPanel footer = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        footer.setOpaque(false);
        cancelButton.setPreferredSize(new Dimension(92, 38));
        saveButton.setPreferredSize(new Dimension(116, 38));
        footer.add(cancelButton);
        footer.add(saveButton);
        root.add(footer, BorderLayout.SOUTH);
    }

    private void fillValues() {
        nicknameField.setText(original.getNickname());
        faceCombo.setSelectedIndex(Math.max(0, Math.min(7, original.getFaceId() - 1)));
        sexCombo.setSelectedItem(original.getSex());
        if (sexCombo.getSelectedIndex() < 0) {
            sexCombo.setSelectedIndex(0);
        }
        ageSpinner.setValue(Integer.valueOf(Math.max(0, Math.min(120, original.getAge()))));
        realNameField.setText(original.getName());
        starCombo.addItem(new LookupItem(0, "未选择"));
        for (LookupItem item : meta.getStars()) {
            starCombo.addItem(item);
        }
        bloodCombo.addItem(new LookupItem(0, "未选择"));
        for (LookupItem item : meta.getBloodTypes()) {
            bloodCombo.addItem(item);
        }
        selectLookup(starCombo, original.getStarId());
        selectLookup(bloodCombo, original.getBloodTypeId());
        qqValueLabel.setText("登录账号（QQ 号）：" + original.getId() + "　·　当前状态：" + original.getDisplayState());
    }

    private static void selectLookup(JComboBox<LookupItem> combo, Integer id) {
        int wanted = id == null ? 0 : id.intValue();
        for (int i = 0; i < combo.getItemCount(); i++) {
            LookupItem item = combo.getItemAt(i);
            if (item.getId() == wanted) {
                combo.setSelectedIndex(i);
                return;
            }
        }
        combo.setSelectedIndex(0);
    }

    private void wireEvents() {
        saveButton.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent e) {
                save();
            }
        });
        cancelButton.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent e) {
                if (!busy) {
                    dispose();
                }
            }
        });
        faceCombo.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent e) {
                updatePreview();
            }
        });
        nicknameField.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent e) {
                updatePreview();
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
                updatePreview();
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
                updatePreview();
            }
        });
    }

    private void updatePreview() {
        String nickname = nicknameField.getText().trim();
        if (nickname.length() == 0) {
            nickname = "?";
        }
        int faceId = faceCombo.getSelectedIndex() + 1;
        previewLabel.setIcon(new AvatarIcon(nickname, faceId, 60));
    }

    private void save() {
        if (busy) {
            return;
        }
        final String nickname = nicknameField.getText().trim();
        if (nickname.length() == 0) {
            setMessage("昵称不能为空。", UiKit.DANGER);
            nicknameField.requestFocusInWindow();
            return;
        }
        if (nickname.codePointCount(0, nickname.length()) > Protocol.MAX_NICKNAME_CHARS) {
            setMessage("昵称不能超过 " + Protocol.MAX_NICKNAME_CHARS + " 个字符。", UiKit.DANGER);
            nicknameField.requestFocusInWindow();
            return;
        }
        final String realName = realNameField.getText().trim();
        if (realName.codePointCount(0, realName.length()) > Protocol.MAX_REAL_NAME_CHARS) {
            setMessage("真实姓名不能超过 " + Protocol.MAX_REAL_NAME_CHARS + " 个字符。", UiKit.DANGER);
            realNameField.requestFocusInWindow();
            return;
        }
        final int faceId = faceCombo.getSelectedIndex() + 1;
        final String sex = (String) sexCombo.getSelectedItem();
        final int age = ((Number) ageSpinner.getValue()).intValue();
        final LookupItem star = (LookupItem) starCombo.getSelectedItem();
        final LookupItem blood = (LookupItem) bloodCombo.getSelectedItem();
        setBusy(true);
        setMessage("正在保存个人资料…", UiKit.MUTED);
        UiKit.async(
                () -> {
                    Map<String, Object> data = new LinkedHashMap<String, Object>();
                    data.put("nickname", nickname);
                    data.put("faceId", faceId);
                    data.put("sex", sex);
                    data.put("age", age);
                    data.put("name", realName);
                    data.put("starId", star == null ? 0 : star.getId());
                    data.put("bloodTypeId", blood == null ? 0 : blood.getId());
                    return client.request(Protocol.UPDATE_PROFILE, data);
                },
                data -> {
                    setBusy(false);
                    UserInfo updated = UserInfo.fromMap(Values.map(data.get("user")));
                    updatedUser = updated;
                    showSuccessAndClose();
                },
                error -> {
                    setBusy(false);
                    if (isDisplayable()) {
                        setMessage(UiKit.userMessage(error), UiKit.DANGER);
                    }
                });
    }

    private void showSuccessAndClose() {
        if (!isDisplayable()) {
            return;
        }
        javax.swing.JOptionPane.showMessageDialog(this, "个人资料已保存，在线好友会自动刷新。",
                "MyQQ", javax.swing.JOptionPane.INFORMATION_MESSAGE);
        dispose();
    }

    private void setBusy(boolean busy) {
        this.busy = busy;
        nicknameField.setEnabled(!busy);
        faceCombo.setEnabled(!busy);
        sexCombo.setEnabled(!busy);
        ageSpinner.setEnabled(!busy);
        realNameField.setEnabled(!busy);
        starCombo.setEnabled(!busy);
        bloodCombo.setEnabled(!busy);
        saveButton.setEnabled(!busy);
        cancelButton.setEnabled(!busy);
        saveButton.setText(busy ? "正在保存…" : "保存资料");
    }

    private void setMessage(String text, Color color) {
        messageArea.setForeground(color);
        messageArea.setText(text == null ? "" : text);
        messageArea.setCaretPosition(0);
    }

    private static JLabel smallLabel(String text) {
        JLabel label = new JLabel(text);
        label.setFont(UiKit.font(Font.PLAIN, 13));
        label.setForeground(new Color(0x334155));
        return label;
    }

    private static JPanel verticalField(String labelText, Component field) {
        JPanel panel = new JPanel();
        panel.setOpaque(false);
        panel.setLayout(new BoxLayout(panel, BoxLayout.Y_AXIS));
        JLabel label = smallLabel(labelText);
        label.setAlignmentX(Component.LEFT_ALIGNMENT);
        panel.add(label);
        panel.add(Box.createVerticalStrut(4));
        field.setMaximumSize(new Dimension(Integer.MAX_VALUE, 34));
        if (field instanceof javax.swing.JComponent) {
            ((javax.swing.JComponent) field).setAlignmentX(Component.LEFT_ALIGNMENT);
        }
        panel.add(field);
        return panel;
    }

    private static void addLabeled(JPanel card, String labelText, Component field) {
        JLabel label = smallLabel(labelText);
        label.setAlignmentX(Component.LEFT_ALIGNMENT);
        label.setMaximumSize(new Dimension(Integer.MAX_VALUE, 21));
        card.add(label);
        card.add(Box.createVerticalStrut(4));
        if (field instanceof javax.swing.JComponent) {
            ((javax.swing.JComponent) field).setMaximumSize(new Dimension(Integer.MAX_VALUE, 36));
            ((javax.swing.JComponent) field).setPreferredSize(new Dimension(420, 36));
            ((javax.swing.JComponent) field).setAlignmentX(Component.LEFT_ALIGNMENT);
        }
        card.add(field);
    }
}
