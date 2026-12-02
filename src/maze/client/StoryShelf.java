package maze.client;

import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Color;
import java.awt.FlowLayout;
import java.awt.Font;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JPanel;

import maze.common.DataFile;

// 책상 위 동화책 더미 (기믹 8번 거짓말하는 인형)
// 펼치면 위에 책 고르기 버튼, 아래에 고른 책 (BookView, 쪽 넘기기)
// 동화책 목록은 /book/shelf.txt (한 줄 = 책 한 권의 목차 파일)
public class StoryShelf extends JPanel {

    private static final long serialVersionUID = 1L;

    private final CardLayout bookLayout = new CardLayout();
    private final JPanel bookArea = Theme.clear(new JPanel(bookLayout));
    private final List<JButton> buttons = new ArrayList<>();
    private final List<BookView> books = new ArrayList<>();

    public StoryShelf(String shelfPath) {
        setLayout(new BorderLayout());
        setBackground(Theme.PANEL);

        JPanel choose = Theme.clear(new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0)));
        choose.setBorder(BorderFactory.createEmptyBorder(8, 8, 0, 8));
        add(choose, BorderLayout.NORTH);
        add(bookArea, BorderLayout.CENTER);

        List<String> indexPaths;
        try {
            indexPaths = DataFile.loadLines(shelfPath);
        } catch (IOException e) {
            System.out.println("동화책 목록 읽기 실패: " + e.getMessage());
            add(Theme.makeText(e.getMessage(), new Color(0xFF7A7A), 12), BorderLayout.CENTER);
            return;
        }

        for (String indexPath : indexPaths) {
            BookView book = new BookView(indexPath);
            int number = books.size();
            books.add(book);
            bookArea.add(book, String.valueOf(number));

            String name = book.getBookTitle().isEmpty() ? "동화책 " + (number + 1) : book.getBookTitle();
            JButton b = new JButton(name);
            b.setFont(Theme.font(Font.BOLD, 12));
            b.setFocusable(false);
            b.setBorder(BorderFactory.createEmptyBorder(5, 10, 5, 10));
            b.addActionListener(e -> showBook(number));
            buttons.add(b);
            choose.add(b);
        }
        showBook(0);
    }

    public int getBookCount() {
        return books.size();
    }

    public BookView getBook(int index) {
        return books.get(index);
    }

    // 고른 책만 보여 주고, 버튼 색으로 표시
    public void showBook(int index) {
        if (books.isEmpty()) {
            return;
        }
        bookLayout.show(bookArea, String.valueOf(index));
        for (int i = 0; i < buttons.size(); i++) {
            boolean selected = i == index;
            buttons.get(i).setBackground(selected ? Theme.ACCENT : Theme.FIELD);
            buttons.get(i).setForeground(selected ? Color.WHITE : Theme.TEXT_DIM);
        }
    }
}
