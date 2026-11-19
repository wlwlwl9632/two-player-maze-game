package maze.client;

import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Color;
import java.awt.FlowLayout;
import java.awt.Font;
import java.util.ArrayList;
import java.util.List;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JPanel;

// 해석의 책 (책상 위 책을 펼치면 보인다)
// 위쪽 탭 버튼 + 아래쪽 내용. CardLayout으로 한 장씩 보여 준다
// 퍼즐 단계에서 문양 · 레버 · 함정 등 탭을 addTab()으로 추가한다
public class BookView extends JPanel {

    private static final long serialVersionUID = 1L;

    private final JPanel tabButtons;
    private final CardLayout tabLayout = new CardLayout();
    private final JPanel tabPages;
    private final List<JButton> tabList = new ArrayList<>();

    public BookView() {
        setLayout(new BorderLayout());
        setBackground(Theme.PANEL);
        setBorder(BorderFactory.createEmptyBorder(10, 12, 12, 12));

        tabButtons = Theme.clear(new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0)));
        tabPages = Theme.clear(new JPanel(tabLayout));
        tabPages.setBorder(BorderFactory.createEmptyBorder(10, 0, 0, 0));
        add(tabButtons, BorderLayout.NORTH);
        add(tabPages, BorderLayout.CENTER);
    }

    // 탭 하나 추가. 새 퍼즐 정보가 생기면 이 메서드만 부르면 된다
    public void addTab(String name, JComponent page) {
        JButton button = new JButton(name);
        button.setFont(Theme.font(Font.BOLD, 12));
        button.setFocusable(false);           // 눌러도 채팅 입력창 포커스 유지
        button.setBorder(BorderFactory.createEmptyBorder(5, 12, 5, 12));
        button.addActionListener(e -> showTab(name));

        tabButtons.add(button);
        tabList.add(button);
        tabPages.add(page, name);

        // 처음 추가한 탭은 바로 보여 주고, 나중에 추가한 탭은 선택 안 된 색으로
        if (tabList.size() == 1) {
            showTab(name);
        } else {
            button.setBackground(Theme.FIELD);
            button.setForeground(Theme.TEXT_DIM);
        }
    }

    // 선택한 탭만 보여 주고, 탭 버튼 색으로 선택 여부 표시
    private void showTab(String name) {
        tabLayout.show(tabPages, name);
        for (JButton b : tabList) {
            boolean selected = b.getText().equals(name);
            b.setBackground(selected ? Theme.ACCENT : Theme.FIELD);
            b.setForeground(selected ? Color.WHITE : Theme.TEXT_DIM);
        }
    }
}
