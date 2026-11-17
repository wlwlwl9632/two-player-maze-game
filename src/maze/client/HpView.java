package maze.client;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;

import javax.swing.JComponent;

import maze.common.Protocol;

// 체력 하트 (가득 찬 하트 + 빈 하트)
// 빈 하트는 hp.png를 어둡게 바꿔서 만든다
public class HpView extends JComponent {

    private static final long serialVersionUID = 1L;
    private static final int HEART = 26;
    private static final int GAP = 10;

    private final BufferedImage full;
    private final BufferedImage empty;
    private int hp = Protocol.MAX_HP;

    public HpView() {
        BufferedImage img = Theme.loadImage("/images/hp.png");
        if (img != null) {
            full = Theme.crop(img, Theme.opaqueBounds(img));
            empty = toEmpty(full);
        } else {
            full = null;
            empty = null;
        }
        setOpaque(false);
        int count = Protocol.MAX_HP;
        setPreferredSize(new Dimension(count * HEART + (count - 1) * GAP, HEART));
    }

    public void setHp(int hp) {
        this.hp = Math.max(0, Math.min(Protocol.MAX_HP, hp));
        repaint();
    }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        // 도트 그림이 뭉개지지 않게 가장 가까운 픽셀로 확대 · 축소
        g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION,
                RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);

        int y = (getHeight() - HEART) / 2;
        for (int i = 0; i < Protocol.MAX_HP; i++) {
            int x = i * (HEART + GAP);
            boolean filled = i < hp;
            if (full != null) {
                int drawH = (int) Math.round(HEART * (double) full.getHeight() / full.getWidth());
                g2.drawImage(filled ? full : empty, x, y + (HEART - drawH) / 2, HEART, drawH, null);
            } else {
                // 그림이 없을 때 대신 원
                g2.setColor(filled ? new Color(0xE53935) : new Color(0x3A3F55));
                g2.fillOval(x, y, HEART, HEART);
            }
        }
        g2.dispose();
    }

    // 하트 모양은 그대로 두고 색만 어두운 회색으로
    private static BufferedImage toEmpty(BufferedImage src) {
        BufferedImage out = new BufferedImage(src.getWidth(), src.getHeight(), BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < src.getHeight(); y++) {
            for (int x = 0; x < src.getWidth(); x++) {
                int argb = src.getRGB(x, y);
                int a = argb >>> 24;
                int r = (argb >> 16) & 0xFF;
                int gr = (argb >> 8) & 0xFF;
                int b = argb & 0xFF;
                int lum = (r * 3 + gr * 6 + b) / 10;
                int v = 40 + lum / 4;
                out.setRGB(x, y, (a << 24) | (v << 16) | (v << 8) | Math.min(255, v + 18));
            }
        }
        return out;
    }
}
