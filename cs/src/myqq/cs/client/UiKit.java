package myqq.cs.client;

import com.formdev.flatlaf.FlatLightLaf;
import myqq.cs.shared.UserInfo;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.SwingConstants;
import javax.swing.SwingWorker;
import javax.swing.UIManager;
import javax.swing.border.EmptyBorder;
import javax.swing.table.DefaultTableCellRenderer;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.LayoutManager;
import java.io.IOException;
import java.net.ConnectException;
import java.net.SocketTimeoutException;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.function.Consumer;

/** Shared Swing appearance and async helper for the C/S client. */
public final class UiKit {
    static final Color PRIMARY = new Color(0x2563EB);
    static final Color PRIMARY_DARK = new Color(0x1D4ED8);
    static final Color INK = new Color(0x0F172A);
    static final Color MUTED = new Color(0x64748B);
    static final Color BORDER = new Color(0xE2E8F0);
    static final Color BACKGROUND = new Color(0xF3F6FB);
    static final Color SURFACE_ALT = new Color(0xF8FAFC);
    static final Color SUCCESS = new Color(0x15803D);
    static final Color WARNING = new Color(0xB45309);
    static final Color DANGER = new Color(0xDC2626);
    static final Color TEAL = new Color(0x0F766E);
    static final String FONT_FAMILY = "Microsoft YaHei UI";

    private UiKit() {
    }

    public static void setupLookAndFeel() {
        try {
            FlatLightLaf.setup();
        } catch (Throwable ignored) {
            // Built-in Swing LAF remains usable.
        }
        UIManager.put("defaultFont", font(Font.PLAIN, 14));
        UIManager.put("Component.arc", 14);
        UIManager.put("Button.arc", 14);
        UIManager.put("TextComponent.arc", 12);
        UIManager.put("Component.focusWidth", 1);
        UIManager.put("Component.innerFocusWidth", 1);
        UIManager.put("ScrollBar.thumbArc", 999);
        UIManager.put("ScrollBar.width", 12);
        UIManager.put("OptionPane.okButtonText", "知道了");
        UIManager.put("OptionPane.cancelButtonText", "取消");
        UIManager.put("OptionPane.yesButtonText", "确定");
        UIManager.put("OptionPane.noButtonText", "取消");
        UIManager.put("FileChooser.cancelButtonText", "取消");
        UIManager.put("Panel.background", BACKGROUND);
    }

    static Font font(int style, int size) {
        return new Font(FONT_FAMILY, style, size);
    }

    static JPanel card(LayoutManager layout) {
        JPanel panel = new JPanel(layout);
        panel.setBackground(Color.WHITE);
        panel.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(BORDER, 1, true),
                new EmptyBorder(14, 16, 14, 16)));
        return panel;
    }

    static JScrollPane scroll(Component component) {
        JScrollPane pane = new JScrollPane(component);
        pane.setBorder(BorderFactory.createLineBorder(BORDER, 1, true));
        pane.getViewport().setBackground(Color.WHITE);
        return pane;
    }

    static void styleField(JTextField field) {
        field.setFont(font(Font.PLAIN, 14));
    }

    static JButton primaryButton(String text) {
        JButton button = new JButton(text);
        styleButton(button, true);
        button.setBackground(PRIMARY);
        button.setForeground(Color.WHITE);
        button.setFont(font(Font.BOLD, 14));
        return button;
    }

    static JButton secondaryButton(String text) {
        JButton button = new JButton(text);
        styleButton(button, false);
        button.setBackground(new Color(0xF1F5F9));
        button.setForeground(INK);
        button.setFont(font(Font.PLAIN, 14));
        return button;
    }

    static JButton smallButton(String text) {
        JButton button = secondaryButton(text);
        button.setFont(font(Font.PLAIN, 12));
        button.setBorder(new EmptyBorder(6, 11, 6, 11));
        return button;
    }

    static JButton linkButton(String text) {
        JButton button = new JButton(text);
        button.setForeground(PRIMARY);
        button.setFont(font(Font.BOLD, 13));
        button.setBorder(new EmptyBorder(2, 3, 2, 3));
        button.setContentAreaFilled(false);
        button.setFocusPainted(false);
        button.setOpaque(false);
        button.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        button.putClientProperty("JButton.buttonType", "borderless");
        return button;
    }

    private static void styleButton(JButton button, boolean primary) {
        button.setFocusPainted(false);
        button.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        button.putClientProperty("JButton.buttonType", "roundRect");
        button.setBorder(new EmptyBorder(8, 16, 8, 16));
    }

    static JLabel avatarLabel(UserInfo user, int size) {
        JLabel label = new JLabel(new AvatarIcon(user.getNickname(), user.getFaceId(), size));
        label.setPreferredSize(new Dimension(size, size));
        label.setMaximumSize(new Dimension(size, size));
        label.setMinimumSize(new Dimension(size, size));
        label.setHorizontalAlignment(SwingConstants.CENTER);
        return label;
    }

    static void styleTable(JTable table) {
        table.setRowHeight(32);
        table.setShowGrid(false);
        table.setIntercellSpacing(new Dimension(0, 0));
        table.setFillsViewportHeight(true);
        table.setFont(font(Font.PLAIN, 13));
        table.getTableHeader().setFont(font(Font.BOLD, 13));
        table.getTableHeader().setReorderingAllowed(false);
        table.setSelectionBackground(new Color(0xDBEAFE));
        table.setSelectionForeground(INK);
        DefaultTableCellRenderer center = new DefaultTableCellRenderer();
        center.setHorizontalAlignment(SwingConstants.CENTER);
    }

    static String userMessage(Throwable error) {
        Throwable current = error;
        while (current != null && current.getCause() != null && current.getCause() != current) {
            if (current instanceof CsClient.ApiException) {
                break;
            }
            current = current.getCause();
        }
        if (current instanceof CsClient.ApiException) {
            String message = current.getMessage();
            return message == null || message.trim().length() == 0 ? "服务器拒绝了该请求。" : message;
        }
        if (current instanceof ConnectException) {
            return "无法连接服务器：请检查服务端 IP、端口，确认服务端已点击“启动服务”，并检查防火墙是否放行。";
        }
        if (current instanceof SocketTimeoutException) {
            return "连接服务器超时：请检查两台电脑是否在同一局域网、IP 是否填写正确、防火墙是否放行。";
        }
        if (current instanceof IOException) {
            String message = current.getMessage();
            return "网络连接失败：" + (message == null || message.trim().length() == 0
                    ? "请检查服务端是否运行。" : message);
        }
        String message = current == null ? null : current.getMessage();
        return message == null || message.trim().length() == 0
                ? "操作失败：" + (current == null ? "未知错误" : current.getClass().getSimpleName())
                : "操作失败：" + message;
    }

    static void showError(Component parent, String title, Throwable error) {
        JOptionPane.showMessageDialog(parent, userMessage(error), title, JOptionPane.WARNING_MESSAGE);
    }

    static <T> void async(final Callable<T> work, final Consumer<T> onSuccess,
                          final Consumer<Throwable> onFailure) {
        new SwingWorker<T, Void>() {
            @Override
            protected T doInBackground() throws Exception {
                return work.call();
            }

            @Override
            protected void done() {
                try {
                    onSuccess.accept(get());
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    onFailure.accept(e);
                } catch (ExecutionException e) {
                    onFailure.accept(e.getCause() == null ? e : e.getCause());
                } catch (RuntimeException e) {
                    onFailure.accept(e);
                }
            }
        }.execute();
    }
}
