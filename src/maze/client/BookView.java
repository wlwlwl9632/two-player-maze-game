package maze.client;

import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Color;
import java.awt.Font;
import java.awt.GradientPaint;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridLayout;
import java.awt.Insets;
import java.awt.RenderingHints;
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
//  │ │ (빈 쪽)  ││ 내용     │ │   왼쪽 쪽은 비워 두고, 오른쪽 쪽에 내용 (길면 스크롤)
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
    private final JLabel titleLabel = new JLabel();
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

    private final List<String> titles = new ArrayList<>();
    private String bookTitle = "";
    private int current = 0;

    // indexPath 예: "/book/guide/index.txt"
    public BookView(String indexPath) {
        // 왼쪽 반 = 빈 쪽, 오른쪽 반 = 내용 쪽. 종이 · 표지는 paintComponent가 그린다
        setLayout(new GridLayout(1, 2, 0, 0));
        setBackground(Theme.PANEL);
        setBorder(BorderFactory.createEmptyBorder(4 + COVER_W, 4 + COVER_W, 4 + COVER_W + 4, 4 + COVER_W));

        JPanel right = Theme.clear(new JPanel(new BorderLayout()));
        right.setBorder(BorderFactory.createEmptyBorder(10, 12, 4, 6));   // 왼쪽은 책등 그림자만큼 더
        add(Theme.clear(new JPanel()));   // 빈 왼쪽 쪽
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
                addPage(page.title, page.content);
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
        JScrollPane scroll = new JScrollPane(content);
        Theme.styleScrollPane(scroll, PAPER, PAPER_EDGE.darker(), new Color(0xE6D6B0));
        scroll.getViewport().setOpaque(false);
        scroll.setOpaque(false);
        // CardLayout은 이름으로 쪽을 찾는다 → 제목이 같은 쪽이 있어도 겹치지 않게 번호를 이름으로
        pageArea.add(scroll, String.valueOf(titles.size()));
        titles.add(title == null ? "" : title);
        showPage(current);   // 쪽 수 표시 갱신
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

        // 제목 없는 쪽(동화책)은 책 제목을 보여 줌
        String title = titles.get(current);
        titleLabel.setText(title.isEmpty() ? bookTitle : title);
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
        g.dispose();
    }
}
