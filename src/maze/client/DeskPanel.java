package maze.client;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Rectangle;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.List;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.Timer;

// 관찰자의 책상
// - 책상 위에 물건(DeskItem)들이 놓여 있다
// - 물건을 클릭하면 책상 위에 크게 펼쳐지고, [내려놓기]를 누르면 다시 책상으로
// - 지금은 한 번에 하나만 펼친다. 펼친 창(openedView)을 물건마다 따로 만들기 때문에
//   나중에 끌어다 놓기 · 여러 개 동시에 펼치기로 늘리기 쉽다
public class DeskPanel extends JPanel {

    private static final long serialVersionUID = 1L;

    private static final Color DESK = new Color(0x3A2C22);        // 책상 바탕 (그림이 생기기 전)
    private static final Color DESK_EDGE = new Color(0x2A1F18);   // 책상 가장자리
    private static final int OPEN_MARGIN = 16;                    // 펼친 창과 책상 가장자리 사이

    private final List<DeskItem> items = new ArrayList<>();
    private JPanel openedView = null;   // 지금 펼쳐진 창 (없으면 null)

    public DeskPanel() {
        setLayout(null);                // 펼친 창은 위치를 직접 정한다
        setBackground(DESK);

        MouseAdapter mouse = new MouseAdapter() {
            // 물건을 클릭하면 펼치기
            @Override
            public void mouseClicked(MouseEvent e) {
                DeskItem item = itemAt(e.getX(), e.getY());
                if (item != null) {
                    open(item);
                }
            }

            // 물건 위에서는 손가락 모양 커서
            @Override
            public void mouseMoved(MouseEvent e) {
                boolean onItem = itemAt(e.getX(), e.getY()) != null;
                setCursor(Cursor.getPredefinedCursor(onItem ? Cursor.HAND_CURSOR : Cursor.DEFAULT_CURSOR));
            }
        };
        addMouseListener(mouse);
        addMouseMotionListener(mouse);

        // 빛나는 물건이 있으면 깜빡이도록 자주 다시 그린다 (없으면 아무 일도 안 함)
        new Timer(60, e -> {
            for (DeskItem item : items) {
                if (item.isGlowing()) {
                    repaint();
                    return;
                }
            }
        }).start();
    }

    // 책상에 물건 올려놓기
    public void addItem(DeskItem item) {
        items.add(item);
        repaint();
    }

    // (x, y)에 있는 물건. 펼친 창이 있으면 책상 물건은 못 누른다
    private DeskItem itemAt(int x, int y) {
        if (openedView != null) {
            return null;
        }
        for (DeskItem item : items) {
            if (item.getBounds().contains(x, y)) {
                return item;
            }
        }
        return null;
    }

    // ---------------- 펼치기 · 내려놓기 ----------------

    // 물건을 책상 위에 크게 펼침
    public void open(DeskItem item) {
        close();    // 지금은 한 번에 하나만

        JPanel view = new JPanel(new BorderLayout());
        view.setBackground(Theme.PANEL);
        view.setBorder(BorderFactory.createLineBorder(Theme.PANEL_BORDER));

        // 위쪽: 물건 이름 + 내려놓기 버튼
        JPanel header = new JPanel(new BorderLayout());
        header.setBackground(Theme.PANEL_HEADER);
        header.setBorder(BorderFactory.createEmptyBorder(4, 10, 4, 4));
        JLabel title = new JLabel(item.getName());
        title.setFont(Theme.font(Font.BOLD, 13));
        title.setForeground(Theme.TEXT);
        JButton closeButton = new JButton("내려놓기");
        closeButton.setFont(Theme.font(Font.PLAIN, 12));
        closeButton.setFocusable(false);     // 눌러도 채팅 입력창 포커스 유지
        closeButton.addActionListener(e -> close());
        header.add(title, BorderLayout.WEST);
        header.add(closeButton, BorderLayout.EAST);

        view.add(header, BorderLayout.NORTH);
        view.add(item.getContent(), BorderLayout.CENTER);

        view.setBounds(OPEN_MARGIN, OPEN_MARGIN,
                getWidth() - OPEN_MARGIN * 2, getHeight() - OPEN_MARGIN * 2);
        add(view);
        openedView = view;
        setCursor(Cursor.getDefaultCursor());
        revalidate();
        repaint();
    }

    // 펼친 물건을 다시 책상에 내려놓음
    public void close() {
        if (openedView == null) {
            return;
        }
        // 내용(지도 등)은 다음에 다시 펼칠 때 쓰도록 떼어 두기만 한다
        openedView.removeAll();
        remove(openedView);
        openedView = null;
        revalidate();
        repaint();
    }

    // ---------------- 그리기 ----------------

    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);    // 책상 바탕색

        // 책상 가장자리
        g.setColor(DESK_EDGE);
        g.drawRect(0, 0, getWidth() - 1, getHeight() - 1);
        g.drawRect(1, 1, getWidth() - 3, getHeight() - 3);

        // 물건을 펼친 동안에는 책상 물건을 그리지 않는다
        // (펼친 창 바깥 여백으로 물건 이름이 삐져나와 보이지 않게)
        if (openedView != null) {
            return;
        }

        // 물건들: 그림이 있으면 그림 + 아래에 이름, 없으면 색 상자 + 가운데 이름
        for (DeskItem item : items) {
            Rectangle r = item.getBounds();

            // 그림자
            g.setColor(new Color(0, 0, 0, 90));
            g.fillRoundRect(r.x + 4, r.y + 5, r.width, r.height, 12, 12);

            // 빛나는 물건: 둘레에 깜빡이는 빛 (약 1.2초 주기로 밝아졌다 어두워짐)
            if (item.isGlowing()) {
                double wave = (Math.sin(System.currentTimeMillis() / 1200.0 * Math.PI * 2) + 1) / 2;
                int alpha = 60 + (int) (140 * wave);
                for (int i = 1; i <= 3; i++) {
                    g.setColor(new Color(0x5A, 0xE0, 0xFF, alpha / i));
                    g.drawRoundRect(r.x - i * 3, r.y - i * 3, r.width + i * 6, r.height + i * 6, 16, 16);
                    g.drawRoundRect(r.x - i * 3 + 1, r.y - i * 3 + 1, r.width + i * 6 - 2, r.height + i * 6 - 2, 16, 16);
                }
            }

            if (item.getImage() != null) {
                g.drawImage(item.getImage(), r.x, r.y, r.width, r.height, null);

                // 이름은 그림을 가리지 않게 아래에 작게
                g.setFont(Theme.font(Font.PLAIN, 12));
                FontMetrics fm = g.getFontMetrics();
                g.setColor(Theme.TEXT_DIM);
                int tx = r.x + (r.width - fm.stringWidth(item.getName())) / 2;
                g.drawString(item.getName(), tx, r.y + r.height + 18);
            } else {
                g.setColor(item.getColor());
                g.fillRoundRect(r.x, r.y, r.width, r.height, 12, 12);
                g.setColor(item.getColor().brighter());
                g.drawRoundRect(r.x, r.y, r.width - 1, r.height - 1, 12, 12);

                g.setFont(Theme.font(Font.BOLD, 13));
                FontMetrics fm = g.getFontMetrics();
                g.setColor(Color.WHITE);
                int tx = r.x + (r.width - fm.stringWidth(item.getName())) / 2;
                int ty = r.y + (r.height + fm.getAscent() - fm.getDescent()) / 2;
                g.drawString(item.getName(), tx, ty);
            }
        }
    }
}
