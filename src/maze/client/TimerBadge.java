package maze.client;

import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;

import javax.swing.JComponent;

// 기믹 제한 시간 표시 (TIMER:초). 미로 화면 오른쪽 위에 겹쳐 놓는 작은 둥근 상자
// - 0이면 숨김 (시간 끝 · 성공 · 실패 · 방을 나감)
// - 판정은 서버가 한다. 이 상자는 서버가 보낸 숫자를 그대로 보여 주기만 한다
public class TimerBadge extends JComponent {

    public static final int WIDTH = 120;
    public static final int HEIGHT = 40;
    private static final int WARN_SECONDS = 3;  // 이 초 이하면 빨간색

    private int seconds = 0;

    public TimerBadge() {
        setVisible(false);
    }

    // 서버가 보낸 남은 초 (0이면 숨김)
    public void setSeconds(int seconds) {
        this.seconds = Math.max(0, seconds);
        setVisible(this.seconds > 0);
        repaint();
    }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);

        boolean warn = seconds <= WARN_SECONDS;
        // 반투명 어두운 상자 + 테두리 (급할 때는 빨간 테두리)
        g2.setColor(new Color(0, 0, 0, 170));
        g2.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 14, 14);
        g2.setColor(warn ? new Color(0xFF5A5A) : Theme.PANEL_BORDER);
        g2.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 14, 14);

        String text = "남은 시간 " + seconds;
        g2.setFont(Theme.font(Font.BOLD, 16));
        g2.setColor(warn ? new Color(0xFF7A7A) : Theme.TEXT);
        FontMetrics fm = g2.getFontMetrics();
        int x = (getWidth() - fm.stringWidth(text)) / 2;
        int y = (getHeight() - fm.getHeight()) / 2 + fm.getAscent();
        g2.drawString(text, x, y);
        g2.dispose();
    }
}
