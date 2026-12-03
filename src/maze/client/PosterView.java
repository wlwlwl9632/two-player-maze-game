package maze.client;

import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;

import javax.swing.JPanel;

// 책상 위 현상수배 포스터 (기믹 11번 수상한 남자 찾기)
// 판마다 서버가 고른 수배자 그림을 보여 준다 (WANTED:번호 → setWanted)
// 그림: /images/wanted/man번호.png. 0번 = 수배자 없음
public class PosterView extends JPanel {

    private static final long serialVersionUID = 1L;

    private static final Color PAPER = new Color(0xE8D9B5);   // 누런 종이
    private static final Color INK = new Color(0x4A3020);     // 갈색 글씨

    private int wanted = 0;                 // 지금 수배자 번호 (0 = 없음)
    private BufferedImage picture = null;   // 수배자 그림 (없으면 null)

    public PosterView() {
        setBackground(Theme.PANEL);
    }

    // 서버가 정한 수배자로 바꿈. 펼치지 않았을 때도 바꿔 두면 펼칠 때 보인다
    public void setWanted(int number) {
        wanted = number;
        picture = number > 0 ? Theme.loadImage("/images/wanted/man" + number + ".png") : null;
        repaint();
    }

    public int getWanted() {
        return wanted;
    }

    @Override
    protected void paintComponent(Graphics g0) {
        super.paintComponent(g0);
        Graphics2D g = (Graphics2D) g0;
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);

        // 포스터 종이 (세로로 긴 종이를 가운데에)
        int h = getHeight() - 24;
        int w = Math.min(getWidth() - 24, h * 3 / 4);
        int x = (getWidth() - w) / 2;
        int y = 12;
        g.setColor(PAPER);
        g.fillRect(x, y, w, h);
        g.setColor(INK);
        g.drawRect(x + 6, y + 6, w - 13, h - 13);

        // 위 글씨
        g.setFont(Theme.font(Font.BOLD, 28));
        drawCentered(g, "WANTED", x, w, y + 44);
        g.setFont(Theme.font(Font.BOLD, 14));
        drawCentered(g, "현상수배", x, w, y + 66);

        // 그림 자리 (비율을 지켜 맞춤)
        int boxX = x + 24;
        int boxY = y + 80;
        int boxW = w - 48;
        int boxH = h - 80 - 52;
        g.setColor(new Color(0xD6C49C));
        g.fillRect(boxX, boxY, boxW, boxH);
        g.setColor(INK);
        g.drawRect(boxX, boxY, boxW, boxH);

        g.setFont(Theme.font(Font.PLAIN, 12));
        if (picture != null) {
            double scale = Math.min((double) boxW / picture.getWidth(), (double) boxH / picture.getHeight());
            int pw = (int) (picture.getWidth() * scale);
            int ph = (int) (picture.getHeight() * scale);
            g.drawImage(picture, boxX + (boxW - pw) / 2, boxY + (boxH - ph) / 2, pw, ph, null);
            drawCentered(g, "이 사람을 찾으세요", x, w, y + h - 24);
        } else if (wanted > 0) {
            // 번호는 왔는데 그림 파일이 없음 (그림을 아직 안 넣었거나 이름이 틀림)
            drawCentered(g, "그림 없음 (" + wanted + "번)", boxX, boxW, boxY + boxH / 2);
        } else {
            drawCentered(g, "?", boxX, boxW, boxY + boxH / 2);
            drawCentered(g, "수배 중인 사람 없음", x, w, y + h - 24);
        }
    }

    private static void drawCentered(Graphics2D g, String text, int left, int width, int baseline) {
        FontMetrics fm = g.getFontMetrics();
        g.drawString(text, left + (width - fm.stringWidth(text)) / 2, baseline);
    }
}
