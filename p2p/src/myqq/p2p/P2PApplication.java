package myqq.p2p;

import com.formdev.flatlaf.FlatLightLaf;

import javax.swing.UIManager;
import javax.swing.SwingUtilities;
import java.awt.Color;
import java.awt.Font;

/** Entry point for the stand-alone P2P version. */
public final class P2PApplication {
    private P2PApplication() {
    }

    public static void main(String[] args) {
        if (args.length > 0 && ("--help".equals(args[0]) || "-h".equals(args[0]))) {
            System.out.println("MyQQ P2P - 两台电脑一对一聊天");
            System.out.println("启动: java -jar myqq-p2p.jar");
            System.out.println("运行后在窗口填写昵称、本机 IP、对方 IP 与端口 19090；两边端口必须相同。");
            return;
        }
        try {
            FlatLightLaf.setup();
            UIManager.put("defaultFont", new Font("Microsoft YaHei UI", Font.PLAIN, 14));
            UIManager.put("Component.arc", 14);
            UIManager.put("Button.arc", 14);
            UIManager.put("TextComponent.arc", 12);
            UIManager.put("Component.focusWidth", 1);
            UIManager.put("Component.innerFocusWidth", 1);
            UIManager.put("ScrollBar.thumbArc", 999);
            UIManager.put("ScrollBar.width", 12);
            UIManager.put("OptionPane.okButtonText", "知道了");
            UIManager.put("FileChooser.saveButtonText", "保存");
            UIManager.put("FileChooser.cancelButtonText", "取消");
            UIManager.put("Panel.background", new Color(0xF3F6FB));
        } catch (Throwable ignored) {
            // The built-in Swing look and feel is enough as a fallback.
        }
        SwingUtilities.invokeLater(new Runnable() {
            @Override
            public void run() {
                new P2PChatFrame().setVisible(true);
            }
        });
    }
}
