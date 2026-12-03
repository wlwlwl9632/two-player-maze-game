package maze.client;

import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Color;
import java.awt.Font;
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

// 책 한 권 (해석의 책, 동화책). 진짜 책처럼 한 쪽씩 넘겨 본다
//
//  ┌ 쪽 제목 ───────────────────┐
//  │ 내용 (길면 스크롤)          │
//  └ [◀ 이전]   3 / 8쪽   [다음 ▶] ┘
//
// 쪽 내용은 책 파일(src/book/.../index.txt)에서 읽는다 → BookLoader.
// 쪽을 늘리려면 코드는 그대로 두고 쪽 파일 + 목차 한 줄만 추가하면 된다
public class BookView extends JPanel {

    private static final long serialVersionUID = 1L;

    private final CardLayout pageLayout = new CardLayout();
    private final JPanel pageArea = Theme.clear(new JPanel(pageLayout));
    private final JLabel titleLabel = new JLabel();
    private final JLabel pageLabel = new JLabel("", SwingConstants.CENTER);
    private final JButton prevButton = makeButton("◀ 이전");
    private final JButton nextButton = makeButton("다음 ▶");

    private final List<String> titles = new ArrayList<>();
    private String bookTitle = "";
    private int current = 0;

    // indexPath 예: "/book/guide/index.txt"
    public BookView(String indexPath) {
        setLayout(new BorderLayout());
        setBackground(Theme.PANEL);
        setBorder(BorderFactory.createEmptyBorder(8, 12, 8, 12));

        titleLabel.setFont(Theme.font(Font.BOLD, 15));
        titleLabel.setForeground(Theme.GOLD);
        titleLabel.setBorder(BorderFactory.createEmptyBorder(0, 0, 6, 0));
        add(titleLabel, BorderLayout.NORTH);
        add(pageArea, BorderLayout.CENTER);

        JPanel nav = Theme.clear(new JPanel(new BorderLayout()));
        nav.setBorder(BorderFactory.createEmptyBorder(6, 0, 0, 0));
        pageLabel.setFont(Theme.font(Font.PLAIN, 12));
        pageLabel.setForeground(Theme.TEXT_DIM);
        prevButton.addActionListener(e -> showPage(current - 1));
        nextButton.addActionListener(e -> showPage(current + 1));
        nav.add(prevButton, BorderLayout.WEST);
        nav.add(pageLabel, BorderLayout.CENTER);
        nav.add(nextButton, BorderLayout.EAST);
        add(nav, BorderLayout.SOUTH);

        try {
            BookLoader loader = new BookLoader(indexPath);
            bookTitle = loader.getBookTitle();
            for (BookLoader.Page page : loader.getPages()) {
                addPage(page.title, page.content);
            }
        } catch (IOException e) {
            // 목차를 못 읽어도 게임은 계속 (책에 이유만 보여 줌)
            System.out.println("책 목차 읽기 실패: " + e.getMessage());
            addPage("책을 읽지 못했습니다", Theme.makeText(e.getMessage(), new Color(0xFF7A7A), 12));
        }
        showPage(0);
    }

    // 쪽 하나 추가 (맨 뒤에). 내용이 길면 스크롤된다
    public void addPage(String title, JComponent content) {
        JScrollPane scroll = new JScrollPane(content);
        Theme.styleScrollPane(scroll, Theme.PANEL);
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
        pageLabel.setText((current + 1) + " / " + titles.size() + "쪽");
        prevButton.setEnabled(current > 0);
        nextButton.setEnabled(current < titles.size() - 1);
    }

    private static JButton makeButton(String text) {
        JButton b = new JButton(text);
        b.setFont(Theme.font(Font.BOLD, 12));
        b.setFocusable(false);           // 눌러도 채팅 입력창 포커스 유지
        b.setBackground(Theme.FIELD);
        b.setForeground(Theme.TEXT);
        b.setBorder(BorderFactory.createEmptyBorder(5, 12, 5, 12));
        return b;
    }
}
