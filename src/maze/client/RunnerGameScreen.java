package maze.client;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.event.KeyEvent;
import java.util.ArrayList;
import java.util.List;

import javax.swing.BorderFactory;
import javax.swing.SwingUtilities;
import javax.swing.JOptionPane;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextArea;
import javax.swing.Timer;

import maze.common.MazeMap;
import maze.common.Protocol;

// 러너 게임 화면
//
// ┌──────────── 미로 ────────────┐ ┌─ 체력 ─────┐
// │                              │ ├─ 현재 목표 ┤
// │                              │ ├─ 단서 ─────┤
// └──────────────────────────────┘ └────────────┘
// ┌──────────── 채팅 ────────────┐ ┌─ 상호작용 ─┐
// └──────────────────────────────┘ └────────────┘
public class RunnerGameScreen extends JPanel {

    private static final long serialVersionUID = 1L;

    public static final int WIDTH = 784;
    public static final int HEIGHT = 620;

    private static final int MARGIN = 12;
    private static final int GAP = 12;
    private static final int SIDE_W = 252;
    private static final int BOTTOM_H = 198;

    // 방향키를 누르고 있을 때 이동 요청 간격 (한 칸 애니메이션보다 조금 길게)
    private static final int MOVE_INTERVAL_MS = 170;

    private final NetworkClient network;
    private MazeMap map;            // 지금 방 (방을 옮기면 onRoom으로 바뀐다)
    private final RunnerMapView mapView;

    // 러너가 서 있는 칸 (서버가 보낸 POS)
    private int runnerX = -1;
    private int runnerY = -1;
    // 이미 찾은 단서 이름
    private final java.util.Set<String> foundClues = new java.util.HashSet<>();
    // 상호작용 기록 (최근 것만 표시)
    private static final int MAX_INTERACTIONS = 3;
    private final List<String[]> interactions = new ArrayList<>();
    private final HpView hpView = new HpView();
    private final TimerBadge timerBadge = new TimerBadge();   // 기믹 제한 시간 (TIMER, 지형주)
    private final MiniGamePanel miniGame;                      // 기믹 미니게임 창 (MINIGAME, 지형주)
    private final JPanel clueList;
    private final JPanel interactionList;
    private final JTextArea clueEmpty;
    private final JTextArea interactionEmpty;

    // 누르고 있는 방향키 (마지막에 누른 키가 우선)
    private final List<String> heldDirs = new ArrayList<>();
    private long lastMoveSent = 0;
    private final Timer moveTimer;
    private boolean controlsLocked = false;   // 게임 오버 · 탈출 중

    public RunnerGameScreen(NetworkClient network, MazeMap map, ChatPanel chatPanel) {
        this(network, map, chatPanel, false);
    }

    // observerView = true : 관찰자가 기계 방에서 보는 화면 (러너와 같은 미로 화면, 칸을 클릭해 벽을 세움)
    public RunnerGameScreen(NetworkClient network, MazeMap map, ChatPanel chatPanel, boolean observerView) {
        this.network = network;
        this.observerView = observerView;
        this.map = map;
        setLayout(null);
        setPreferredSize(new Dimension(WIDTH, HEIGHT));
        setBackground(Theme.BACKGROUND);

        int mapW = WIDTH - MARGIN * 2 - GAP - SIDE_W;     // 496
        int topH = HEIGHT - MARGIN * 2 - GAP - BOTTOM_H;  // 386
        int sideX = MARGIN + mapW + GAP;
        int bottomY = MARGIN + topH + GAP;

        // 기믹 제한 시간: 미로 오른쪽 위에 겹침. 먼저 add해야 미로보다 위에 그려진다 (null 레이아웃은 먼저 넣은 것이 위)
        timerBadge.setBounds(MARGIN + mapW - TimerBadge.WIDTH - 10, MARGIN + 10, TimerBadge.WIDTH, TimerBadge.HEIGHT);
        add(timerBadge);

        // 기믹 미니게임 창: 미로 가운데에 겹침 (시간 표시 다음, 미로보다 먼저 add)
        // 답은 ANSWER:로 보내고, 닫히면 포커스를 채팅 입력창으로 돌려준다
        miniGame = new MiniGamePanel(text -> network.send(Protocol.ANSWER + text), chatPanel::focusInput);
        miniGame.setBounds(MARGIN + (mapW - MiniGamePanel.WIDTH) / 2, MARGIN + (topH - MiniGamePanel.HEIGHT) / 2,
                MiniGamePanel.WIDTH, MiniGamePanel.HEIGHT);
        add(miniGame);

        // 미로
        mapView = new RunnerMapView(map);
        mapView.setBounds(MARGIN, MARGIN, mapW, topH);
        add(mapView);

        // 체력
        CardPanel hpCard = new CardPanel("체력");
        JPanel hpRow = Theme.clear(new JPanel(new BorderLayout()));
        hpRow.add(hpView, BorderLayout.WEST);
        hpCard.add(hpRow, BorderLayout.CENTER);
        hpCard.setBounds(sideX, MARGIN, SIDE_W, 80);
        add(hpCard);

        // 현재 목표
        CardPanel goalCard = new CardPanel("현재 목표");
        String gimmick = map.getProp("gimmick", "");
        goalCard.add(Theme.makeText(!observerView
                ? "미로를 탐험하고 단서를 조사하여 출구를 찾으세요."
                : gimmick.equals("fireball")
                ? "왼쪽 Ctrl로 기계를 작동시켜 블록을 바꾸고, 러너가 길을 내려가도록 도와주세요."
                : "칸을 클릭해 벽을 세우거나 지워 러너를 화살에서 지키세요. (최대 3개, 서로 붙여서)",
                Theme.TEXT, observerView ? 12 : 13), BorderLayout.CENTER);
        int goalY = MARGIN + 80 + GAP;
        goalCard.setBounds(sideX, goalY, SIDE_W, 104);
        add(goalCard);

        // 단서
        CardPanel clueCard = new CardPanel("단서");
        clueList = verticalList();
        clueEmpty = Theme.makeText("아직 발견한 단서가 없습니다.", Theme.TEXT_DIM, 12);
        clueList.add(clueEmpty);
        clueCard.add(clueList, BorderLayout.NORTH);
        int clueY = goalY + 104 + GAP;
        clueCard.setBounds(sideX, clueY, SIDE_W, MARGIN + topH - clueY);
        add(clueCard);

        // 채팅
        chatPanel.setBounds(MARGIN, bottomY, mapW, BOTTOM_H);
        chatPanel.setVisible(true);
        add(chatPanel);

        // 상호작용
        CardPanel interactionCard = new CardPanel("상호작용");
        interactionList = verticalList();
        interactionEmpty = Theme.makeText("사물이나 NPC 앞에서 조사하면 여기에 결과가 표시됩니다.",
                Theme.TEXT_DIM, 12);
        interactionList.add(interactionEmpty);
        interactionCard.add(interactionList, BorderLayout.NORTH);
        interactionCard.setBounds(sideX, bottomY, SIDE_W, BOTTOM_H);
        add(interactionCard);

        // 관찰자 화면: 칸 클릭 → 서버에 벽 세우기 / 지우기 요청
        if (observerView && gimmick.equals("guard")) {
            mapView.enableGuardClicks((x, y) -> network.send(Protocol.GUARD_CLICK + x + ":" + y));
        }
        // 관찰자 화면에서는 문양이 보이지 않는다 (러너가 조사해서 알려 줘야 함)
        mapView.setHideGlyphs(observerView);

        // 누르고 있는 방향키로 계속 이동
        moveTimer = new Timer(20, e -> sendHeldMove());
        moveTimer.start();
    }

    @Override
    protected void paintComponent(Graphics g) {
        g.setColor(Theme.BACKGROUND);
        g.fillRect(0, 0, getWidth(), getHeight());
    }

    // ---------------- 키 입력 ----------------

    // ClientView의 키 감시에서 호출. 처리했으면 true (다른 곳으로 키를 넘기지 않음)
    public boolean handleKey(KeyEvent e) {
        // 관찰자의 미로 화면: 방향키는 받지 않고, 왼쪽 Ctrl만 (기계 작동)
        if (observerView) {
            if (e.getKeyCode() == KeyEvent.VK_CONTROL && e.getKeyLocation() == KeyEvent.KEY_LOCATION_LEFT) {
                if (e.getID() == KeyEvent.KEY_PRESSED) {
                    if (!ctrlHeld) {
                        ctrlHeld = true;
                        ctrlAlone = true;
                    }
                } else if (e.getID() == KeyEvent.KEY_RELEASED) {
                    if (ctrlHeld && ctrlAlone && !controlsLocked
                            && map.getProp("gimmick", "").equals("fireball")) {
                        network.send(Protocol.TOGGLE);
                    }
                    ctrlHeld = false;
                }
            } else if (e.getID() == KeyEvent.KEY_PRESSED && ctrlHeld) {
                ctrlAlone = false;
            }
            return false;
        }

        // 미니게임 창이 떠 있으면 방향키 · Ctrl을 가로채지 않는다
        // → 입력칸 안에서 방향키로 커서를 옮기고, 러너는 걷지 않고, Ctrl로 장치를 다시 조사하지 않는다
        // 창이 직접 쓰는 키(스톱워치 · 룰렛 멈춤)만 창에 넘긴다
        if (miniGame.isOpen()) {
            return miniGame.handleKey(e);
        }

        // 왼쪽 Ctrl: 조사 · 상호작용
        // 글자를 입력하지 않는 키라 한/영 상태와 상관없고, 채팅 중에도 쓸 수 있다.
        // 채팅의 Ctrl+C · Ctrl+V 와 겹치지 않도록 'Ctrl만 눌렀다 뗐을 때'만 조사한다.
        // 오른쪽 Ctrl은 쓰지 않는다 (한국어 노트북은 그 자리가 한자 키인 경우가 많아 동작하지 않음)
        if (e.getKeyCode() == KeyEvent.VK_CONTROL
                && e.getKeyLocation() == KeyEvent.KEY_LOCATION_LEFT) {
            if (e.getID() == KeyEvent.KEY_PRESSED) {
                if (!ctrlHeld) {
                    ctrlHeld = true;
                    ctrlAlone = true;
                }
            } else if (e.getID() == KeyEvent.KEY_RELEASED) {
                if (ctrlHeld && ctrlAlone) {
                    inspect();
                }
                ctrlHeld = false;
            }
            return false;   // Ctrl 자체는 다른 곳에서도 그대로 쓰이게 넘긴다
        }
        // Ctrl을 누른 채 다른 키를 누르면 (Ctrl+C 등) 조사가 아님
        if (e.getID() == KeyEvent.KEY_PRESSED && ctrlHeld) {
            ctrlAlone = false;
        }

        String dir = toDir(e.getKeyCode());
        if (dir == null) {
            return false;
        }
        if (e.getID() == KeyEvent.KEY_PRESSED) {
            if (!heldDirs.contains(dir)) {
                heldDirs.add(dir);
            }
            // 새 키라도 이동 간격은 지킨다 (여러 키를 번갈아 눌러도 한 칸 걷는 속도보다 빨라지지 않게)
            sendHeldMove();
        } else if (e.getID() == KeyEvent.KEY_RELEASED) {
            heldDirs.remove(dir);
        }
        return true;
    }

    // 창이 포커스를 잃으면 키를 뗀 것으로 처리 (키가 눌린 채로 남지 않게)
    public void releaseKeys() {
        heldDirs.clear();
        ctrlHeld = false;   // Alt+Tab 등으로 창을 떠날 때 조사가 실행되지 않게
        miniGame.releaseKeys();   // 룰렛 멈춤 키도 뗀 것으로 (지형주)
    }

    // Ctrl을 누르고 있는지, 그동안 다른 키를 누르지 않았는지
    private boolean ctrlHeld = false;
    private boolean ctrlAlone = false;

    private void sendHeldMove() {
        if (heldDirs.isEmpty() || controlsLocked) {
            return;
        }
        long now = System.currentTimeMillis();
        if (now - lastMoveSent < MOVE_INTERVAL_MS) {
            return;
        }
        lastMoveSent = now;
        network.send(Protocol.MOVE + heldDirs.get(heldDirs.size() - 1));
    }

    private static String toDir(int keyCode) {
        switch (keyCode) {
            case KeyEvent.VK_UP:    return Protocol.UP;
            case KeyEvent.VK_DOWN:  return Protocol.DOWN;
            case KeyEvent.VK_LEFT:  return Protocol.LEFT;
            case KeyEvent.VK_RIGHT: return Protocol.RIGHT;
            default:                return null;
        }
    }

    // ---------------- 서버 메시지 반영 ----------------

    // 다른 방으로 옮김 (ROOM)
    public void onRoom(MazeMap newMap) {
        this.map = newMap;
        keyTaken = false;   // 새 방의 열쇠 · 문 상태는 ROOM 바로 뒤 KEY · GATE로 온다
        gateOpen = false;
        mapView.setMap(newMap);
        miniGame.close();   // 방을 옮기면 미니게임 창도 닫힘
    }

    // 기억 가시방: n초 동안 방 전체를 보여 준 뒤 어둡게 (PREVIEW:n)
    public void onPreview(int seconds) {
        mapView.startPreview(seconds);
    }

    // 해킹 도움: 어두운 방 시야를 cells칸 넓힘 (SIGHT:칸)
    public void onSight(int cells) {
        mapView.widenDarkSight(cells);
    }

    // 지금 방 기믹을 풀었음: 어두운 시야 등 기믹 효과를 끝냄 (GIMMICK_CLEAR)
    public void onGimmickClear() {
        mapView.endDarkRoom();
    }

    public void onPos(int x, int y, String dir) {
        runnerX = x;
        runnerY = y;
        mapView.setRunner(x, y, dir);
    }

    // ---------------- 조사 (Ctrl) ----------------

    // 지금 서 있는 칸을 조사
    // 조사 결과는 러너 화면에만 보인다. 관찰자에게는 채팅으로 설명해야 한다
    private void inspect() {
        if (controlsLocked || runnerX < 0) {
            return;
        }
        // 기믹 판정용으로 서버에도 알린다 (서버가 지금 방의 기믹에게 넘김)
        // 아래의 고정된 조사 문구(낡은 포탈 등)는 지금처럼 이 화면에서 바로 보여 준다
        network.send(Protocol.INSPECT);

        // 회복 하트 (기믹 방을 풀면 기계 앞에 떨어짐)
        if (mapView.isHeartAt(runnerX, runnerY)) {
            if (lastHp >= Protocol.MAX_HP) {
                addInteraction("[조사]", "하트", "체력이 이미 가득 차 있다. 나중에 다시 오자.", false);
            } else {
                network.send(Protocol.USE);     // 서버가 확인하고 HEART:TAKEN · HP로 알려 줌
            }
            return;
        }
        char tile = map.getTile(runnerX, runnerY);
        if (MazeMap.isGlyph(tile)) {
            mapView.revealGlyph(runnerX, runnerY);   // 조사하면 그제야 모양이 보인다
            addInteraction("[조사]", glyphName(tile),
                    "알 수 없는 문양이 그려져 있다. 이 방을 나가기 위해서 활용할 수 있을 것 같다.", false);
            addClueOnce(glyphName(tile), "기계 방 · 길 왼쪽 끝");
            return;
        }
        switch (tile) {
            case MazeMap.VORTEX:
                addInteraction("[조사]", "낡은 포탈",
                        "낡아 보이는 포탈이다. 여기로 불려진 원인으로 보인다.", false);
                addClueOnce("낡은 포탈", "시작 방 · 가운데 바닥");
                break;
            case MazeMap.CODE_MACHINE:
                if (gateOpen) {
                    addInteraction("[조사]", "번호 기계", "이미 작동했다. 파이어볼이 멈추고 철창이 열려 있다.", false);
                } else {
                    // 키 처리 중이므로 창은 조금 뒤에 띄운다
                    SwingUtilities.invokeLater(this::askCode);
                }
                break;
            case MazeMap.KEY:
                // 열쇠: 서버가 확인하고 KEY로 알려 주면 그때 단서 · 상호작용에 추가
                if (!keyTaken) {
                    network.send(Protocol.USE);
                }
                break;
            case MazeMap.MACHINE:
                if (gateOpen) {
                    addInteraction("[조사]", "낡은 기계", "이미 작동했다. 반대편 통로가 열려 있다.", false);
                } else if (!keyTaken) {
                    addInteraction("[조사]", "낡은 기계",
                            "열쇠 구멍이 있다. 맞는 열쇠가 있으면 움직일 것 같다.", false);
                } else {
                    network.send(Protocol.USE);     // 열쇠를 가지고 있음 → 서버가 문을 연다
                }
                break;
            case MazeMap.SWITCH:
                // 스위치 발판: 방에 불을 켠다 (단서는 아님). 켰는지는 서버가 확인하고 LIT으로 알려 준다
                if (!mapView.isLit()) {
                    network.send(Protocol.LIGHT_ON);
                }
                break;
            default:
                // 조사할 것이 없는 칸
                break;
        }
    }

    // 번호 기계: 번호 입력 창
    private void askCode() {
        String code = JOptionPane.showInputDialog(this, "번호를 입력하세요.", "번호 기계", JOptionPane.QUESTION_MESSAGE);
        if (code != null && !code.trim().isEmpty()) {
            network.send(Protocol.CODE + code.trim());
        }
    }

    // 문양 이름 (단서 목록에 쓰는 이름)
    private static String glyphName(char t) {
        switch (t) {
            case MazeMap.GLYPH_TRIANGLE: return "세모 문양";
            case MazeMap.GLYPH_SQUARE:   return "네모 문양";
            case MazeMap.GLYPH_CIRCLE:   return "동그라미 문양";
            case MazeMap.GLYPH_CROSS:    return "X 문양";
            default:                     return "별 문양";
        }
    }

    // 같은 단서는 한 번만 추가
    private void addClueOnce(String title, String where) {
        if (foundClues.add(title)) {
            addClue(title, where);
        }
    }

    // 지금 방에 불이 켜짐 (LIT). 방금 스위치를 눌렀으면 천천히 밝아지고, 켜 둔 방에 다시 들어왔으면 바로 밝다
    public void onLit(boolean justPressed) {
        mapView.setLit(justPressed);
    }

    // 열쇠 (KEY). justNow: 방금 주웠으면 단서 · 상호작용에 추가
    public void onKey(boolean taken, boolean justNow) {
        keyTaken = taken;
        mapView.setKeyTaken(taken);
        if (taken && justNow) {
            addInteraction("[획득]", "녹슨 열쇠",
                    "막힌 통로 앞에서 열쇠를 주웠다. 입구 쪽 기계에 맞을 것 같다.", false);
            addClueOnce("녹슨 열쇠", "화살 방 · 막힌 통로 앞");
        }
    }

    // 문 (GATE). justNow: 방금 열었으면 상호작용에 추가
    public void onGate(boolean open, boolean justNow) {
        gateOpen = open;
        mapView.setGateOpen(open, justNow);
        if (open && justNow) {
            addInteraction("[작동]", "낡은 기계",
                    "1".equals(map.getProp("trap_stop_on_open", ""))
                            ? "열쇠를 꽂아 돌리자 덜컹 소리와 함께 통로가 열리고, 화살이 멈췄다."
                            : "열쇠를 꽂아 돌리자 덜컹 소리와 함께 반대편 통로가 열렸다.", false);
        }
    }

    // 회복 하트 (HEART:x:y / HEART:TAKEN)
    public void onHeart(String data) {
        if (data.equals("TAKEN")) {
            mapView.setHeart(-1, -1);
            addInteraction("[회복]", "하트", "따뜻한 기운이 몸을 감싼다. 체력이 1 회복되었다.", false);
            return;
        }
        String[] xy = data.split(":");
        if (xy.length == 2) {
            mapView.setHeart(Integer.parseInt(xy[0]), Integer.parseInt(xy[1]));
        }
    }

    // 기계 블록 (TOGGLES)
    public void onToggles(String state) {
        mapView.setToggles(state);
    }

    // 번호 기계 결과 (CODE_RESULT:OK / WRONG)
    public void onCodeResult(String result) {
        if (result.equals("OK")) {
            addInteraction("[작동]", "번호 기계", "번호가 맞았다. 파이어볼이 멈추고 발판이 모두 내려갔다. 철창도 열렸다.", false);
        } else {
            addInteraction("[작동]", "번호 기계", "번호가 틀렸다. 기계가 불꽃을 튀겼다.", false);
        }
    }

    // 관찰자 벽 (GUARD)
    public void onGuard(String state) {
        mapView.setGuard(state);
    }

    // 화살 함정 방 (SHIELDS · ARROWS)
    public void onShields(String state) {
        mapView.setShields(state);
    }

    public void onArrows(String state) {
        mapView.setArrows(state);
    }

    private int lastHp = Protocol.MAX_HP;    // 하트를 주울 수 있는지 (체력이 가득이면 안 주움)

    public void onHp(int hp) {
        lastHp = hp;
        hpView.setHp(hp);
    }

    // 기믹 미니게임 창 (MINIGAME:종류:내용 · MINIGAME_UPDATE:내용 · MINIGAME_CLOSE). 관찰자 미로 화면에서는 열지 않음
    public void onMiniGame(String kind, String content) {
        if (observerView) {
            return;
        }
        releaseKeys();      // 누르고 있던 방향키가 창이 떠 있는 동안 계속 걷지 않게
        miniGame.open(kind, content);
    }

    public void onMiniGameUpdate(String content) {
        miniGame.update(content);
    }

    public void onMiniGameClose() {
        miniGame.close();
    }

    // 색 바닥 (COLORS:줄0:줄1:…, 빈 글이면 지움). 방을 옮기면 RunnerMapView.setMap이 지운다
    public void onColors(String rows) {
        mapView.setFloorColors(rows);
    }

    // 카드 짝 맞추기 (CARD:차례:카드10장:남은기회 중 카드 부분). 방을 옮기면 RunnerMapView.setMap이 지운다
    public void onCards(String list) {
        mapView.setCards(list);
    }

    // 물건 줍기 가게의 물건 (SHOP:물건,물건,,…). 방을 옮기면 RunnerMapView.setMap이 지운다
    public void onShop(String list) {
        mapView.setShop(list);
    }

    // 기믹 제한 시간의 남은 초 (TIMER:초, 0이면 숨김)
    public void onTimer(int seconds) {
        timerBadge.setSeconds(seconds);
    }

    // 미로(mapView)가 혼자 다시 그려질 때 그 위에 겹친 시간 표시가 지워지지 않게
    // (false = 자식끼리 겹쳐 있으니 겹친 것도 같이 다시 그려 달라는 뜻)
    @Override
    public boolean isOptimizedDrawingEnabled() {
        return false;
    }

    public void onBump(String what) {
        // 장애물에 부딪히거나 화살에 맞으면 화면이 흔들리고 붉게 번쩍인다
        if (what.equals(Protocol.OBSTACLE) || what.equals(Protocol.ARROW) || what.equals(Protocol.WRONG)) {
            mapView.hit();
        }
    }

    public void onGameOver() {
        controlsLocked = true;
        miniGame.close();
        mapView.setOverlay("게임 오버", "잠시 후 시작 방에서 다시 시작합니다.", new Color(0xFF5A5A));
    }

    // 시작 방에서 다시 (RESPAWN): 게임 오버 화면만 걷고 조작을 풂. 찾은 단서 · 상호작용 기록은 그대로
    public void onRespawn() {
        controlsLocked = false;
        miniGame.close();
        mapView.setOverlay(null, null, null);
    }

    // 처음부터 다시 시작: 찾은 단서와 상호작용 기록도 모두 지운다
    public void onReset() {
        controlsLocked = false;
        miniGame.close();
        mapView.setOverlay(null, null, null);
        clearFindings();
    }

    // 지금 방의 열쇠 · 문 상태 (서버가 KEY · GATE로 알려 줌)
    private boolean keyTaken = false;
    private boolean gateOpen = false;
    private final boolean observerView;   // 관찰자가 보는 미로 화면인지

    private void clearFindings() {
        mapView.clearRevealedGlyphs();
        foundClues.clear();
        clueList.removeAll();
        clueList.add(clueEmpty);
        clueList.revalidate();
        clueList.repaint();

        interactions.clear();
        interactionList.removeAll();
        interactionList.add(interactionEmpty);
        interactionList.revalidate();
        interactionList.repaint();
    }

    public void onClear() {
        controlsLocked = true;
        mapView.setOverlay("탈출 성공!", "출구에 도착했습니다.", Theme.GOLD);
    }

    public void stop() {
        moveTimer.stop();
        mapView.stop();
    }

    // ---------------- 단서 · 상호작용 (퍼즐 단계에서 사용) ----------------

    // 단서 목록에 추가. 예: addClue("벽의 문양", "중앙 복도 · 남쪽")
    public void addClue(String title, String where) {
        clueList.remove(clueEmpty);
        JPanel item = new RoundBox(Theme.FIELD, Theme.PANEL_BORDER);
        item.setLayout(new BoxLayout(item, BoxLayout.Y_AXIS));
        item.setBorder(BorderFactory.createEmptyBorder(8, 10, 8, 10));
        item.add(label(title, Theme.TEXT, Font.BOLD, 13));
        item.add(label(where, Theme.TEXT_DIM, Font.PLAIN, 11));
        clueList.add(item);
        clueList.add(Box.createVerticalStrut(6));
        clueList.revalidate();
        clueList.repaint();
    }

    // 상호작용 결과 표시. 예: addInteraction("[조사]", "벽", "벽에 △ 모양의 문양이 새겨져 있다.", false)
    // 같은 내용을 연달아 조사하면 다시 쌓지 않고, 최근 MAX_INTERACTIONS개만 보여 준다
    public void addInteraction(String tag, String name, String text, boolean npc) {
        String[] entry = { tag, name, text, String.valueOf(npc) };
        if (!interactions.isEmpty()
                && java.util.Arrays.equals(interactions.get(interactions.size() - 1), entry)) {
            return;
        }
        interactions.add(entry);
        while (interactions.size() > MAX_INTERACTIONS) {
            interactions.remove(0);
        }
        interactionList.removeAll();
        for (String[] it : interactions) {
            appendInteraction(it[0], it[1], it[2], Boolean.parseBoolean(it[3]));
        }
        interactionList.revalidate();
        interactionList.repaint();
    }

    private void appendInteraction(String tag, String name, String text, boolean npc) {
        if (interactionList.getComponentCount() > 0) {
            JPanel line = new JPanel();
            line.setBackground(Theme.PANEL_BORDER);
            line.setPreferredSize(new Dimension(1, 1));
            line.setMaximumSize(new Dimension(Integer.MAX_VALUE, 1));
            line.setAlignmentX(Component.LEFT_ALIGNMENT);
            interactionList.add(Box.createVerticalStrut(6));
            interactionList.add(line);
            interactionList.add(Box.createVerticalStrut(6));
        }
        JPanel head = Theme.clear(new JPanel());
        head.setLayout(new BoxLayout(head, BoxLayout.X_AXIS));
        head.setAlignmentX(Component.LEFT_ALIGNMENT);
        head.add(label(tag + " ", npc ? Theme.NPC_COLOR : Theme.GOLD, Font.BOLD, 12));
        head.add(label(name, Theme.TEXT, Font.BOLD, 12));
        interactionList.add(head);
        JTextArea body = Theme.makeText(text, Theme.TEXT, 12);
        body.setAlignmentX(Component.LEFT_ALIGNMENT);
        interactionList.add(body);
        interactionList.revalidate();
        interactionList.repaint();
    }

    private static JPanel verticalList() {
        JPanel list = Theme.clear(new JPanel());
        list.setLayout(new BoxLayout(list, BoxLayout.Y_AXIS));
        return list;
    }

    private static JLabel label(String text, Color color, int style, int size) {
        JLabel l = new JLabel(text);
        l.setForeground(color);
        l.setFont(Theme.font(style, size));
        l.setAlignmentX(Component.LEFT_ALIGNMENT);
        return l;
    }

    // 둥근 테두리 상자 (단서 항목)
    static class RoundBox extends JPanel {
        private static final long serialVersionUID = 1L;
        private final Color fill;
        private final Color border;

        RoundBox(Color fill, Color border) {
            this.fill = fill;
            this.border = border;
            setOpaque(false);
            setAlignmentX(Component.LEFT_ALIGNMENT);
        }

        @Override
        public Dimension getMaximumSize() {
            return new Dimension(Integer.MAX_VALUE, getPreferredSize().height);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setColor(fill);
            g2.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 6, 6);
            g2.setColor(border);
            g2.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 6, 6);
            g2.dispose();
        }
    }
}
