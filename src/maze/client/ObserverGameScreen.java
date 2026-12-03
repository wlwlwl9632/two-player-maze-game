package maze.client;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.GridBagLayout;
import java.awt.Rectangle;

import javax.swing.BorderFactory;
import javax.swing.JPanel;
import javax.swing.JTextArea;

// 관찰자 게임 화면
//
// ┌──────────── 책상 ────────────┐ ┌─ 러너 체력 ─┐
// │  물건을 클릭하면 펼쳐진다      │ ├─ 안내 ──────┤
// │ [핸드폰]   [해석의 책]         │ │            │
// └──────────────────────────────┘ │            │
// ┌──────────── 채팅 ────────────┐ │            │
// └──────────────────────────────┘ └────────────┘
//
// 크기와 여백, 채팅 위치는 러너 화면(RunnerGameScreen)과 같게 맞췄다
public class ObserverGameScreen extends JPanel {

    private static final long serialVersionUID = 1L;

    public static final int WIDTH = 784;
    public static final int HEIGHT = 620;

    private static final int MARGIN = 12;
    private static final int GAP = 12;
    private static final int SIDE_W = 252;
    private static final int BOTTOM_H = 198;
    private static final int HP_H = 80;

    // 핸드폰 안 지도 크기 (펼친 창 안에 들어가는 크기)
    private static final int PHONE_MAP_W = 440;
    private static final int PHONE_MAP_H = 290;

    private final DeskPanel desk = new DeskPanel();
    private final ObserverMapView mapView;
    private final BookView book = new BookView("/book/guide/index.txt");
    private final PosterView poster = new PosterView();
    private final HpView hpView = new HpView();

    public ObserverGameScreen(ChatPanel chatPanel) {
        setLayout(null);
        setPreferredSize(new Dimension(WIDTH, HEIGHT));
        setBackground(Theme.BACKGROUND);

        int deskW = WIDTH - MARGIN * 2 - GAP - SIDE_W;    // 496
        int deskH = HEIGHT - MARGIN * 2 - GAP - BOTTOM_H; // 386
        int sideX = MARGIN + deskW + GAP;
        int bottomY = MARGIN + deskH + GAP;

        // ---- 책상 위 물건들 ----

        // 핸드폰: 러너가 가 본 방과 지금 있는 방 (방 단위 지도)
        mapView = new ObserverMapView(PHONE_MAP_W, PHONE_MAP_H);
        desk.addItem(new DeskItem("핸드폰",
                new Rectangle(28, 236, 84, 124), new Color(0x30343F),
                "/images/desk/phone.png", makePhoneContent()));

        // 해석의 책: 러너가 알려 준 힌트 풀기 (쪽은 src/book/guide/index.txt에서 읽음)
        desk.addItem(new DeskItem("해석의 책",
                new Rectangle(176, 96, 156, 112), new Color(0x6B2E2E),
                "/images/desk/book.png", book));

        // 현상수배 포스터 (기믹 11번. 그림은 WANTED 메시지로 바뀜)
        desk.addItem(new DeskItem("현상수배",
                new Rectangle(380, 36, 84, 112), new Color(0xB89B62),
                "/images/desk/poster.png", poster));

        // 동화책 더미 (기믹 8번. 책 목록은 src/book/shelf.txt)
        desk.addItem(new DeskItem("동화책",
                new Rectangle(176, 252, 132, 84), new Color(0x2E5B6B),
                "/images/desk/storybooks.png", new StoryShelf("/book/shelf.txt")));

        // 새 물건(쪽지 등)은 여기에 desk.addItem(...) 한 줄을 추가하면 된다
        // (비워 둔 자리: 카드판(기믹 7번) ≈ new Rectangle(360, 232, 110, 96))

        desk.setBounds(MARGIN, MARGIN, deskW, deskH);
        add(desk);
        // 카드판 (카드 짝 맞추기). 러너가 카드 방에 들어오면 저절로 펼쳐진다 (onCard)
        cardItem = new DeskItem("카드판", new Rectangle(360, 232, 110, 96), new Color(0x2F5D3A), cardBoard);
        desk.addItem(cardItem);

        // ---- 오른쪽 ----

        // 러너 체력 (항상 보임)
        CardPanel hpCard = new CardPanel("러너 체력");
        JPanel hpRow = Theme.clear(new JPanel(new BorderLayout()));
        hpRow.add(hpView, BorderLayout.WEST);
        hpCard.add(hpRow, BorderLayout.CENTER);
        hpCard.setBounds(sideX, MARGIN, SIDE_W, HP_H);
        add(hpCard);

        // 안내
        CardPanel guideCard = new CardPanel("안내");
        guideCard.add(Theme.makeText(
                "책상 위 물건을 클릭하면 펼쳐집니다.\n"
                + "[내려놓기]를 누르면 다시 책상에 놓입니다.\n\n"
                + "· 핸드폰 : 러너가 어디쯤 있는지\n"
                + "· 해석의 책 : 러너가 알려 준 힌트 풀기\n\n"
                + "채팅으로 러너에게 길과 답을 알려 주세요.",
                Theme.TEXT, 12), BorderLayout.CENTER);
        int guideY = MARGIN + HP_H + GAP;
        guideCard.setBounds(sideX, guideY, SIDE_W, HEIGHT - MARGIN - guideY);
        add(guideCard);

        // ---- 채팅 (러너 화면과 같은 위치) ----
        chatPanel.setBounds(MARGIN, bottomY, deskW, BOTTOM_H);
        chatPanel.setVisible(true);
        add(chatPanel);
    }

    // 핸드폰을 펼쳤을 때 보이는 내용: 지도 + 아래 설명 한 줄
    private JPanel makePhoneContent() {
        JPanel phone = new JPanel(new BorderLayout());
        phone.setBackground(Theme.PANEL);

        // 지도는 정해 둔 크기 그대로 가운데에 (GridBagLayout은 가운데 정렬)
        JPanel center = Theme.clear(new JPanel(new GridBagLayout()));
        center.add(mapView);
        phone.add(center, BorderLayout.CENTER);

        JTextArea legend = Theme.makeText(
                "주황 : 러너가 지금 있는 방   ·   회색 : 가 본 방",
                Theme.TEXT_DIM, 11);
        legend.setBorder(BorderFactory.createEmptyBorder(0, 12, 8, 12));
        phone.add(legend, BorderLayout.SOUTH);
        return phone;
    }

    @Override
    protected void paintComponent(Graphics g) {
        g.setColor(Theme.BACKGROUND);
        g.fillRect(0, 0, getWidth(), getHeight());
    }

    // 책 (퍼즐 단계에서 탭을 추가할 때 사용)
    public BookView getBook() {
        return book;
    }

    // ---- 카드판 (카드 짝 맞추기, 지형주) ----
    private final CardBoard cardBoard = new CardBoard();
    private DeskItem cardItem;

    // 카드판에서 고른 카드를 서버로 보낼 때 쓴다 (ClientView가 넣어 줌)
    public void setNetwork(NetworkClient network) {
        cardBoard.setNetwork(network);
    }

    // CARD: 뒷부분 ("차례:카드10장:남은기회"). 빈 글이면 카드판을 비움 (러너가 카드 방을 나감)
    // 5초 공개가 시작될 때 (카드 방에 막 들어옴 · 실패 후 다시 섞음) 카드판을 펼쳐서 공개를 놓치지 않게
    public void onCard(String data) {
        boolean wasShowing = maze.common.Protocol.CARD_SHOW.equals(cardBoard.getTurn());
        cardBoard.setState(data);
        if (!wasShowing && maze.common.Protocol.CARD_SHOW.equals(cardBoard.getTurn())) {
            desk.open(cardItem);
        }
    }

    // ---------------- 서버 메시지 반영 ----------------
    // 핸드폰을 펼치지 않았을 때도 지도는 계속 갱신된다 (펼치면 최신 상태가 보임)

    // 러너가 다른 방으로 옮김 (ROOM:열:행)
    public void onRoom(int roomX, int roomY) {
        mapView.visitRoom(roomX, roomY);
    }

    public void onHp(int hp) {
        hpView.setHp(hp);
    }

    // GAME_RESET: 가 본 방을 모두 지움 (뒤이어 시작 방 ROOM이 다시 온다)
    public void onReset() {
        mapView.reset();
        poster.setWanted(0);
    }

    // 현상수배 포스터의 수배자 (WANTED:번호, 0 = 없음)
    public void onWanted(int number) {
        poster.setWanted(number);
    }
}
