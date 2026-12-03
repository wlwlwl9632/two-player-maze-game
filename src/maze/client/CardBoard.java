package maze.client;

import java.awt.BorderLayout;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;

import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;

import maze.common.Protocol;

// 관찰자 책상의 "카드판" (카드 짝 맞추기, 지형주)
// - 러너 방의 카드 10장과 같은 배치 (2줄 × 5칸, 번호는 윗줄 0~4 · 아랫줄 5~9)
// - 서버가 보내는 CARD:차례:카드10장:남은기회 를 그대로 그린다
// - 관찰자 차례에만 뒷면 카드를 클릭할 수 있다 → OBS:CARD:번호 (판정은 서버)
public class CardBoard extends JPanel {

    private static final long serialVersionUID = 1L;

    private static final int COLS = 5;
    private static final int ROWS = 2;
    private static final int GAP = 12;

    private final JLabel status = new JLabel();
    private final Cards cardsView = new Cards();
    private NetworkClient network;      // ClientView가 넣어 줌 (없으면 클릭해도 안 보냄)

    private String turn = null;         // 지금 차례 (카드 방이 아니면 null)
    private String[] cards = null;      // 카드 10장 (뒷면은 ?)
    private boolean sent = false;       // 이번 차례에 이미 한 장 골라 보냄 (서버 답을 기다리는 중)

    public CardBoard() {
        super(new BorderLayout());
        setBackground(Theme.PANEL);
        status.setFont(Theme.font(Font.BOLD, 13));
        status.setForeground(Theme.TEXT);
        status.setBorder(BorderFactory.createEmptyBorder(8, 14, 4, 14));
        add(status, BorderLayout.NORTH);
        add(cardsView, BorderLayout.CENTER);
        setState("");
    }

    public void setNetwork(NetworkClient network) {
        this.network = network;
    }

    // 지금 차례 (Protocol.CARD_SHOW · RUNNER · OBSERVER · CARD_WAIT · CARD_DONE). 카드 방이 아니면 null
    public String getTurn() {
        return turn;
    }

    // 서버의 CARD: 뒷부분 ("차례:카드10장:남은기회"). 빈 글이면 지움 (카드 방이 아님)
    public void setState(String data) {
        String[] parts = data.split(":");
        if (parts.length != 3 || parts[1].split(",").length != COLS * ROWS) {
            turn = null;
            cards = null;
            status.setText("러너가 카드 방에 들어오면 여기에 카드가 놓입니다.");
        } else {
            turn = parts[0];
            cards = parts[1].split(",");
            status.setText(statusText(turn) + "     남은 기회 " + parts[2] + "번");
        }
        sent = false;
        cardsView.repaint();
    }

    private String statusText(String turn) {
        if (turn.equals(Protocol.CARD_SHOW)) {
            return "카드를 외우세요!";
        } else if (turn.equals(Protocol.RUNNER)) {
            return "러너 차례 — 러너가 한 장을 뒤집습니다";
        } else if (turn.equals(Protocol.OBSERVER)) {
            return "내 차례 — 러너가 뒤집은 카드의 짝을 클릭하세요";
        } else if (turn.equals(Protocol.CARD_WAIT)) {
            return "짝이 아닙니다…";
        } else if (turn.equals(Protocol.CARD_DONE)) {
            return "짝을 모두 찾았습니다!";
        }
        return "";
    }

    // 지금 클릭할 수 있는지 (관찰자 차례 · 아직 안 골랐음)
    private boolean canPick() {
        return cards != null && Protocol.OBSERVER.equals(turn) && !sent && network != null;
    }

    // ---------------- 카드 10장 그리기 · 클릭 ----------------

    private class Cards extends JComponent {

        private static final long serialVersionUID = 1L;

        Cards() {
            setPreferredSize(new Dimension(420, 260));
            MouseAdapter mouse = new MouseAdapter() {
                @Override
                public void mouseClicked(MouseEvent e) {
                    int i = indexAt(e.getX(), e.getY());
                    if (i < 0 || !canPick() || !cards[i].equals(Protocol.CARD_BACK)) {
                        return;     // 차례가 아님 · 이미 앞면인 카드 (서버도 다시 확인한다)
                    }
                    sent = true;
                    network.send(Protocol.OBS + Protocol.CARD_PICK + i);
                    setCursor(Cursor.getDefaultCursor());
                }

                @Override
                public void mouseMoved(MouseEvent e) {
                    int i = indexAt(e.getX(), e.getY());
                    boolean ok = i >= 0 && canPick() && cards[i].equals(Protocol.CARD_BACK);
                    setCursor(Cursor.getPredefinedCursor(ok ? Cursor.HAND_CURSOR : Cursor.DEFAULT_CURSOR));
                }
            };
            addMouseListener(mouse);
            addMouseMotionListener(mouse);
        }

        // 카드 한 장의 크기 (창 크기에 맞춤, 세로로 조금 긴 카드)
        private int cardW() {
            int byW = (getWidth() - GAP * (COLS + 1)) / COLS;
            int byH = ((getHeight() - GAP * (ROWS + 1)) / ROWS) * 3 / 4;
            return Math.max(20, Math.min(byW, byH));
        }

        private int cardH() {
            return cardW() * 4 / 3;
        }

        private int left() {
            return (getWidth() - (cardW() * COLS + GAP * (COLS - 1))) / 2;
        }

        private int top() {
            return (getHeight() - (cardH() * ROWS + GAP * (ROWS - 1))) / 2;
        }

        // (px, py)에 있는 카드 번호 (없으면 -1)
        private int indexAt(int px, int py) {
            if (cards == null) {
                return -1;
            }
            for (int i = 0; i < COLS * ROWS; i++) {
                int x = left() + (i % COLS) * (cardW() + GAP);
                int y = top() + (i / COLS) * (cardH() + GAP);
                if (px >= x && px < x + cardW() && py >= y && py < y + cardH()) {
                    return i;
                }
            }
            return -1;
        }

        @Override
        protected void paintComponent(Graphics g) {
            if (cards == null) {
                return;
            }
            Graphics2D g2 = (Graphics2D) g.create();
            for (int i = 0; i < COLS * ROWS; i++) {
                int x = left() + (i % COLS) * (cardW() + GAP);
                int y = top() + (i / COLS) * (cardH() + GAP);
                CardFace.draw(g2, x, y, cardW(), cardH(), cards[i]);
            }
            g2.dispose();
        }
    }
}
