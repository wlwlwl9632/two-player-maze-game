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
        this.network = network;
        this.map = map;
        setLayout(null);
        setPreferredSize(new Dimension(WIDTH, HEIGHT));
        setBackground(Theme.BACKGROUND);

        int mapW = WIDTH - MARGIN * 2 - GAP - SIDE_W;     // 496
        int topH = HEIGHT - MARGIN * 2 - GAP - BOTTOM_H;  // 386
        int sideX = MARGIN + mapW + GAP;
        int bottomY = MARGIN + topH + GAP;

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
        goalCard.add(Theme.makeText("미로를 탐험하고 단서를 조사하여 출구를 찾으세요.",
                Theme.TEXT, 13), BorderLayout.CENTER);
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

        // 한국어 키보드는 오른쪽 Ctrl 자리에 '한자' 키가 있는 경우가 많다.
        // 한자 키는 Ctrl이 아니라 VK_KANJI로 들어오므로 따로 받아서 같은 조사로 처리한다.
        // 다른 키와 조합해서 쓰는 키가 아니므로 누르는 순간 조사한다 (꾹 누르고 있어도 한 번만)
        if (e.getKeyCode() == KeyEvent.VK_KANJI) {
            if (e.getID() == KeyEvent.KEY_PRESSED) {
                if (!hanjaHeld) {
                    hanjaHeld = true;
                    inspect();
                }
            } else if (e.getID() == KeyEvent.KEY_RELEASED) {
                hanjaHeld = false;
            }
            return true;
        }

        // Ctrl (왼쪽 · 오른쪽 모두): 조사 · 상호작용
        // 글자를 입력하지 않는 키라 한/영 상태와 상관없고, 채팅 중에도 쓸 수 있다.
        // 채팅의 Ctrl+C · Ctrl+V 와 겹치지 않도록 'Ctrl만 눌렀다 뗐을 때'만 조사한다.
        if (e.getKeyCode() == KeyEvent.VK_CONTROL) {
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
        hanjaHeld = false;
    }

    // Ctrl을 누르고 있는지, 그동안 다른 키를 누르지 않았는지
    private boolean ctrlHeld = false;
    private boolean ctrlAlone = false;
    // 한자 키(오른쪽 Ctrl 자리)를 누르고 있는지
    private boolean hanjaHeld = false;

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
        mapView.setMap(newMap);
    }

    // 기억 가시방: n초 동안 방 전체를 보여 준 뒤 어둡게 (PREVIEW:n)
    public void onPreview(int seconds) {
        mapView.startPreview(seconds);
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

        char tile = map.getTile(runnerX, runnerY);
        switch (tile) {
            case MazeMap.VORTEX:
                addInteraction("[조사]", "낡은 포탈",
                        "낡아 보이는 포탈이다. 여기로 불려진 원인으로 보인다.", false);
                addClueOnce("낡은 포탈", "시작 방 · 가운데 바닥");
                break;
            default:
                // 조사할 것이 없는 칸
                break;
        }
    }

    // 같은 단서는 한 번만 추가
    private void addClueOnce(String title, String where) {
        if (foundClues.add(title)) {
            addClue(title, where);
        }
    }

    public void onHp(int hp) {
        hpView.setHp(hp);
    }

    public void onBump(String what) {
        if (what.equals(Protocol.OBSTACLE)) {
            mapView.hit();
        }
    }

    public void onGameOver() {
        controlsLocked = true;
        mapView.setOverlay("게임 오버", "잠시 후 처음부터 다시 시작합니다.", new Color(0xFF5A5A));
    }

    // 처음부터 다시 시작: 찾은 단서와 상호작용 기록도 모두 지운다
    public void onReset() {
        controlsLocked = false;
        mapView.setOverlay(null, null, null);
        clearFindings();
    }

    private void clearFindings() {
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
