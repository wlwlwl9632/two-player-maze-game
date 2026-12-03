package maze.client;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import javax.swing.JComponent;

import maze.common.Roulette;

// 룰렛 777의 칸 3개 (지형주, 공통 부품 ④). MiniGamePanel의 ROULETTE 창 안에 들어간다
// 왼쪽 칸부터 하나씩 멈춘다. 멈춘 그림은 여기서 정한다 (누른 순간 한 번 계산 → 그 그림으로 멈추고 그 그림을 보냄)
//
// 지금 그림 = 순서[(시작 번호 + (지금 - 시작 시각) / 간격) % 7]
// → index++로 돌리지 않는다 (Swing 타이머가 늦게 불려도 속도가 일정)
// → 속도가 바뀌면(해킹) 그 순간 그림을 시작 번호로, 지금을 시작 시각으로 다시 잡는다 (그림이 튀지 않게)
public class RouletteReels extends JComponent {

    private static final long serialVersionUID = 1L;

    private static final int BOX_W = 90;
    private static final int BOX_H = 70;
    private static final int GAP = 20;

    private final List<List<String>> orders = new ArrayList<>();   // 칸마다 섞은 그림 순서
    private final long[] startTime = new long[Roulette.REELS];
    private final int[] startIndex = new int[Roulette.REELS];
    private final long[] interval = new long[Roulette.REELS];
    private final String[] stopped = new String[Roulette.REELS];   // 멈춘 그림 (안 멈췄으면 null)
    private int stoppedCount = 0;

    public RouletteReels() {
        setPreferredSize(new Dimension(Roulette.REELS * BOX_W + (Roulette.REELS - 1) * GAP, BOX_H));
        setOpaque(false);
    }

    // 처음부터 돌리기. 칸마다 그림 순서를 섞는다 (늘 같으면 박자를 외워서 풂)
    public void start(int speed) {
        long now = System.currentTimeMillis();
        orders.clear();
        stoppedCount = 0;
        for (int i = 0; i < Roulette.REELS; i++) {
            List<String> order = new ArrayList<>(List.of(Roulette.SYMBOLS));
            Collections.shuffle(order);
            orders.add(order);
            startTime[i] = now;
            startIndex[i] = 0;
            interval[i] = Roulette.interval(speed, i);
            stopped[i] = null;
        }
        repaint();
    }

    // 속도 바꾸기 (해킹). 이미 멈춘 칸은 상관없음
    public void setSpeed(int speed) {
        long now = System.currentTimeMillis();
        for (int i = stoppedCount; i < Roulette.REELS; i++) {
            startIndex[i] = currentIndex(i, now);
            startTime[i] = now;
            interval[i] = Roulette.interval(speed, i);
        }
    }

    // 다음 칸(왼쪽부터) 멈추기 → "칸번호:그림" (1부터). 다 멈췄으면 null
    public String stopNext() {
        if (stoppedCount >= Roulette.REELS) {
            return null;
        }
        int i = stoppedCount;
        stopped[i] = symbolAt(i, System.currentTimeMillis());
        stoppedCount++;
        repaint();
        return (i + 1) + ":" + stopped[i];
    }

    public boolean isAllStopped() {
        return stoppedCount >= Roulette.REELS;
    }

    private int currentIndex(int reel, long now) {
        long steps = (now - startTime[reel]) / interval[reel];
        return (int) ((startIndex[reel] + steps) % Roulette.SYMBOLS.length);
    }

    private String symbolAt(int reel, long now) {
        return orders.get(reel).get(currentIndex(reel, now));
    }

    @Override
    protected void paintComponent(Graphics g) {
        if (orders.isEmpty()) {
            return;
        }
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g2.setFont(Theme.font(Font.BOLD, 40));
        FontMetrics fm = g2.getFontMetrics();
        long now = System.currentTimeMillis();
        int x0 = (getWidth() - getPreferredSize().width) / 2;
        for (int i = 0; i < Roulette.REELS; i++) {
            int x = x0 + i * (BOX_W + GAP);
            boolean done = stopped[i] != null;
            String s = done ? stopped[i] : symbolAt(i, now);
            g2.setColor(Theme.FIELD);
            g2.fillRoundRect(x, 0, BOX_W, BOX_H - 1, 10, 10);
            // 멈춘 칸: 7이면 금색 테두리, 아니면 빨강 / 도는 칸: 흐린 테두리
            g2.setColor(!done ? Theme.PANEL_BORDER : s.equals(Roulette.SEVEN) ? Theme.GOLD : new Color(220, 80, 80));
            g2.drawRoundRect(x, 0, BOX_W, BOX_H - 1, 10, 10);
            g2.setColor(s.equals(Roulette.SEVEN) ? Theme.GOLD : Theme.TEXT);
            g2.drawString(s, x + (BOX_W - fm.stringWidth(s)) / 2, (BOX_H + fm.getAscent() - fm.getDescent()) / 2);
        }
        g2.dispose();
    }
}
