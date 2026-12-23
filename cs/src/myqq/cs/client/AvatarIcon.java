package myqq.cs.client;

import javax.swing.Icon;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;

/** A small generated avatar: colored circle + first character of the nickname. */
public final class AvatarIcon implements Icon {
    private static final Color[] COLORS = {
            new Color(0x2563EB), new Color(0x0D9488), new Color(0x7C3AED), new Color(0xDB2777),
            new Color(0xEA580C), new Color(0x0891B2), new Color(0x4F46E5), new Color(0x16A34A)
    };

    private final String initial;
    private final Color color;
    private final int size;

    public AvatarIcon(String nickname, int faceId, int size) {
        this.size = size;
        String text = nickname == null ? "" : nickname.trim();
        if (text.length() == 0) {
            this.initial = "?";
        } else {
            int first = text.offsetByCodePoints(0, 1);
            this.initial = text.substring(0, first).toUpperCase();
        }
        int index = Math.floorMod(faceId - 1, COLORS.length);
        this.color = COLORS[index];
    }

    @Override
    public int getIconWidth() {
        return size;
    }

    @Override
    public int getIconHeight() {
        return size;
    }

    @Override
    public void paintIcon(java.awt.Component component, Graphics graphics, int x, int y) {
        Graphics2D g = (Graphics2D) graphics.create();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g.setColor(color);
            g.fillOval(x, y, size, size);
            g.setColor(Color.WHITE);
            int fontSize = Math.max(11, (int) (size * 0.43));
            g.setFont(new Font("Microsoft YaHei UI", Font.BOLD, fontSize));
            FontMetrics metrics = g.getFontMetrics();
            int textX = x + (size - metrics.stringWidth(initial)) / 2;
            int textY = y + (size - metrics.getHeight()) / 2 + metrics.getAscent();
            g.drawString(initial, textX, textY);
        } finally {
            g.dispose();
        }
    }
}
