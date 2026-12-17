package maze.client;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;

import maze.common.Protocol;

// 카드 짝 맞추기의 카드 한 장 그리기 (러너 방 바닥 · 관찰자 카드판이 같이 씀, 지형주)
// 앞면 = 종이색 카드 + 과일 그림(/images/gimmick/cards/과일.png, 128x128 투명) + 이름
// 뒷면 = /images/gimmick/cards/back.png (카드 전체, 96x128)
// 그림 파일이 없으면 임시 그림: 앞면 = 과일 색 동그라미, 뒷면 = 파란 바탕 + 마름모
public class CardFace {

    // Protocol.CARD_FRUITS 순서: 사과 · 바나나 · 포도 · 딸기 · 수박
    private static final Color[] FRUIT_COLORS = {
            new Color(0xE0483E), new Color(0xF2CF3A), new Color(0x8E4FC9),
            new Color(0xF27BA4), new Color(0x3FA34D) };
    // 같은 순서의 그림 파일 이름
    private static final String[] FRUIT_FILES = { "apple", "banana", "grape", "strawberry", "watermelon" };
    private static final String CARD_DIR = "/images/gimmick/cards/";

    private static final Color FRONT = new Color(0xF4EFE4);
    private static final Color BACK = new Color(0x3557A8);
    private static final Color EDGE = new Color(0x1E2B52);

    private CardFace() {
    }

    // (x, y, w, h) 칸 안에 카드 한 장. fruit가 Protocol.CARD_BACK("?")이면 뒷면
    public static void draw(Graphics2D g2, int x, int y, int w, int h, String fruit) {
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        int arc = Math.max(6, w / 6);
        boolean back = fruit == null || fruit.equals(Protocol.CARD_BACK);

        // 뒷면 그림이 있으면 카드 전체에 그리고 끝
        BufferedImage backImg = back ? Theme.loadImage(CARD_DIR + "back.png") : null;
        if (backImg != null) {
            g2.drawImage(backImg, x, y, w, h, null);
            return;
        }

        g2.setColor(back ? BACK : FRONT);
        g2.fillRoundRect(x, y, w, h, arc, arc);
        g2.setStroke(new BasicStroke(1.5f));
        g2.setColor(EDGE);
        g2.drawRoundRect(x, y, w - 1, h - 1, arc, arc);

        if (back) {
            // 뒷면 무늬: 가운데 마름모
            int cx = x + w / 2;
            int cy = y + h / 2;
            int r = Math.min(w, h) / 4;
            g2.setColor(new Color(0x7F9BE0));
            g2.fillPolygon(new int[] { cx, cx + r, cx, cx - r }, new int[] { cy - r, cy, cy + r, cy }, 4);
            return;
        }

        // 앞면: 과일 그림(없으면 과일 색 동그라미) + 아래에 이름
        BufferedImage fruitImg = fruitImage(fruit);
        if (fruitImg != null) {
            int d = Math.min(w, h * 3 / 4) * 4 / 5;
            g2.drawImage(fruitImg, x + (w - d) / 2, y + h / 12, d, d, null);
        } else {
            int d = Math.min(w, h) * 9 / 20;
            g2.setColor(colorOf(fruit));
            g2.fillOval(x + (w - d) / 2, y + h / 8, d, d);
        }
        g2.setColor(new Color(0x3A3326));
        g2.setFont(Theme.font(Font.BOLD, Math.max(10, h / 5)));
        FontMetrics fm = g2.getFontMetrics();
        g2.drawString(fruit, x + (w - fm.stringWidth(fruit)) / 2, y + h - h / 9);
    }

    // 과일 이름 → 그림 (파일이 없거나 모르는 이름이면 null)
    private static BufferedImage fruitImage(String fruit) {
        for (int i = 0; i < Protocol.CARD_FRUITS.length && i < FRUIT_FILES.length; i++) {
            if (Protocol.CARD_FRUITS[i].equals(fruit)) {
                return Theme.loadImage(CARD_DIR + FRUIT_FILES[i] + ".png");
            }
        }
        return null;
    }

    private static Color colorOf(String fruit) {
        for (int i = 0; i < Protocol.CARD_FRUITS.length; i++) {
            if (Protocol.CARD_FRUITS[i].equals(fruit)) {
                return FRUIT_COLORS[i];
            }
        }
        return Color.GRAY;   // 모르는 이름
    }
}
