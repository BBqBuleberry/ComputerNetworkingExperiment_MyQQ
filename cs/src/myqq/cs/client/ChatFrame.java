package myqq.cs.client;

import myqq.cs.shared.ChatMessage;
import myqq.cs.shared.Protocol;
import myqq.cs.shared.UserInfo;
import myqq.cs.shared.Values;

import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JTextPane;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import javax.swing.border.EmptyBorder;
import javax.swing.text.BadLocationException;
import javax.swing.text.DefaultEditorKit;
import javax.swing.text.SimpleAttributeSet;
import javax.swing.text.StyleConstants;
import javax.swing.text.StyledDocument;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Conversation window: history is loaded from the server; outgoing messages
 * and delivered events are merged by their persistent Messages.Id.
 */
@SuppressWarnings("serial")
public final class ChatFrame extends JFrame {
    private final CsClient client;
    private final UserInfo me;
    private UserInfo friend;
    private final Runnable onClosed;
    private final Map<Long, ChatMessage> messages = new TreeMap<Long, ChatMessage>();
    private final JLabel avatarLabel = new JLabel();
    private final JLabel titleLabel = new JLabel();
    private final JLabel subtitleLabel = new JLabel();
    private final JLabel statusLabel = new JLabel(" ");
    private final JTextPane transcript = new JTextPane();
    private final JTextArea inputArea = new JTextArea(3, 36);
    private final JButton sendButton = UiKit.primaryButton("发送");
    private final JButton refreshButton = UiKit.smallButton("刷新记录");
    private boolean historyLoaded;
    private boolean historyLoading;
    private boolean sending;

    public ChatFrame(CsClient client, UserInfo me, UserInfo friend, Runnable onClosed) {
        super("MyQQ · 与 " + friend.getNickname() + " 聊天");
        this.client = client;
        this.me = me;
        this.friend = friend;
        this.onClosed = onClosed;
        setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);
        setMinimumSize(new Dimension(640, 500));
        setSize(790, 650);
        setLocationRelativeTo(null);
        setLocation(getX() + (int) (Math.abs(friend.getId()) % 5) * 22,
                getY() + (int) (Math.abs(friend.getId()) % 4) * 18);
        buildUi();
        wireEvents();
        updateHeader();
        renderAll();
        loadHistory();
    }

    private void buildUi() {
        JPanel root = new JPanel(new BorderLayout(0, 10));
        root.setBackground(UiKit.BACKGROUND);
        root.setBorder(new EmptyBorder(14, 16, 14, 16));
        setContentPane(root);

        JPanel header = UiKit.card(new BorderLayout(10, 0));
        JPanel identity = new JPanel(new BorderLayout(10, 0));
        identity.setOpaque(false);
        identity.add(avatarLabel, BorderLayout.WEST);
        JPanel names = new JPanel();
        names.setOpaque(false);
        names.setLayout(new javax.swing.BoxLayout(names, javax.swing.BoxLayout.Y_AXIS));
        titleLabel.setFont(UiKit.font(Font.BOLD, 18));
        titleLabel.setForeground(UiKit.INK);
        subtitleLabel.setFont(UiKit.font(Font.PLAIN, 12));
        subtitleLabel.setForeground(UiKit.MUTED);
        names.add(titleLabel);
        names.add(javax.swing.Box.createVerticalStrut(3));
        names.add(subtitleLabel);
        identity.add(names, BorderLayout.CENTER);
        header.add(identity, BorderLayout.CENTER);
        header.add(refreshButton, BorderLayout.EAST);
        root.add(header, BorderLayout.NORTH);

        JPanel transcriptCard = UiKit.card(new BorderLayout());
        transcript.setEditable(false);
        transcript.setFont(UiKit.font(Font.PLAIN, 15));
        transcript.setForeground(UiKit.INK);
        transcript.setBackground(Color.WHITE);
        transcript.setBorder(null);
        transcript.setMargin(new java.awt.Insets(4, 6, 4, 6));
        JScrollPane scroll = UiKit.scroll(transcript);
        scroll.setPreferredSize(new Dimension(700, 370));
        transcriptCard.add(scroll, BorderLayout.CENTER);
        root.add(transcriptCard, BorderLayout.CENTER);

        JPanel south = new JPanel(new BorderLayout(0, 6));
        south.setOpaque(false);
        statusLabel.setFont(UiKit.font(Font.PLAIN, 12));
        statusLabel.setForeground(UiKit.MUTED);
        statusLabel.setBorder(new EmptyBorder(0, 4, 0, 4));
        south.add(statusLabel, BorderLayout.NORTH);

        JPanel composer = UiKit.card(new BorderLayout(10, 0));
        inputArea.setFont(UiKit.font(Font.PLAIN, 15));
        inputArea.setForeground(UiKit.INK);
        inputArea.setBackground(Color.WHITE);
        inputArea.setLineWrap(true);
        inputArea.setWrapStyleWord(true);
        inputArea.setBorder(new EmptyBorder(8, 8, 8, 8));
        inputArea.setToolTipText("Enter 发送，Shift+Enter 换行，单条最多 2000 个字符");
        JScrollPane inputScroll = UiKit.scroll(inputArea);
        inputScroll.setPreferredSize(new Dimension(560, 88));
        composer.add(inputScroll, BorderLayout.CENTER);
        sendButton.setFont(UiKit.font(Font.BOLD, 15));
        sendButton.setPreferredSize(new Dimension(104, 86));
        composer.add(sendButton, BorderLayout.EAST);
        south.add(composer, BorderLayout.CENTER);
        root.add(south, BorderLayout.SOUTH);
    }

    private void wireEvents() {
        ActionListener sendAction = new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent e) {
                sendCurrentText();
            }
        };
        sendButton.addActionListener(sendAction);
        refreshButton.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent e) {
                loadHistory();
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
        inputArea.getInputMap().put(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, InputEvent.SHIFT_DOWN_MASK),
                DefaultEditorKit.insertBreakAction);
        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosed(WindowEvent e) {
                if (onClosed != null) {
                    onClosed.run();
                }
            }
        });
        SwingUtilities.invokeLater(new Runnable() {
            @Override
            public void run() {
                inputArea.requestFocusInWindow();
            }
        });
    }

    private void updateHeader() {
        avatarLabel.setIcon(new AvatarIcon(friend.getNickname(), friend.getFaceId(), 46));
        titleLabel.setText(friend.getNickname());
        String state = friend.getDisplayState();
        subtitleLabel.setText("QQ " + friend.getId() + "　·　" + state
                + (friend.isOnline() ? "" : "（可以留言，上线后可在记录中查看）"));
        setTitle("MyQQ · 与 " + friend.getNickname() + " 聊天");
    }

    public void updateFriend(UserInfo latest) {
        if (latest == null) {
            return;
        }
        this.friend = latest;
        updateHeader();
    }

    /** Called on the EDT by MainFrame when a persisted chat event arrives. */
    public void receive(ChatMessage message) {
        if (message == null) {
            return;
        }
        messages.put(Long.valueOf(message.getId()), message);
        renderAll();
    }

    private void loadHistory() {
        if (historyLoading) {
            return;
        }
        historyLoading = true;
        refreshButton.setEnabled(false);
        setStatus("正在从服务端加载聊天记录…", UiKit.MUTED);
        UiKit.async(
                () -> {
                    Map<String, Object> data = new LinkedHashMap<String, Object>();
                    data.put("friendId", friend.getId());
                    data.put("limit", Protocol.HISTORY_DEFAULT_LIMIT);
                    return client.request(Protocol.GET_HISTORY, data);
                },
                data -> {
                    historyLoading = false;
                    historyLoaded = true;
                    if (!isDisplayable()) {
                        return;
                    }
                    refreshButton.setEnabled(true);
                    List<ChatMessage> loaded = new ArrayList<ChatMessage>();
                    for (Map<String, Object> item : Values.mapList(data.get("messages"))) {
                        loaded.add(ChatMessage.fromMap(item));
                    }
                    for (ChatMessage message : loaded) {
                        messages.put(Long.valueOf(message.getId()), message);
                    }
                    renderAll();
                    setStatus("已加载 " + messages.size() + " 条聊天记录。", UiKit.MUTED);
                },
                error -> {
                    historyLoading = false;
                    historyLoaded = true;
                    if (!isDisplayable()) {
                        return;
                    }
                    refreshButton.setEnabled(true);
                    renderAll();
                    setStatus("聊天记录加载失败：" + UiKit.userMessage(error), UiKit.DANGER);
                });
    }

    private void sendCurrentText() {
        if (sending) {
            return;
        }
        final String text = inputArea.getText();
        if (text == null || text.trim().length() == 0) {
            inputArea.requestFocusInWindow();
            return;
        }
        if (text.length() > Protocol.MAX_MESSAGE_CHARS) {
            UiKit.showError(this, "消息过长", new IllegalArgumentException(
                    "单条消息不能超过 " + Protocol.MAX_MESSAGE_CHARS + " 个字符，当前 "
                            + text.length() + " 个。"));
            return;
        }
        sending = true;
        sendButton.setEnabled(false);
        inputArea.setEnabled(false);
        setStatus("正在发送…", UiKit.MUTED);
        UiKit.async(
                () -> {
                    Map<String, Object> data = new LinkedHashMap<String, Object>();
                    data.put("toUserId", friend.getId());
                    data.put("message", text);
                    return client.request(Protocol.SEND_MESSAGE, data);
                },
                data -> {
                    sending = false;
                    sendButton.setEnabled(true);
                    inputArea.setEnabled(true);
                    if (!isDisplayable()) {
                        return;
                    }
                    ChatMessage sent = ChatMessage.fromMap(Values.map(data.get("chat")));
                    boolean delivered = Values.booleanValue(data, "delivered", false);
                    messages.put(Long.valueOf(sent.getId()), sent);
                    renderAll();
                    if (text.equals(inputArea.getText())) {
                        inputArea.setText("");
                    }
                    inputArea.requestFocusInWindow();
                    if (delivered) {
                        setStatus("已发送，并已由服务端转发给对方。", UiKit.SUCCESS);
                    } else {
                        setStatus("已发送。对方当前离线，消息已保存，对方上线后可在聊天记录中查看。", UiKit.WARNING);
                    }
                },
                error -> {
                    sending = false;
                    sendButton.setEnabled(true);
                    inputArea.setEnabled(true);
                    if (!isDisplayable()) {
                        return;
                    }
                    setStatus("发送失败，草稿仍保留在输入框中。", UiKit.DANGER);
                    UiKit.showError(this, "发送失败", error);
                    inputArea.requestFocusInWindow();
                });
    }

    private void renderAll() {
        StyledDocument doc = transcript.getStyledDocument();
        try {
            doc.remove(0, doc.getLength());
            if (messages.isEmpty()) {
                SimpleAttributeSet placeholder = new SimpleAttributeSet();
                StyleConstants.setForeground(placeholder, UiKit.MUTED);
                StyleConstants.setItalic(placeholder, true);
                StyleConstants.setFontFamily(placeholder, UiKit.FONT_FAMILY);
                StyleConstants.setFontSize(placeholder, 13);
                String text = historyLoaded
                        ? "还没有聊天记录。\n发出第一条消息，或等对方上线后互发消息吧。"
                        : "正在加载聊天记录…";
                doc.insertString(0, text + "\n", placeholder);
                return;
            }
            for (ChatMessage message : messages.values()) {
                boolean own = message.getFromUserId() == me.getId();
                String speaker = own ? "我" : friend.getNickname();
                Color speakerColor = own ? UiKit.PRIMARY : UiKit.TEAL;

                SimpleAttributeSet nameStyle = new SimpleAttributeSet();
                StyleConstants.setForeground(nameStyle, speakerColor);
                StyleConstants.setBold(nameStyle, true);
                StyleConstants.setFontFamily(nameStyle, UiKit.FONT_FAMILY);
                StyleConstants.setFontSize(nameStyle, 14);
                doc.insertString(doc.getLength(), speaker, nameStyle);

                SimpleAttributeSet timeStyle = new SimpleAttributeSet();
                StyleConstants.setForeground(timeStyle, new Color(0x94A3B8));
                StyleConstants.setFontFamily(timeStyle, UiKit.FONT_FAMILY);
                StyleConstants.setFontSize(timeStyle, 12);
                doc.insertString(doc.getLength(), "  " + clockOf(message.getMessageTime()) + "\n", timeStyle);

                SimpleAttributeSet bodyStyle = new SimpleAttributeSet();
                StyleConstants.setForeground(bodyStyle, own ? new Color(0x1E3A8A) : UiKit.INK);
                StyleConstants.setFontFamily(bodyStyle, UiKit.FONT_FAMILY);
                StyleConstants.setFontSize(bodyStyle, 15);
                StyleConstants.setLineSpacing(bodyStyle, 0.12f);
                doc.insertString(doc.getLength(), message.getMessage() + "\n\n", bodyStyle);
            }
            transcript.setCaretPosition(doc.getLength());
        } catch (BadLocationException ignored) {
            // Local append-only document; this should not happen.
        }
    }

    private static String clockOf(String value) {
        if (value == null) {
            return "";
        }
        if (value.length() >= 19 && value.charAt(10) == ' ') {
            return value.substring(11, 19);
        }
        int marker = value.indexOf('T');
        if (marker >= 0 && value.length() >= marker + 9) {
            return value.substring(marker + 1, marker + 9);
        }
        return value;
    }

    private void setStatus(String text, Color color) {
        statusLabel.setForeground(color);
        statusLabel.setText(text);
    }
}
