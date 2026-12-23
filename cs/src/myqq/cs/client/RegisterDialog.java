package myqq.cs.client;

import myqq.cs.shared.Protocol;
import myqq.cs.shared.UserInfo;
import myqq.cs.shared.Values;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JSpinner;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.SpinnerNumberModel;
import javax.swing.SwingUtilities;
import javax.swing.border.EmptyBorder;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.function.Consumer;

/** Registration dialog. New accounts start offline; extra profile fields can be edited after login. */
@SuppressWarnings("serial")
public final class RegisterDialog extends JDialog {
    private final String host;
    private final int port;
    private final JTextField qqField = new JTextField(15);
    private final JTextField nicknameField = new JTextField(15);
    private final JPasswordField passwordField = new JPasswordField(15);
    private final JPasswordField confirmField = new JPasswordField(15);
    private final JComboBox<String> sexCombo = new JComboBox<String>(new String[]{"保密", "男", "女"});
    private final JSpinner ageSpinner = new JSpinner(new SpinnerNumberModel(18, 0, 120, 1));
    private final JButton registerButton = UiKit.primaryButton("创建账号");
    private final JButton cancelButton = UiKit.secondaryButton("取消");
    private final JTextArea messageArea = new JTextArea(2, 30);
    private boolean busy;
    private Long registeredQq;

    public RegisterDialog(JFrame owner, String host, int port) {
        super(owner, "MyQQ · 注册账号", true);
        this.host = host;
        this.port = port;
        setDefaultCloseOperation(JDialog.DISPOSE_ON_CLOSE);
        setResizable(false);
        setSize(500, 720);
        setLocationRelativeTo(owner);
        buildUi();
        wireEvents();
        getRootPane().setDefaultButton(registerButton);
        SwingUtilities.invokeLater(new Runnable() {
            @Override
            public void run() {
                qqField.requestFocusInWindow();
            }
        });
    }

    public Long getRegisteredQq() {
        return registeredQq;
    }

    private void buildUi() {
        JPanel root = new JPanel(new BorderLayout(0, 10));
        root.setBackground(UiKit.BACKGROUND);
        root.setBorder(new EmptyBorder(16, 22, 16, 22));
        setContentPane(root);

        JPanel header = new JPanel(new BorderLayout());
        header.setOpaque(false);
        JLabel title = new JLabel("创建 MyQQ 账号");
        title.setFont(UiKit.font(Font.BOLD, 23));
        title.setForeground(UiKit.INK);
        JLabel subtitle = new JLabel("注册到服务端 " + host + ":" + port + "　·　注册后返回登录");
        subtitle.setFont(UiKit.font(Font.PLAIN, 12));
        subtitle.setForeground(UiKit.MUTED);
        JPanel titleBox = new JPanel();
        titleBox.setOpaque(false);
        titleBox.setLayout(new BoxLayout(titleBox, BoxLayout.Y_AXIS));
        titleBox.add(title);
        titleBox.add(Box.createVerticalStrut(3));
        titleBox.add(subtitle);
        header.add(titleBox, BorderLayout.WEST);
        root.add(header, BorderLayout.NORTH);

        JPanel card = UiKit.card(null);
        card.setLayout(new BoxLayout(card, BoxLayout.Y_AXIS));
        root.add(card, BorderLayout.CENTER);
        JPanel footer = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        footer.setOpaque(false);
        cancelButton.setPreferredSize(new Dimension(92, 38));
        registerButton.setPreferredSize(new Dimension(128, 38));
        footer.add(cancelButton);
        footer.add(registerButton);
        root.add(footer, BorderLayout.SOUTH);

        UiKit.styleField(qqField);
        UiKit.styleField(nicknameField);
        UiKit.styleField(passwordField);
        UiKit.styleField(confirmField);
        sexCombo.setFont(UiKit.font(Font.PLAIN, 14));
        sexCombo.setMaximumSize(new Dimension(Integer.MAX_VALUE, 36));
        ageSpinner.setFont(UiKit.font(Font.PLAIN, 14));
        ageSpinner.setMaximumSize(new Dimension(Integer.MAX_VALUE, 36));
        qqField.setToolTipText("QQ 号作为登录账号，范围 1000～999999999");
        nicknameField.setToolTipText("1～24 个字符，不能含换行符");
        passwordField.setToolTipText("6～64 个字符；服务端只保存加盐哈希");

        addLabeled(card, "QQ 号（登录账号，1000 起）", qqField);
        addStrut(card, 8);
        addLabeled(card, "昵称（必填）", nicknameField);
        addStrut(card, 8);
        addLabeled(card, "密码（6～64 个字符）", passwordField);
        addStrut(card, 8);
        addLabeled(card, "再次输入密码", confirmField);
        addStrut(card, 8);

        JPanel twoColumns = new JPanel(new java.awt.GridLayout(1, 2, 14, 0));
        twoColumns.setOpaque(false);
        twoColumns.setAlignmentX(Component.LEFT_ALIGNMENT);
        twoColumns.setMaximumSize(new Dimension(Integer.MAX_VALUE, 64));
        JPanel sexPanel = new JPanel();
        sexPanel.setOpaque(false);
        sexPanel.setLayout(new BoxLayout(sexPanel, BoxLayout.Y_AXIS));
        JLabel sexLabel = fieldLabel("性别");
        sexLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
        sexPanel.add(sexLabel);
        sexPanel.add(Box.createVerticalStrut(4));
        sexPanel.add(sexCombo);
        JPanel agePanel = new JPanel();
        agePanel.setOpaque(false);
        agePanel.setLayout(new BoxLayout(agePanel, BoxLayout.Y_AXIS));
        JLabel ageLabel = fieldLabel("年龄");
        ageLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
        agePanel.add(ageLabel);
        agePanel.add(Box.createVerticalStrut(4));
        agePanel.add(ageSpinner);
        twoColumns.add(sexPanel);
        twoColumns.add(agePanel);
        card.add(twoColumns);
        card.add(Box.createVerticalStrut(7));

        JLabel note = new JLabel("<html>头像、真实姓名、星座、血型可在登录后的“编辑资料”里完善。</html>");
        note.setFont(UiKit.font(Font.PLAIN, 12));
        note.setForeground(UiKit.MUTED);
        note.setAlignmentX(Component.LEFT_ALIGNMENT);
        card.add(note);
        card.add(Box.createVerticalStrut(4));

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
        messageArea.setPreferredSize(new Dimension(380, 34));
        card.add(messageArea);
        card.add(Box.createVerticalGlue());
        return;
    }

    private void wireEvents() {
        registerButton.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent e) {
                attemptRegister();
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
    }

    private static JLabel fieldLabel(String text) {
        JLabel label = new JLabel(text);
        label.setFont(UiKit.font(Font.PLAIN, 13));
        label.setForeground(new Color(0x334155));
        return label;
    }

    private static void addLabeled(JPanel card, String labelText, Component component) {
        JLabel label = fieldLabel(labelText);
        label.setAlignmentX(Component.LEFT_ALIGNMENT);
        label.setMaximumSize(new Dimension(Integer.MAX_VALUE, 21));
        card.add(label);
        card.add(Box.createVerticalStrut(4));
        if (component instanceof javax.swing.JComponent) {
            ((javax.swing.JComponent) component).setAlignmentX(Component.LEFT_ALIGNMENT);
            ((javax.swing.JComponent) component).setMaximumSize(new Dimension(Integer.MAX_VALUE, 36));
            ((javax.swing.JComponent) component).setPreferredSize(new Dimension(390, 36));
        }
        card.add(component);
    }

    private static void addStrut(JPanel panel, int height) {
        panel.add(Box.createVerticalStrut(height));
    }

    private void attemptRegister() {
        if (busy) {
            return;
        }
        final long qq;
        try {
            qq = Long.parseLong(qqField.getText().trim());
            if (qq < Protocol.MIN_QQ || qq > Protocol.MAX_QQ) {
                throw new NumberFormatException();
            }
        } catch (NumberFormatException e) {
            setMessage("QQ 号必须是 " + Protocol.MIN_QQ + "～" + Protocol.MAX_QQ + " 之间的整数。", UiKit.DANGER);
            qqField.requestFocusInWindow();
            return;
        }
        final String nickname = nicknameField.getText().trim();
        if (nickname.length() == 0) {
            setMessage("昵称不能为空。", UiKit.DANGER);
            nicknameField.requestFocusInWindow();
            return;
        }
        final String password = new String(passwordField.getPassword());
        String confirm = new String(confirmField.getPassword());
        if (password.length() < Protocol.MIN_PASSWORD_CHARS || password.length() > Protocol.MAX_PASSWORD_CHARS) {
            setMessage("密码长度必须在 " + Protocol.MIN_PASSWORD_CHARS + "～" + Protocol.MAX_PASSWORD_CHARS + " 个字符之间。", UiKit.DANGER);
            passwordField.requestFocusInWindow();
            return;
        }
        if (!password.equals(confirm)) {
            setMessage("两次输入的密码不一致，请重新确认。", UiKit.DANGER);
            confirmField.requestFocusInWindow();
            return;
        }
        final String sex = (String) sexCombo.getSelectedItem();
        final int age = ((Number) ageSpinner.getValue()).intValue();
        setBusy(true);
        setMessage("正在向服务端提交注册…", UiKit.MUTED);
        UiKit.async(new Callable<UserInfo>() {
                        @Override
                        public UserInfo call() throws Exception {
                            CsClient client = new CsClient(host, port);
                            try {
                                Map<String, Object> data = new LinkedHashMap<String, Object>();
                                data.put("qq", qq);
                                data.put("password", password);
                                data.put("nickname", nickname);
                                data.put("sex", sex);
                                data.put("age", age);
                                Map<String, Object> result = client.request(Protocol.REGISTER, data);
                                return UserInfo.fromMap(Values.map(result.get("user")));
                            } finally {
                                client.close();
                            }
                        }
                    },
                new Consumer<UserInfo>() {
                    @Override
                    public void accept(UserInfo user) {
                        setBusy(false);
                        registeredQq = Long.valueOf(user.getId());
                        JOptionPane.showMessageDialog(RegisterDialog.this,
                                "注册成功！\nQQ 号：" + user.getId() + "\n昵称：" + user.getNickname()
                                        + "\n\n请返回登录窗口，用新账号和密码登录。",
                                "MyQQ 注册", JOptionPane.INFORMATION_MESSAGE);
                        dispose();
                    }
                },
                new Consumer<Throwable>() {
                    @Override
                    public void accept(Throwable error) {
                        setBusy(false);
                        setMessage(UiKit.userMessage(error), UiKit.DANGER);
                    }
                });
    }

    private void setBusy(boolean busy) {
        this.busy = busy;
        qqField.setEnabled(!busy);
        nicknameField.setEnabled(!busy);
        passwordField.setEnabled(!busy);
        confirmField.setEnabled(!busy);
        sexCombo.setEnabled(!busy);
        ageSpinner.setEnabled(!busy);
        registerButton.setEnabled(!busy);
        cancelButton.setEnabled(!busy);
        registerButton.setText(busy ? "正在提交…" : "创建账号");
    }

    private void setMessage(String text, Color color) {
        messageArea.setForeground(color);
        messageArea.setText(text == null ? "" : text);
        messageArea.setCaretPosition(0);
    }

}
