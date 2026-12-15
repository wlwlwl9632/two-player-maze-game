package maze.client;

import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Color;
import java.awt.BasicStroke;
import java.awt.Font;
import java.awt.GradientPaint;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridLayout;
import java.awt.Insets;
import java.awt.RenderingHints;
import java.awt.geom.Area;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.SwingConstants;

// 책 한 권 (해석의 책, 동화책). 펼친 책 모양으로 한 쪽씩 넘겨 본다
//
//  ┌──────── 가죽 표지 ────────┐
//  │ ┌─────────┬┬─────────┐ │
//  │ │          ││ 쪽 제목  │ │
//  │ │ (문양)   ││ 내용     │ │   왼쪽 쪽은 문양 (쪽 파일에 @왼쪽이 있으면 그 내용), 오른쪽 쪽에 내용 (길면 스크롤)
//  │ │          ││ ◀ 3/8 ▶ │ │
//  │ └─────────┴┴─────────┘ │
//  └────────────────────────┘
//
// 쪽 내용은 책 파일(src/book/.../index.txt)에서 읽는다 → BookLoader.
// 쪽을 늘리려면 코드는 그대로 두고 쪽 파일 + 목차 한 줄만 추가하면 된다
public class BookView extends JPanel {

    private static final long serialVersionUID = 1L;

    private final CardLayout pageLayout = new CardLayout();
    private final JPanel pageArea = Theme.clear(new JPanel(pageLayout));
    // 왼쪽 쪽: 쪽마다 내용이 있으면 그 내용, 없으면 빈 칸(문양만 보임). 오른쪽과 같은 번호로 넘김
    private final CardLayout leftLayout = new CardLayout();
    private final JPanel leftArea = Theme.clear(new JPanel(leftLayout));
    private final List<Boolean> hasLeft = new ArrayList<>();
    private final JLabel titleLabel = new JLabel();
    // 왼쪽 쪽에 내용이 있는 쪽은 제목을 왼쪽 쪽 위에 (오른쪽 제목 자리는 비워 두어 양쪽 그림 높이를 맞춤)
    private final JLabel leftTitleLabel = new JLabel(" ");
    private final JLabel pageLabel = new JLabel("", SwingConstants.CENTER);
    private final JButton prevButton = makeButton("◀");
    private final JButton nextButton = makeButton("▶");

    // 펼친 책 색 (BookLoader의 글자 · 표 색도 이 종이에 맞춤)
    static final Color COVER = new Color(0x6B3A22);        // 가죽 표지
    static final Color COVER_EDGE = new Color(0x3E2012);
    static final Color PAPER = new Color(0xF1E4C3);        // 종이
    static final Color PAPER_EDGE = new Color(0xC9B48A);   // 쪽 가장자리 (겹친 종이)
    static final Color INK = new Color(0x3B2A1A);          // 본문 글씨
    static final Color INK_TITLE = new Color(0x7A2E1A);    // 쪽 제목 글씨
    private static final int COVER_W = 10;                 // 표지 두께 (종이 바깥 테두리)
    private static final Color ORNAMENT = new Color(0x9C7A45);   // 왼쪽 쪽 문양 (바랜 금색 잉크)

    private final boolean storyBook;   // 동화책이면 달 · 별 문양, 해석의 책이면 세모 문양 (책상 위 표지와 같은 모양)

    private final List<String> titles = new ArrayList<>();
    private String bookTitle = "";
    private int current = 0;

    // indexPath 예: "/book/guide/index.txt"
    public BookView(String indexPath) {
        storyBook = indexPath.contains("/story");
        // 왼쪽 반 = 빈 쪽, 오른쪽 반 = 내용 쪽. 종이 · 표지는 paintComponent가 그린다
        setLayout(new GridLayout(1, 2, 0, 0));
        setBackground(Theme.PANEL);
        setBorder(BorderFactory.createEmptyBorder(4 + COVER_W, 4 + COVER_W, 4 + COVER_W + 4, 4 + COVER_W));

        JPanel right = Theme.clear(new JPanel(new BorderLayout()));
        right.setBorder(BorderFactory.createEmptyBorder(10, 12, 4, 6));   // 왼쪽은 책등 그림자만큼 더
        // 왼쪽 쪽: 제목 + 내용. 오른쪽 쪽과 같은 위쪽 여백 · 같은 제목 글꼴 → 양쪽 그림이 같은 높이에서 시작
        JPanel left = Theme.clear(new JPanel(new BorderLayout()));
        left.setBorder(BorderFactory.createEmptyBorder(10, 10, 4, 14));   // 오른쪽은 책등 그림자만큼 더
        leftTitleLabel.setFont(Theme.font(Font.BOLD, 15));
        leftTitleLabel.setForeground(INK_TITLE);
        leftTitleLabel.setBorder(BorderFactory.createEmptyBorder(0, 0, 6, 0));
        left.add(leftTitleLabel, BorderLayout.NORTH);
        left.add(leftArea, BorderLayout.CENTER);
        add(left);                        // 왼쪽 쪽 (내용이 없는 쪽은 문양)
        add(right);

        titleLabel.setFont(Theme.font(Font.BOLD, 15));
        titleLabel.setForeground(INK_TITLE);
        titleLabel.setBorder(BorderFactory.createEmptyBorder(0, 0, 6, 0));
        right.add(titleLabel, BorderLayout.NORTH);
        right.add(pageArea, BorderLayout.CENTER);

        JPanel nav = Theme.clear(new JPanel(new BorderLayout()));
        nav.setBorder(BorderFactory.createEmptyBorder(4, 0, 0, 0));
        pageLabel.setFont(Theme.font(Font.PLAIN, 12));
        pageLabel.setForeground(INK);
        prevButton.addActionListener(e -> showPage(current - 1));
        nextButton.addActionListener(e -> showPage(current + 1));
        nav.add(prevButton, BorderLayout.WEST);
        nav.add(pageLabel, BorderLayout.CENTER);
        nav.add(nextButton, BorderLayout.EAST);
        right.add(nav, BorderLayout.SOUTH);

        try {
            BookLoader loader = new BookLoader(indexPath);
            bookTitle = loader.getBookTitle();
            for (BookLoader.Page page : loader.getPages()) {
                addPage(page.title, page.content, page.left);
            }
        } catch (IOException e) {
            // 목차를 못 읽어도 게임은 계속 (책에 이유만 보여 줌)
            System.out.println("책 목차 읽기 실패: " + e.getMessage());
            addPage("책을 읽지 못했습니다", Theme.makeText(e.getMessage(), new Color(0xB03A2E), 12));
        }
        showPage(0);
    }

    // 쪽 하나 추가 (맨 뒤에). 내용이 길면 스크롤된다
    public void addPage(String title, JComponent content) {
        addPage(title, content, null);
    }

    // 왼쪽 쪽 내용(left)도 함께. null이면 왼쪽은 문양
    public void addPage(String title, JComponent content, JComponent left) {
        String name = String.valueOf(titles.size());
        leftArea.add(left == null ? Theme.clear(new JPanel()) : scrollOf(left), name);
        hasLeft.add(left != null);
        pageArea.add(scrollOf(content), name);
        titles.add(title == null ? "" : title);
        showPage(current);   // 쪽 수 표시 갱신
    }

    // 쪽 내용이 길면 스크롤 (종이 색 스크롤 막대)
    private static JScrollPane scrollOf(JComponent content) {
        JScrollPane scroll = new JScrollPane(content);
        Theme.styleScrollPane(scroll, PAPER, PAPER_EDGE.darker(), new Color(0xE6D6B0));
        scroll.getViewport().setOpaque(false);
        scroll.setOpaque(false);
        // CardLayout은 이름으로 쪽을 찾는다 → 제목이 같은 쪽이 있어도 겹치지 않게 번호를 이름으로
        return scroll;
    }

    public String getBookTitle() {
        return bookTitle;
    }

    public int getPageCount() {
        return titles.size();
    }

    public int getCurrentPage() {
        return current;
    }

    // index: 0부터. 범위 밖이면 끝 쪽에 멈춤
    public void showPage(int index) {
        if (titles.isEmpty()) {
            return;
        }
        current = Math.max(0, Math.min(index, titles.size() - 1));
        pageLayout.show(pageArea, String.valueOf(current));
        leftLayout.show(leftArea, String.valueOf(current));
        repaint();   // 왼쪽 문양을 그릴지 다시 정함

        // 제목 없는 쪽(동화책)은 책 제목을 보여 줌
        String title = titles.get(current);
        String shown = title.isEmpty() ? bookTitle : title;
        if (hasLeft.get(current)) {
            leftTitleLabel.setText(shown);
            titleLabel.setText(" ");      // 높이는 그대로 (오른쪽 그림이 왼쪽과 같은 높이에서 시작)
        } else {
            leftTitleLabel.setText(" ");
            titleLabel.setText(shown);
        }
        pageLabel.setText((current + 1) + " / " + titles.size());
        prevButton.setEnabled(current > 0);
        nextButton.setEnabled(current < titles.size() - 1);
    }

    // 쪽 넘기기 버튼: 종이 위의 갈색 화살표 (바탕 없음)
    private static JButton makeButton(String text) {
        JButton b = new JButton(text);
        b.setFont(Theme.font(Font.BOLD, 14));
        b.setFocusable(false);           // 눌러도 채팅 입력창 포커스 유지
        b.setContentAreaFilled(false);
        b.setBorderPainted(false);
        b.setForeground(INK_TITLE);
        b.setBorder(BorderFactory.createEmptyBorder(2, 8, 2, 8));
        return b;
    }

    // 펼친 책: 가죽 표지 → 아래쪽에 겹친 종이 → 왼쪽 · 오른쪽 종이 → 가운데 책등 그림자
    @Override
    protected void paintComponent(Graphics g0) {
        super.paintComponent(g0);    // 바깥 바탕 (패널 색)
        Graphics2D g = (Graphics2D) g0.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        Insets in = getInsets();
        // 종이 영역 = 안쪽 여백 안 (아래 4px은 겹친 종이 두께)
        int px = in.left;
        int py = in.top;
        int pw = getWidth() - in.left - in.right;
        int ph = getHeight() - in.top - in.bottom;
        int mid = px + pw / 2;

        // 표지
        g.setColor(COVER);
        g.fillRoundRect(px - COVER_W, py - COVER_W, pw + COVER_W * 2, ph + COVER_W * 2 + 4, 14, 14);
        g.setColor(COVER_EDGE);
        g.drawRoundRect(px - COVER_W, py - COVER_W, pw + COVER_W * 2 - 1, ph + COVER_W * 2 + 3, 14, 14);

        // 겹친 종이 (아래로 2장 비침)
        for (int i = 2; i >= 1; i--) {
            g.setColor(i == 2 ? PAPER_EDGE.darker() : PAPER_EDGE);
            g.fillRect(px + 2, py + i * 2, pw - 4, ph);
        }

        // 왼쪽 · 오른쪽 종이
        g.setColor(PAPER);
        g.fillRect(px, py, pw, ph);

        // 책등: 가운데로 갈수록 어두워지는 그림자 (양쪽 종이가 접혀 들어가는 느낌)
        int shade = Math.max(12, pw / 14);
        Color dark = new Color(0, 0, 0, 70);
        Color none = new Color(0, 0, 0, 0);
        g.setPaint(new GradientPaint(mid - shade, 0, none, mid, 0, dark));
        g.fillRect(mid - shade, py, shade, ph);
        g.setPaint(new GradientPaint(mid, 0, dark, mid + shade, 0, none));
        g.fillRect(mid, py, shade, ph);
        g.setColor(new Color(0, 0, 0, 90));
        g.drawLine(mid, py, mid, py + ph - 1);

        // 종이 테두리
        g.setColor(PAPER_EDGE);
        g.drawRect(px, py, pw - 1, ph - 1);

        // 왼쪽 쪽 문양 (책등 그림자 바깥쪽에)
        boolean leftContent = !hasLeft.isEmpty() && hasLeft.get(current);
        drawOrnament(g, px, py, pw / 2 - shade / 2, ph, !leftContent);
        g.dispose();
    }

    // 왼쪽 쪽: 두 줄 테두리 + 네 귀퉁이 마름모 + 가운데 문양
    // emblem = false면 아무것도 안 그림 (왼쪽 쪽에 제목 · 내용이 있는 쪽은 오른쪽 쪽처럼 깨끗한 종이)
    private void drawOrnament(Graphics2D g, int x, int y, int w, int h, boolean emblem) {
        if (!emblem) {
            return;
        }
        Color line = new Color(ORNAMENT.getRed(), ORNAMENT.getGreen(), ORNAMENT.getBlue(), 170);
        Color faint = new Color(ORNAMENT.getRed(), ORNAMENT.getGreen(), ORNAMENT.getBlue(), 90);
        int m = 14;
        g.setColor(line);
        g.setStroke(new BasicStroke(1.6f));
        g.drawRect(x + m, y + m, w - m * 2, h - m * 2);
        g.setColor(faint);
        g.setStroke(new BasicStroke(1f));
        g.drawRect(x + m + 5, y + m + 5, w - m * 2 - 10, h - m * 2 - 10);

        // 귀퉁이 마름모
        g.setColor(line);
        int d = 5;
        int[][] corners = { { x + m, y + m }, { x + w - m, y + m }, { x + m, y + h - m }, { x + w - m, y + h - m } };
        for (int[] c : corners) {
            g.fillPolygon(new int[] { c[0], c[0] + d, c[0], c[0] - d }, new int[] { c[1] - d, c[1], c[1] + d, c[1] }, 4);
        }

        // 가운데 문양: 동그라미 두 줄 안에 세모(해석의 책) 또는 달 · 별(동화책)
        int cx = x + w / 2;
        int cy = y + h / 2;
        int r = Math.max(20, Math.min(w, h) / 4);
        g.setColor(line);
        g.setStroke(new BasicStroke(1.8f));
        g.drawOval(cx - r, cy - r, r * 2, r * 2);
        g.setColor(faint);
        g.setStroke(new BasicStroke(1f));
        g.drawOval(cx - r - 6, cy - r - 6, r * 2 + 12, r * 2 + 12);

        g.setColor(line);
        if (storyBook) {
            // 초승달: 큰 원에서 오른쪽으로 비킨 원을 뺀 모양
            int mr = r * 3 / 5;
            Area moon = new Area(new Ellipse2D.Double(cx - mr - r / 6.0, cy - mr, mr * 2, mr * 2));
            moon.subtract(new Area(new Ellipse2D.Double(cx - mr + r / 6.0 + mr / 3.0, cy - mr - mr / 5.0, mr * 2, mr * 2)));
            g.fill(moon);
            g.fill(star(cx + r * 0.45, cy - r * 0.35, r * 0.18));
            g.fill(star(cx + r * 0.25, cy + r * 0.35, r * 0.12));
        } else {
            // 세모 + 안쪽 세모 + 가운데 점 (책상 위 해석의 책 표지 문양)
            int t = r * 7 / 10;
            int[] xs = { cx, cx + t * 87 / 100, cx - t * 87 / 100 };
            int[] ys = { cy - t, cy + t / 2, cy + t / 2 };
            g.setStroke(new BasicStroke(2f));
            g.drawPolygon(xs, ys, 3);
            int u = t / 2;
            g.setStroke(new BasicStroke(1.2f));
            g.drawPolygon(new int[] { cx, cx + u * 87 / 100, cx - u * 87 / 100 },
                    new int[] { cy - u + t / 6, cy + u / 2 + t / 6, cy + u / 2 + t / 6 }, 3);
            g.fillOval(cx - 2, cy + t / 6 - 2, 5, 5);
        }
    }

    // 별 모양 (꼭짓점 5개)
    private static Path2D star(double cx, double cy, double r) {
        Path2D p = new Path2D.Double();
        for (int i = 0; i < 10; i++) {
            double a = -Math.PI / 2 + i * Math.PI / 5;
            double rr = (i % 2 == 0) ? r : r * 0.45;
            double px = cx + Math.cos(a) * rr;
            double py = cy + Math.sin(a) * rr;
            if (i == 0) {
                p.moveTo(px, py);
            } else {
                p.lineTo(px, py);
            }
        }
        p.closePath();
        return p;
    }
}
