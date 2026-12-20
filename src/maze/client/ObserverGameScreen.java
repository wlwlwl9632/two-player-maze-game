package maze.client;

import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.GridBagLayout;
import java.awt.Rectangle;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JPanel;
import javax.swing.JTextArea;
import javax.swing.Timer;

import maze.common.Protocol;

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
    private static final int PHONE_MAP_H = 280;   // 해킹 미로(HackPanel)와 같은 크기

    private final DeskPanel desk = new DeskPanel();
    private final ObserverMapView mapView;
    private final BookView book = new BookView("/book/guide/index.txt");
    private final PosterView poster = new PosterView();
    private final HpView hpView = new HpView();

    // ---- 관찰자 도움 (해킹) ----
    private final NetworkClient network;
    private final ChatPanel chatPanel;
    private DeskItem phoneItem;
    // 핸드폰 화면: 지도("map") ↔ 해킹 미로("hack")
    private final CardLayout phoneCards = new CardLayout();
    private final JPanel phoneScreen = Theme.clear(new JPanel(phoneCards));
    private final HackPanel hackPanel = new HackPanel(this::onHackResult);
    private final JButton hackButton = new JButton("해킹");
    private boolean assistReady = false;    // 서버가 ASSIST_READY를 보냄 (아직 안 씀)

    public ObserverGameScreen(ChatPanel chatPanel, NetworkClient network) {
        this.chatPanel = chatPanel;
        this.network = network;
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
        phoneItem = new DeskItem("핸드폰",
                new Rectangle(28, 236, 84, 124), new Color(0x30343F),
                "/images/desk/phone.png", makePhoneContent());
        desk.addItem(phoneItem);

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

    // 핸드폰을 펼쳤을 때 보이는 내용: 지도(또는 해킹 미로) + 아래 설명 한 줄과 [해킹] 버튼
    private JPanel makePhoneContent() {
        JPanel phone = new JPanel(new BorderLayout());
        phone.setBackground(Theme.PANEL);

        // 지도 · 미로는 정해 둔 크기 그대로 가운데에 (GridBagLayout은 가운데 정렬)
        JPanel mapCard = Theme.clear(new JPanel(new GridBagLayout()));
        mapCard.add(mapView);
        JPanel hackCard = Theme.clear(new JPanel(new GridBagLayout()));
        hackCard.add(hackPanel);
        phoneScreen.add(mapCard, "map");
        phoneScreen.add(hackCard, "hack");
        phone.add(phoneScreen, BorderLayout.CENTER);

        JTextArea legend = Theme.makeText(
                "주황 : 러너가 지금 있는 방   ·   회색 : 가 본 방",
                Theme.TEXT_DIM, 11);
        // [해킹]: 러너가 혼자 푸는 기믹 방에 있을 때만 눌림 (ASSIST_READY)
        hackButton.setFont(Theme.font(java.awt.Font.BOLD, 12));
        hackButton.setMargin(new java.awt.Insets(1, 10, 1, 10));   // 낮게 (핸드폰 화면 높이가 줄지 않게)
        hackButton.setFocusable(false);     // 눌러도 채팅 입력창 포커스 유지
        hackButton.setEnabled(false);
        hackButton.addActionListener(e -> startHack());
        JPanel bottom = Theme.clear(new JPanel(new BorderLayout()));
        bottom.setBorder(BorderFactory.createEmptyBorder(0, 12, 8, 12));
        bottom.add(legend, BorderLayout.CENTER);
        bottom.add(hackButton, BorderLayout.EAST);
        phone.add(bottom, BorderLayout.SOUTH);
        return phone;
    }

    // ---------------- 관찰자 도움 (해킹) ----------------

    // ASSIST_READY:HACK — 러너가 혼자 푸는 기믹 방에 들어옴 → 핸드폰이 빛나고 [해킹]이 눌림
    public void onAssistReady() {
        assistReady = true;
        phoneItem.setGlowing(true);
        hackButton.setEnabled(true);
        desk.repaint();
        chatPanel.appendSystem("핸드폰이 빛납니다! 핸드폰을 펼쳐 [해킹]하면 러너를 도울 수 있습니다. (이 방에서 1번)");
    }

    // ASSIST_END — 더는 해킹할 수 없음 (방을 나감 · 기믹을 풂 · 이미 씀)
    // 해킹하던 중이면 결과 없이 그만둔다 (서버로 아무것도 보내지 않음)
    public void onAssistEnd() {
        assistReady = false;
        phoneItem.setGlowing(false);
        hackButton.setEnabled(false);
        desk.repaint();
        if (hackPanel.isRunning()) {
            hackPanel.cancel();
            phoneCards.show(phoneScreen, "map");
            chatPanel.appendSystem("러너가 방을 떠나 해킹이 끊겼습니다.");
        }
    }

    // [해킹] 버튼: 미로를 열고 제한 시간 시작
    private void startHack() {
        if (!assistReady || hackPanel.isRunning()) {
            return;
        }
        hackButton.setEnabled(false);       // 두 번 누르지 못하게
        phoneItem.setGlowing(false);
        phoneCards.show(phoneScreen, "hack");
        hackPanel.start();
    }

    // 해킹 결과 (HackPanel이 판정). 서버로 보내고, 잠시 결과를 보여 준 뒤 지도로 돌아간다
    private void onHackResult(boolean ok) {
        assistReady = false;
        network.send(Protocol.ASSIST + (ok ? Protocol.ASSIST_OK : Protocol.ASSIST_FAIL));
        if (!ok) {
            chatPanel.appendSystem("해킹에 실패했습니다. 이 방에서는 더 도울 수 없습니다.");
        }
        Timer back = new Timer(1500, e -> phoneCards.show(phoneScreen, "map"));
        back.setRepeats(false);
        back.start();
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
    // 게임 시작 때 한 번: 핸드폰 지도에 갈림길 방 자리를 미리 표시 (가는 길은 안 보임)
    public void markSpecialRooms(maze.common.World world) {
        mapView.markSpecialRooms(world);
    }

    // MAP_MARK:열:행:종류 — 핸드폰 지도에 방 표시 (유물 방 등)
    public void onMapMark(int roomX, int roomY, String kind) {
        mapView.markRoom(roomX, roomY, kind);
    }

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

    // ---------------- 낡은 두루마리 (러너가 주우면 관찰자 책상에 놓임) ----------------
    private DeskItem scrollItem;

    // 러너 소지품 (ITEMS:a,b,…). 두루마리를 처음 가지면 책상 왼쪽 위에 놓고 바로 펼친다
    public void onItems(String list) {
        boolean has = java.util.Arrays.asList(list.split(",")).contains("scroll");
        if (!has || scrollItem != null) {
            return;
        }
        scrollItem = new DeskItem("낡은 두루마리", new Rectangle(40, 60, 96, 96), new Color(0xC9B27C),
                "/images/tiles/scroll_item.png", new ScrollPicture());
        desk.addItem(scrollItem);
        desk.open(scrollItem);
    }

    // 두루마리 그림 (펼친 창 크기에 맞춰 비율대로)
    private static class ScrollPicture extends javax.swing.JComponent {
        private static final long serialVersionUID = 1L;
        private final java.awt.image.BufferedImage img = Theme.loadImage("/images/clue/scroll_scale_puzzle.png");

        @Override
        protected void paintComponent(java.awt.Graphics g) {
            if (img == null) {
                return;
            }
            java.awt.Graphics2D g2 = (java.awt.Graphics2D) g;
            g2.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            double s = Math.min((getWidth() - 8) / (double) img.getWidth(), (getHeight() - 8) / (double) img.getHeight());
            int w = (int) (img.getWidth() * s);
            int h = (int) (img.getHeight() * s);
            g2.drawImage(img, (getWidth() - w) / 2, (getHeight() - h) / 2, w, h, null);
        }
    }

    // 현상수배 포스터의 수배자 (WANTED:번호, 0 = 없음)
    public void onWanted(int number) {
        poster.setWanted(number);
    }
}
