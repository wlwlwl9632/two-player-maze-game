package maze.client;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.util.ArrayList;
import java.util.List;

import javax.swing.JComponent;

import maze.common.Protocol;

// 폭탄 그림 (지형주, 기믹 13번). MiniGamePanel의 BOMB 창 안에 들어간다
// 왼쪽: 폭탄 몸통 + 왼쪽 위 전구 하나 (모양 네모 · 원 · 타원 × 색). 오른쪽: 전선 5개 (자른 전선은 끊겨 보임)
// 판정은 서버. 여기는 받은 내용을 그리기만 한다
public class BombView extends JComponent {

    private static final long serialVersionUID = 1L;

    // Protocol.BOMB_COLORS와 같은 순서 (빨주노초파)
    private static final Color[] PAINT = {
            new Color(0xE74C3C), new Color(0xF39C12), new Color(0xF1C40F), new Color(0x2ECC71), new Color(0x3498DB) };

    private String shape = "";
    private String bulb = "";
    private final List<String> cut = new ArrayList<>();

    public BombView() {
        setPreferredSize(new Dimension(360, 92));
    }

    // 내용 = 모양|전구 색|자른 전선,자른 전선…
    public void show(String content) {
        String[] parts = content.split("\\|", -1);
        shape = parts.length > 0 ? parts[0] : "";
        bulb = parts.length > 1 ? parts[1] : "";
        cut.clear();
        if (parts.length > 2 && !parts[2].isEmpty()) {
            for (String w : parts[2].split(",")) {
                cut.add(w);
            }
        }
        repaint();
    }

    public boolean isCut(String wire) {
        return cut.contains(wire);
    }

    // 색 이름 → 그릴 색 (모르는 이름이면 회색)
    static Color paintOf(String name) {
        for (int i = 0; i < Protocol.BOMB_COLORS.length; i++) {
            if (Protocol.BOMB_COLORS[i].equals(name)) {
                return PAINT[i];
            }
        }
        return Color.GRAY;
    }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        int h = getHeight();

        // 폭탄 몸통 (왼쪽 상자)
        int bodyW = 120;
        g2.setColor(new Color(0x2B2F3A));
        g2.fillRoundRect(0, 0, bodyW, h - 1, 14, 14);
        g2.setColor(new Color(0x596074));
        g2.setStroke(new BasicStroke(2f));
        g2.drawRoundRect(0, 0, bodyW, h - 1, 14, 14);

        // 몸통 위 전구: 관찰자 책 6 · 7 · 8쪽과 같은 그림 (유리 + 나사 받침). 네모 = 정사각형, 원 = 동그라미, 타원 = 가로로 길쭉
        // 전구 뒤에 같은 색의 옅은 빛을 깔아 어두운 몸통 위에서도 색이 잘 보이게
        Color c = paintOf(bulb);
        double cx = bodyW / 2.0;
        double cy = 30;
        double size = shape.equals("타원") ? 26 : 34;
        g2.setColor(new Color(c.getRed(), c.getGreen(), c.getBlue(), 60));
        g2.fillOval((int) cx - 30, (int) cy - 26, 60, 52);
        BookPictures.drawBulbWithBase(g2, shape, cx, cy, size, c);
        g2.setStroke(new BasicStroke(2f));

        // 몸통 아래: 남은 전선 수
        g2.setFont(Theme.font(Font.BOLD, 12));
        g2.setColor(Theme.TEXT_DIM);
        g2.drawString("남은 전선 " + (Protocol.BOMB_COLORS.length - cut.size()), 12, h - 12);

        // 전선 5개 (몸통 오른쪽으로 가로줄). 자른 전선은 가운데가 끊기고 흐리게
        int left = bodyW + 14;
        int right = getWidth() - 6;
        int n = Protocol.BOMB_COLORS.length;
        int gap = (h - 10) / n;
        g2.setFont(Theme.font(Font.BOLD, 11));
        for (int i = 0; i < n; i++) {
            String name = Protocol.BOMB_COLORS[i];
            int y = 8 + gap * i + gap / 2;
            boolean done = cut.contains(name);
            Color wire = done ? PAINT[i].darker().darker() : PAINT[i];
            g2.setColor(wire);
            g2.setStroke(new BasicStroke(4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            int mid = (left + 36 + right) / 2;
            if (done) {
                g2.drawLine(left + 36, y, mid - 10, y - 3);
                g2.drawLine(mid + 10, y + 3, right, y);
            } else {
                g2.drawLine(left + 36, y, right, y);
            }
            g2.setColor(done ? Theme.TEXT_DIM : Theme.TEXT);
            g2.drawString(name, left, y + 4);
        }
        g2.dispose();
    }
}
