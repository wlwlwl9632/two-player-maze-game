package maze.client;

import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.geom.Area;
import java.awt.geom.Rectangle2D;
import java.awt.geom.RoundRectangle2D;

import javax.swing.JPanel;
import javax.swing.border.EmptyBorder;

// 제목 줄이 있는 어두운 둥근 패널 (체력 · 현재 목표 · 단서 · 채팅 · 상호작용)
// 내용은 이 패널에 add() 하면 제목 줄 아래 안쪽 여백 안에 배치된다 (BorderLayout)
public class CardPanel extends JPanel {

    private static final long serialVersionUID = 1L;

    public static final int HEADER_HEIGHT = 28;
    private static final int ARC = 10;

    private final String title;

    public CardPanel(String title) {
        this.title = title;
        setOpaque(false);
        setLayout(new BorderLayout());
        setBorder(new EmptyBorder(HEADER_HEIGHT + 10, 12, 12, 12));
    }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,
                RenderingHints.VALUE_TEXT_ANTIALIAS_ON);

        int w = getWidth() - 1;
        int h = getHeight() - 1;
        Shape body = new RoundRectangle2D.Float(0, 0, w, h, ARC, ARC);

        // 패널 바탕
        g2.setColor(Theme.PANEL);
        g2.fill(body);

        // 제목 줄 (위쪽 둥근 모서리 안쪽만 칠함)
        Area header = new Area(body);
        header.intersect(new Area(new Rectangle2D.Float(0, 0, w, HEADER_HEIGHT)));
        g2.setColor(Theme.PANEL_HEADER);
        g2.fill(header);
        g2.setColor(Theme.PANEL_BORDER);
        g2.drawLine(0, HEADER_HEIGHT, w, HEADER_HEIGHT);

        // 테두리
        g2.setStroke(new BasicStroke(1f));
        g2.draw(body);

        // 제목
        g2.setFont(Theme.font(Font.BOLD, 12));
        g2.setColor(Theme.TEXT);
        int textY = (HEADER_HEIGHT + g2.getFontMetrics().getAscent()
                - g2.getFontMetrics().getDescent()) / 2;
        g2.drawString(title, 12, textY);

        g2.dispose();
    }
}
