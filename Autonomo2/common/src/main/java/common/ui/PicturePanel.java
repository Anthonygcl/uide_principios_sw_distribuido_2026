package common.ui;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;

import javax.swing.JPanel;
import javax.swing.SwingUtilities;

/**
 * Panel que dibuja una imagen escalada para que quepa sin deformarse.
 * Si no hay imagen muestra un texto de relleno (por defecto "?").
 * Opcionalmente muestra un pie de foto en la parte inferior.
 */
public class PicturePanel extends JPanel {

    private static final long serialVersionUID = 1L;

    private volatile BufferedImage image;
    private volatile String placeholder = "?";
    private volatile String caption = "";

    public PicturePanel() {
        setPreferredSize(new Dimension(340, 340));
        setBackground(new Color(0x20, 0x24, 0x2c));
    }

    public void setImage(BufferedImage img) {
        this.image = img;
        repaintSafe();
    }

    public BufferedImage getImage() {
        return image;
    }

    public void setPlaceholder(String text) {
        this.placeholder = text;
        repaintSafe();
    }

    public void setCaption(String text) {
        this.caption = text == null ? "" : text;
        repaintSafe();
    }

    private void repaintSafe() {
        if (SwingUtilities.isEventDispatchThread()) {
            repaint();
        } else {
            SwingUtilities.invokeLater(this::repaint);
        }
    }

    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);

            int w = getWidth();
            int h = getHeight();
            int pad = 10;
            int captionHeight = caption.isEmpty() ? 0 : 28;
            BufferedImage img = image;

            if (img == null) {
                g2.setColor(new Color(0x8a, 0x93, 0xa3));
                g2.setFont(getFont().deriveFont(Font.BOLD, Math.min(w, h) * 0.45f));
                FontMetrics fm = g2.getFontMetrics();
                int x = (w - fm.stringWidth(placeholder)) / 2;
                int y = (h - captionHeight - fm.getHeight()) / 2 + fm.getAscent();
                g2.drawString(placeholder, x, y);
            } else {
                double scale = Math.min((w - 2.0 * pad) / img.getWidth(),
                        (h - 2.0 * pad - captionHeight) / img.getHeight());
                int dw = Math.max(1, (int) (img.getWidth() * scale));
                int dh = Math.max(1, (int) (img.getHeight() * scale));
                g2.drawImage(img, (w - dw) / 2, pad + (h - 2 * pad - captionHeight - dh) / 2, dw, dh, null);
            }

            if (captionHeight > 0) {
                g2.setColor(new Color(0xe8, 0xea, 0xf0));
                g2.setFont(getFont().deriveFont(Font.BOLD, 14f));
                FontMetrics fm = g2.getFontMetrics();
                g2.drawString(caption, Math.max(pad, (w - fm.stringWidth(caption)) / 2), h - 10);
            }
        } finally {
            g2.dispose();
        }
    }
}
