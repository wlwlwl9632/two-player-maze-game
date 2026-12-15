package maze.client;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.GradientPaint;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.geom.Rectangle2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.util.List;

import javax.swing.JComponent;

// 해석의 책 그림 쪽들 (표 대신 그림으로)
//   @가격 /data/prices.txt 1-6         가격 전단지: 물건 그림 + 가격표 (3칸 x 2줄)
//   @할인 /data/discounts.txt 1-2      세일 전단지: 물건 그림 + 물건 그림 → 원래 값(줄 긋기) · 묶음 가격
//   @전구 네모                          큰 전구 그림 (네모 · 원 · 타원)
//   @전선 /data/bomb_square.txt 네모    색 전구 → 같은 줄의 색 전선 (가위) 5줄
// 데이터 파일은 서버와 같은 파일이라 칸은 그대로 두고, 그리는 방법만 바꾼다
class BookPictures {

    private static final Color FLYER = new Color(0xFFF4C2);       // 전단지 종이 (밝은 노랑)
    private static final Color FLYER_EDGE = new Color(0xE0B84A);
    private static final Color RED = new Color(0xD8392B);          // 전단지 빨강 (띠 · 가격표)
    private static final Color RED_DARK = new Color(0x9E2318);
    private static final Color INK = BookView.INK;

    // "5000" → "5,000원"
    static String won(int price) {
        return String.format("%,d원", price);
    }

    static int parsePrice(String s) {
        try {
            return Integer.parseInt(s.strip());
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    // 물건 그림. 그림이 없으면 null (그 자리에 이름을 대신 씀)
    static BufferedImage itemImage(String item) {
        return Theme.loadImage(RunnerMapView.itemImagePath(item));
    }

    // 물건 그림을 상자(w x h) 가운데에 비율 그대로. 그림이 없으면 이름 글자
    static void drawItem(Graphics2D g, String item, int x, int y, int w, int h) {
        BufferedImage img = itemImage(item);
        if (img != null) {
            double s = Math.min((double) w / img.getWidth(), (double) h / img.getHeight());
            int dw = (int) (img.getWidth() * s);
            int dh = (int) (img.getHeight() * s);
            g.drawImage(img, x + (w - dw) / 2, y + (h - dh) / 2, dw, dh, null);
        } else {
            g.setColor(INK);
            g.setFont(Theme.font(Font.BOLD, 11));
            FontMetrics fm = g.getFontMetrics();
            g.drawString(item, x + (w - fm.stringWidth(item)) / 2, y + h / 2 + fm.getAscent() / 2);
        }
    }

    // 그림 크기: 너비는 쪽 너비에 맞춰 늘어나고(최소 w), 높이는 h로 고정
    static void fixSize(JComponent c, int w, int h) {
        c.setPreferredSize(new Dimension(w, h));
        c.setMinimumSize(new Dimension(w, h));
        c.setMaximumSize(new Dimension(Integer.MAX_VALUE, h));
    }

    static Graphics2D smooth(Graphics g0) {
        Graphics2D g = (Graphics2D) g0.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        return g;
    }

    // 전단지 바탕: 노란 종이 + 빨간 머리띠 글씨. 머리띠 높이를 돌려줌
    static int drawFlyer(Graphics2D g, int w, int h, String banner) {
        g.setColor(FLYER);
        g.fillRoundRect(0, 0, w - 1, h - 1, 10, 10);
        g.setColor(FLYER_EDGE);
        g.setStroke(new BasicStroke(1.5f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_ROUND, 1f, new float[] { 5, 3 }, 0));
        g.drawRoundRect(3, 3, w - 7, h - 7, 8, 8);
        g.setStroke(new BasicStroke(1f));

        int bh = 22;
        g.setColor(RED);
        g.fillRoundRect(8, 8, w - 16, bh, 6, 6);
        g.setColor(Color.WHITE);
        g.setFont(Theme.font(Font.BOLD, 13));
        FontMetrics fm = g.getFontMetrics();
        g.drawString(banner, (w - fm.stringWidth(banner)) / 2, 8 + (bh + fm.getAscent()) / 2 - 2);
        return 8 + bh;
    }

    // 빨간 가격표 (가운데 cx, 위 y)
    static void drawPriceTag(Graphics2D g, String text, int cx, int y, int size) {
        g.setFont(Theme.font(Font.BOLD, size));
        FontMetrics fm = g.getFontMetrics();
        int tw = fm.stringWidth(text) + 10;
        int th = fm.getHeight() + 2;
        g.setColor(RED);
        g.fillRoundRect(cx - tw / 2, y, tw, th, 8, 8);
        g.setColor(RED_DARK);
        g.drawRoundRect(cx - tw / 2, y, tw, th, 8, 8);
        g.setColor(Color.WHITE);
        g.drawString(text, cx - fm.stringWidth(text) / 2, y + fm.getAscent() + 1);
    }

    // rows에서 "1-6" 범위(1부터, 끝 포함)만. 범위가 없거나 잘못되면 전부
    static List<String[]> range(List<String[]> rows, String spec) {
        if (spec == null || !spec.matches("\\d+-\\d+")) {
            return rows;
        }
        String[] p = spec.split("-");
        int from = Math.max(1, Integer.parseInt(p[0]));
        int to = Math.min(rows.size(), Integer.parseInt(p[1]));
        return from > to ? rows.subList(0, 0) : rows.subList(from - 1, to);
    }

    // ---------------- 가격 전단지 ----------------

    static class PriceFlyer extends JComponent {

        private static final long serialVersionUID = 1L;
        private static final int COLS = 3;
        private static final int CELL_H = 84;
        private static final int PIC = 48;

        private final List<String[]> items;   // {물건, 가격}

        PriceFlyer(List<String[]> items) {
            this.items = items;
            int rows = (items.size() + COLS - 1) / COLS;
            fixSize(this, 160, 36 + rows * CELL_H + 4);
        }

        @Override
        protected void paintComponent(Graphics g0) {
            Graphics2D g = smooth(g0);
            int W = getWidth();
            int top = drawFlyer(g, W, getHeight(), "★ 오늘의 가격 ★") + 6;
            int cellW = (W - 12) / COLS;
            for (int i = 0; i < items.size(); i++) {
                int x = 6 + (i % COLS) * cellW;
                int y = top + (i / COLS) * CELL_H;
                // 물건 자리: 흰 동그라미 받침 위에 그림
                g.setColor(new Color(255, 255, 255, 170));
                g.fillOval(x + (cellW - PIC - 6) / 2, y, PIC + 6, PIC + 6);
                drawItem(g, items.get(i)[0], x + (cellW - PIC) / 2, y + 3, PIC, PIC);
                drawPriceTag(g, won(parsePrice(items.get(i)[1])), x + cellW / 2, y + PIC + 10, 11);
            }
            g.dispose();
        }
    }

    // ---------------- 세일 전단지 ----------------

    static class SaleFlyer extends JComponent {

        private static final long serialVersionUID = 1L;
        private static final int ROW_H = 84;
        private static final int PIC = 36;

        private final List<String[]> bundles;      // {물건1+물건2, 묶음 가격}
        private final List<String[]> prices;       // {물건, 가격} — 원래 값(줄 긋기) 계산용

        SaleFlyer(List<String[]> bundles, List<String[]> prices) {
            this.bundles = bundles;
            this.prices = prices;
            fixSize(this, 160, 36 + bundles.size() * ROW_H + 2);
        }

        private int priceOf(String item) {
            for (String[] p : prices) {
                if (p[0].equals(item)) {
                    return parsePrice(p[1]);
                }
            }
            return 0;
        }

        @Override
        protected void paintComponent(Graphics g0) {
            Graphics2D g = smooth(g0);
            int W = getWidth();
            int top = drawFlyer(g, W, getHeight(), "SALE 같이 사면 할인!") + 6;
            for (int i = 0; i < bundles.size(); i++) {
                String[] pair = bundles.get(i)[0].split("\\+");
                int bundle = parsePrice(bundles.get(i)[1]);
                int y = top + i * ROW_H;

                // 쿠폰 칸 (흰 바탕 + 빨간 점선)
                g.setColor(Color.WHITE);
                g.fillRoundRect(10, y, W - 20, ROW_H - 8, 10, 10);
                g.setColor(RED);
                g.setStroke(new BasicStroke(1.4f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_ROUND, 1f, new float[] { 4, 3 }, 0));
                g.drawRoundRect(10, y, W - 20, ROW_H - 8, 10, 10);
                g.setStroke(new BasicStroke(1f));

                // 물건 + 물건
                int cx = W / 2;
                drawItem(g, pair[0].strip(), cx - 14 - PIC, y + 4, PIC, PIC);
                if (pair.length > 1) {
                    drawItem(g, pair[1].strip(), cx + 14, y + 4, PIC, PIC);
                }
                g.setColor(RED);
                g.setFont(Theme.font(Font.BOLD, 20));
                FontMetrics fm = g.getFontMetrics();
                g.drawString("+", cx - fm.stringWidth("+") / 2, y + 4 + PIC / 2 + fm.getAscent() / 2 - 2);

                // 원래 값 (줄 긋기) → 묶음 가격
                int original = 0;
                for (String item : pair) {
                    original += priceOf(item.strip());
                }
                int ty = y + PIC + 10;
                String before = won(original);
                g.setFont(Theme.font(Font.PLAIN, 11));
                fm = g.getFontMetrics();
                int bw = fm.stringWidth(before);
                int bx = 18;
                g.setColor(new Color(0x8A7A66));
                g.drawString(before, bx, ty + 14);
                g.drawLine(bx - 1, ty + 10, bx + bw + 1, ty + 10);
                g.setColor(RED);
                g.drawString("▶", bx + bw + 5, ty + 14);
                drawPriceTag(g, won(bundle), (bx + bw + 18 + W - 12) / 2, ty, 13);
            }
            g.dispose();
        }
    }

    // ---------------- 전구 · 전선 ----------------

    // 전구 유리 모양 (네모 = 정사각형, 원 = 동그라미, 타원 = 가로로 길쭉). 폭탄 창(BombView)과 같은 모양
    static Shape bulbShape(String shape, double cx, double cy, double size) {
        if (shape.equals("네모")) {
            return new RoundRectangle2D.Double(cx - size / 2, cy - size / 2, size, size, size / 8, size / 8);
        }
        if (shape.equals("원")) {
            return new Ellipse2D.Double(cx - size / 2, cy - size / 2, size, size);
        }
        return new Ellipse2D.Double(cx - size, cy - size / 4 - 2, size * 2, size / 2 + 4);   // 타원
    }

    // 전구 하나: 유리(색) + 하이라이트 + 테두리
    static void drawBulb(Graphics2D g, String shape, double cx, double cy, double size, Color glass) {
        Shape s = bulbShape(shape, cx, cy, size);
        Rectangle2D b = s.getBounds2D();
        g.setPaint(new GradientPaint((float) b.getX(), (float) b.getY(), glass.brighter(),
                (float) b.getMaxX(), (float) b.getMaxY(), glass.darker()));
        g.fill(s);
        // 반짝이는 하이라이트
        g.setColor(new Color(255, 255, 255, 150));
        g.fill(new Ellipse2D.Double(b.getX() + b.getWidth() * 0.15, b.getY() + b.getHeight() * 0.12,
                b.getWidth() * 0.28, b.getHeight() * 0.22));
        g.setColor(new Color(0x3B2A1A));
        g.setStroke(new BasicStroke((float) Math.max(1.5, size / 22)));
        g.draw(s);
        g.setStroke(new BasicStroke(1f));
    }

    // 큰 전구 그림 (왼쪽 쪽): 노란 빛 + 전구 + 아래 나사 받침
    static class BulbPicture extends JComponent {

        private static final long serialVersionUID = 1L;
        private static final int H = 200;

        private final String shape;

        BulbPicture(String shape) {
            this.shape = shape;
            fixSize(this, 150, H);
        }

        @Override
        protected void paintComponent(Graphics g0) {
            Graphics2D g = smooth(g0);
            double cx = getWidth() / 2.0;
            double cy = 88;
            double size = shape.equals("타원") ? 62 : 96;

            // 빛 (여러 겹 동그라미)
            for (int i = 5; i >= 1; i--) {
                g.setColor(new Color(255, 214, 90, 22));
                double r = 40 + i * 12;
                g.fill(new Ellipse2D.Double(cx - r, cy - r, r * 2, r * 2));
            }
            // 빛줄기
            g.setColor(new Color(0xE0A82E));
            g.setStroke(new BasicStroke(2.4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            for (int i = 0; i < 8; i++) {
                double a = Math.PI / 8 + i * Math.PI / 4;
                double r1 = 74;
                double r2 = 86;
                g.drawLine((int) (cx + Math.cos(a) * r1), (int) (cy + Math.sin(a) * r1),
                        (int) (cx + Math.cos(a) * r2), (int) (cy + Math.sin(a) * r2));
            }

            drawBulbWithBase(g, shape, cx, cy, size, new Color(0xFFF2B0));
            g.dispose();
        }
    }

    // 전구 + 아래 나사 받침. 책 큰 전구와 러너 폭탄 창(BombView)이 같이 쓴다 → 두 화면의 전구가 똑같이 보임
    static void drawBulbWithBase(Graphics2D g, String shape, double cx, double cy, double size, Color glass) {
        Rectangle2D b = bulbShape(shape, cx, cy, size).getBounds2D();
        double k = shape.equals("타원") ? size / 62.0 : size / 96.0;   // 큰 전구(96 · 타원 62) 기준 비율
        int bw = (int) Math.round(30 * k);
        int bh = (int) Math.round(26 * k);
        int by = (int) b.getMaxY() - 2;
        int x = (int) Math.round(cx - bw / 2.0);
        g.setColor(new Color(0x9A9A9A));
        g.fillRoundRect(x, by, bw, bh, 6, 6);
        g.setColor(new Color(0x5E5E5E));
        g.setStroke(new BasicStroke((float) Math.max(1, 1.5 * k)));
        for (int i = 1; i <= 3; i++) {
            int ly = by + (int) Math.round(i * 6 * k);
            g.drawLine(x, ly, x + bw, ly + (int) Math.round(2 * k));
        }
        g.drawRoundRect(x, by, bw, bh, 6, 6);
        g.setColor(new Color(0x3B3B3B));
        int tw = (int) Math.round(14 * k);
        g.fillRoundRect((int) Math.round(cx - tw / 2.0), by + bh, tw, Math.max(3, (int) Math.round(6 * k)), 4, 4);
        g.setStroke(new BasicStroke(1f));
        drawBulb(g, shape, cx, cy, size, glass);
    }

    // 전구 색 → 자를 전선: 한 줄에 색 전구 · 화살표 · 색 전선(가위로 자르는 곳 표시)
    static class WirePicture extends JComponent {

        private static final long serialVersionUID = 1L;
        private static final int ROW_H = 40;

        private final List<String[]> rows;   // {전구 색, 자를 전선 색}
        private final String shape;
        private final BufferedImage scissors = Theme.loadImage(RunnerMapView.itemImagePath("가위"));

        WirePicture(List<String[]> rows, String shape) {
            this.rows = rows;
            this.shape = shape;
            fixSize(this, 160, rows.size() * ROW_H + 8);
        }

        @Override
        protected void paintComponent(Graphics g0) {
            Graphics2D g = smooth(g0);
            int W = getWidth();
            for (int i = 0; i < rows.size(); i++) {
                int cy = 4 + i * ROW_H + ROW_H / 2;
                // 줄 바탕 (번갈아 옅게)
                g.setColor(i % 2 == 0 ? new Color(0xF7ECD0) : new Color(0xEFE0BA));
                g.fillRoundRect(0, cy - ROW_H / 2 + 2, W - 1, ROW_H - 4, 10, 10);

                // 색 전구
                double size = shape.equals("타원") ? 15 : 22;
                drawBulbWithBase(g, shape, 24, cy - 4, size, BookLoader.colorOf(rows.get(i)[0]));

                // 화살표
                g.setColor(new Color(0x7A5A3A));
                g.setStroke(new BasicStroke(2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g.drawLine(48, cy, 66, cy);
                g.fillPolygon(new int[] { 72, 64, 64 }, new int[] { cy, cy - 5, cy + 5 }, 3);

                // 전선: 굵은 물결선 (검은 테두리 + 색)
                Path2D wire = new Path2D.Double();
                int x0 = 80;
                int x1 = W - 10;
                wire.moveTo(x0, cy);
                for (int x = x0; x <= x1; x += 2) {
                    wire.lineTo(x, cy + Math.sin((x - x0) / 8.0) * 3);
                }
                g.setColor(new Color(0x2A2A2A));
                g.setStroke(new BasicStroke(9f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g.draw(wire);
                g.setColor(BookLoader.colorOf(rows.get(i)[1]));
                g.setStroke(new BasicStroke(6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g.draw(wire);
                g.setStroke(new BasicStroke(1f));

                // 가위 (전선 가운데를 자르는 곳)
                int sx = (x0 + x1) / 2 - 13;
                g.setColor(new Color(255, 255, 255, 220));
                g.fillOval(sx + 1, cy - 14, 24, 24);
                g.setColor(new Color(0x7A5A3A));
                g.drawOval(sx + 1, cy - 14, 24, 24);
                if (scissors != null) {
                    g.drawImage(scissors, sx + 3, cy - 11, 20, 18, null);
                } else {
                    g.setColor(INK);
                    g.setFont(Theme.font(Font.BOLD, 16));
                    g.drawString("✂", sx + 4, cy + 6);
                }
            }
            g.dispose();
        }
    }
}
