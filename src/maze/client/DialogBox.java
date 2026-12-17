package maze.client;

import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.util.ArrayList;
import java.util.List;

import javax.swing.JComponent;
import javax.swing.Timer;

// 상호작용 대화 상자 (최정혁)
// 미로 화면 아래쪽에 겹쳐 뜨는 검은 상자. 위에 이름표, 안에 흰 글씨 (얼굴 그림 없음)
// 잠시 뒤 저절로 흐려지며 사라진다 (게임 진행을 막지 않음). 마우스 입력은 받지 않아 아래 미로를 그대로 클릭할 수 있다
public class DialogBox extends JComponent {

    private static final long serialVersionUID = 1L;

    public static final int WIDTH = 500;
    public static final int HEIGHT = 84;      // 이름표 22 + 상자 62
    private static final int TAG_H = 22;
    private static final int PAD = 12;
    private static final int FADE_MS = 400;

    private String name = "";
    private List<String> lines = new ArrayList<>();
    private long shownAt;
    private long showMs;
    private final Timer timer;

    public DialogBox() {
        setOpaque(false);
        setVisible(false);
        timer = new Timer(40, e -> tick());
    }

    // 글이 길수록 조금 더 오래 보여 줌 (2.5초 + 글자당 0.06초, 최대 7초)
    public void show(String name, String text) {
        show(name, text, Math.min(7000, 2500 + text.length() * 60L));
    }

    public void show(String name, String text, long ms) {
        this.name = name == null ? "" : name;
        this.lines = wrap(text == null ? "" : text);
        this.shownAt = System.currentTimeMillis();
        this.showMs = ms;
        setVisible(true);
        timer.start();
        repaint();
    }

    public void hideNow() {
        timer.stop();
        setVisible(false);
    }

    private void tick() {
        long t = System.currentTimeMillis() - shownAt;
        if (t > showMs + FADE_MS) {
            hideNow();
        } else if (t > showMs) {
            repaint();
        }
    }

    // 마우스는 받지 않음 (아래 미로 화면이 받도록)
    @Override
    public boolean contains(int x, int y) {
        return false;
    }

    private Font textFont() {
        return Theme.font(Font.PLAIN, 13);
    }

    // 상자 너비에 맞춰 줄바꿈 (최대 2줄, 넘치면 …)
    private List<String> wrap(String text) {
        FontMetrics fm = getFontMetrics(textFont());
        int max = WIDTH - PAD * 2;
        List<String> out = new ArrayList<>();
        StringBuilder line = new StringBuilder();
        for (String word : text.split(" ")) {
            String next = line.length() == 0 ? word : line + " " + word;
            if (fm.stringWidth(next) <= max) {
                line.setLength(0);
                line.append(next);
                continue;
            }
            if (line.length() > 0) {
                out.add(line.toString());
            }
            line.setLength(0);
            // 한 단어가 너무 길면 글자 단위로 자름
            for (char c : word.toCharArray()) {
                if (fm.stringWidth(line.toString() + c) > max) {
                    out.add(line.toString());
                    line.setLength(0);
                }
                line.append(c);
            }
        }
        if (line.length() > 0) {
            out.add(line.toString());
        }
        if (out.size() > 2) {
            List<String> two = new ArrayList<>(out.subList(0, 2));
            two.set(1, two.get(1) + "…");
            return two;
        }
        return out;
    }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        long t = System.currentTimeMillis() - shownAt;
        float alpha = t <= showMs ? 1f : Math.max(0f, 1f - (t - showMs) / (float) FADE_MS);
        g2.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, alpha));

        Color fill = new Color(0, 0, 0, 215);
        Color line = new Color(235, 235, 235);
        g2.setStroke(new BasicStroke(2f));

        // 이름표
        if (!name.isEmpty()) {
            g2.setFont(Theme.font(Font.BOLD, 12));
            int tw = g2.getFontMetrics().stringWidth(name) + 20;
            g2.setColor(fill);
            g2.fillRect(1, 1, tw, TAG_H);
            g2.setColor(line);
            g2.drawRect(1, 1, tw, TAG_H);
            g2.drawString(name, 11, 1 + TAG_H - 6);
        }

        // 본문 상자
        int by = TAG_H;
        int bh = HEIGHT - TAG_H - 2;
        g2.setColor(fill);
        g2.fillRect(1, by, WIDTH - 3, bh);
        g2.setColor(line);
        g2.drawRect(1, by, WIDTH - 3, bh);

        g2.setFont(textFont());
        FontMetrics fm = g2.getFontMetrics();
        int lineH = fm.getHeight() + 2;
        int y = by + (bh - lineH * lines.size()) / 2 + fm.getAscent();
        g2.setColor(Color.WHITE);
        for (String s : lines) {
            g2.drawString(s, PAD, y);
            y += lineH;
        }
        g2.dispose();
    }
}
