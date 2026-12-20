package maze.client;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Path2D;
import java.util.Arrays;
import java.util.Set;

import javax.swing.JPanel;

import maze.common.MazeMap;
import maze.common.Protocol;
import maze.common.World;

// 관찰자 화면의 지도 (책상 위 핸드폰을 펼치면 보인다)
// - 방 단위 지도: 전체 지도(world.txt)의 한 칸 = 방 하나
// - 러너가 가 본 방만 보이고, 지금 있는 방은 주황색으로 표시한다
// - 방 안에서의 위치 · 문은 그리지 않는다 (관찰자는 대략적인 위치만 알면 됨)
// - 서버가 보내는 ROOM:열:행을 받을 때마다 그 방을 "가 본 방"으로 기억한다
//   (서버는 고칠 필요 없음. 기억은 관찰자 클라이언트가 한다)
// - 처음부터 보이는 표시 (가는 길은 안 보임, 방 자리만):
//   갈림길 방(화살 · 관찰자 벽 · 파이어볼 방) = "?" 글자만 (무슨 방인지는 안 알려 줌). world.txt의 방 파일을 보고 관찰자가 스스로 찾는다
//   유물 방 = 금색 별. 서버가 MAP_MARK:열:행:RELIC을 보낼 때 (NPC와 이야기하면)
public class ObserverMapView extends JPanel {

    private static final long serialVersionUID = 1L;

    // 전체 지도 크기 (images/MazeMap.png와 같은 12열 x 14행, 바깥 테두리 포함)
    private static final int WORLD_COLS = 12;
    private static final int WORLD_ROWS = 14;

    private static final int PADDING = 10;
    private static final int ROOM_GAP = 2;      // 방 사이 틈 (방이 따로따로 보이게)

    private static final Color VISITED = new Color(0x7A8199);     // 가 본 방
    private static final Color CURRENT = Theme.RUNNER_COLOR;      // 지금 있는 방
    private static final Color SPECIAL = new Color(0xE8E2C8);     // 갈림길 방 "?" 글자
    private static final Color RELIC = new Color(0xF2C94C);       // 유물 방 표시

    // 갈림길 방 = 이 기믹 이름의 방 (서버 ArrowTrap.handles와 같은 목록)
    private static final Set<String> SPECIAL_GIMMICKS = Set.of("arrows", "guard", "fireball");

    // 처음부터 보이는 갈림길 방 · 서버가 알려 준 유물 방 ([행][열])
    private final boolean[][] special = new boolean[WORLD_ROWS][WORLD_COLS];
    private final boolean[][] relic = new boolean[WORLD_ROWS][WORLD_COLS];

    // 가 본 방 (visited[행][열], 서버 · MazeMap과 같은 [y][x] 순서)
    private final boolean[][] visited = new boolean[WORLD_ROWS][WORLD_COLS];

    // 지금 있는 방 (-1 = 아직 ROOM을 못 받음. (0,0)도 좌표라서 0으로 시작하면 안 됨)
    private int curRoomX = -1;
    private int curRoomY = -1;

    // 방 한 칸 크기와 지도를 그릴 위치 (생성자에서 한 번 계산)
    private final int cell;
    private final int mapX;
    private final int mapY;

    // viewW, viewH : 이 지도가 배치될 크기 (그 크기에 맞춰 지도를 그린다)
    public ObserverMapView(int viewW, int viewH) {
        setPreferredSize(new Dimension(viewW, viewH));
        setMinimumSize(new Dimension(viewW, viewH));   // 자리가 모자라도 10x10으로 줄지 않게
        setBackground(Color.BLACK);

        // 방은 정사각형: 가로 · 세로 중 더 빡빡한 쪽에 맞춤
        int cellW = (viewW - PADDING * 2) / WORLD_COLS;
        int cellH = (viewH - PADDING * 2) / WORLD_ROWS;
        cell = Math.min(cellW, cellH);

        // 가운데 정렬
        mapX = (viewW - cell * WORLD_COLS) / 2;
        mapY = (viewH - cell * WORLD_ROWS) / 2;
    }

    // ---------------- 서버 메시지 반영 ----------------

    // ROOM:열:행 — 러너가 이 방에 들어옴 (같은 방이 다시 와도 문제없음)
    public void visitRoom(int roomX, int roomY) {
        if (roomX < 0 || roomY < 0 || roomX >= WORLD_COLS || roomY >= WORLD_ROWS) {
            return;
        }
        visited[roomY][roomX] = true;
        curRoomX = roomX;
        curRoomY = roomY;
        repaint();
    }

    // 게임을 시작할 때 한 번: 전체 지도에서 갈림길 방 자리를 찾아 표시 (가는 길은 표시 안 함)
    public void markSpecialRooms(World world) {
        if (world == null) {
            return;
        }
        for (int y = 0; y < WORLD_ROWS; y++) {
            for (int x = 0; x < WORLD_COLS; x++) {
                MazeMap room = world.getRoom(x, y);
                special[y][x] = room != null && room.getGimmickName() != null
                        && SPECIAL_GIMMICKS.contains(room.getGimmickName());
            }
        }
        repaint();
    }

    // MAP_MARK:열:행:종류 — 서버가 알려 준 방 표시 (지금은 RELIC = 유물 방)
    public void markRoom(int roomX, int roomY, String kind) {
        if (roomX < 0 || roomY < 0 || roomX >= WORLD_COLS || roomY >= WORLD_ROWS) {
            return;
        }
        if (Protocol.MARK_RELIC.equals(kind)) {
            relic[roomY][roomX] = true;
        }
        if (Protocol.MARK_VISITED.equals(kind)) {
            visited[roomY][roomX] = true;
        }
        repaint();
    }

    // GAME_RESET: 가 본 방 · 유물 표시를 모두 잊음 (갈림길 표시는 처음부터 보이는 것이라 남김)
    // 뒤이어 서버가 시작 방 ROOM을 보낸다. 목숨을 다 쓴 뒤 다시 시작(RESPAWN)할 때는 부르지 않음
    public void reset() {
        for (boolean[] row : visited) {
            Arrays.fill(row, false);
        }
        for (boolean[] row : relic) {
            Arrays.fill(row, false);
        }
        curRoomX = -1;
        curRoomY = -1;
        repaint();
    }

    // ---------------- 그리기 ----------------

    @Override
    protected void paintComponent(Graphics g0) {
        super.paintComponent(g0);    // 배경(검정) 칠하기
        Graphics2D g = (Graphics2D) g0.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);

        // 가 본 방만 사각형으로 (안 가 본 방은 아예 그리지 않음)
        for (int y = 0; y < WORLD_ROWS; y++) {
            for (int x = 0; x < WORLD_COLS; x++) {
                if (!visited[y][x]) {
                    continue;
                }
                boolean isCurrent = (x == curRoomX && y == curRoomY);
                g.setColor(isCurrent ? CURRENT : VISITED);
                g.fillRect(mapX + x * cell + ROOM_GAP / 2, mapY + y * cell + ROOM_GAP / 2,
                        cell - ROOM_GAP, cell - ROOM_GAP);
            }
        }

        // 처음부터 보이는 표시: 갈림길 방("?") · 유물 방(금색 별). 가 본 방 위에도 겹쳐 그림
        for (int y = 0; y < WORLD_ROWS; y++) {
            for (int x = 0; x < WORLD_COLS; x++) {
                int rx = mapX + x * cell + ROOM_GAP / 2;
                int ry = mapY + y * cell + ROOM_GAP / 2;
                int size = cell - ROOM_GAP;
                double cx = rx + size / 2.0;
                double cy = ry + size / 2.0;
                if (special[y][x]) {
                    drawQuestion(g, cx, cy, size);
                }
                if (relic[y][x]) {
                    g.setColor(RELIC);
                    g.fill(star(cx, cy, size * 0.42));
                }
            }
        }
        g.setStroke(new BasicStroke(1f));

        // 오른쪽 빈자리에 표시 설명
        int lx = mapX + cell * WORLD_COLS + 14;
        int ly = mapY + 8;
        g.setFont(Theme.font(Font.PLAIN, 11));
        int s = 12;
        g.setColor(CURRENT);
        g.fillRect(lx, ly, s, s);
        g.setColor(Theme.TEXT);
        g.drawString("러너가 있는 방", lx + s + 6, ly + 10);
        ly += 20;
        g.setColor(VISITED);
        g.fillRect(lx, ly, s, s);
        g.setColor(Theme.TEXT);
        g.drawString("가 본 방", lx + s + 6, ly + 10);
        ly += 20;
        drawQuestion(g, lx + s / 2.0, ly + s / 2.0, s + 2);
        g.setFont(Theme.font(Font.PLAIN, 11));
        g.setColor(Theme.TEXT);
        g.drawString("무언가 있는 방", lx + s + 6, ly + 10);
        ly += 20;
        g.setColor(RELIC);
        g.fill(star(lx + s / 2.0, ly + s / 2.0, s * 0.5));
        g.setColor(Theme.TEXT);
        g.drawString("유물", lx + s + 6, ly + 10);
        g.dispose();
        Graphics gb = g0;

        // 테두리
        gb.setColor(Theme.PANEL_BORDER);
        gb.drawRect(0, 0, getWidth() - 1, getHeight() - 1);
    }

    // 방 칸 가운데에 "?" (칸 크기에 맞춘 굵은 글자)
    private static void drawQuestion(Graphics2D g, double cx, double cy, int size) {
        g.setFont(Theme.font(Font.BOLD, Math.max(12, size + 4)));
        java.awt.FontMetrics fm = g.getFontMetrics();
        g.setColor(SPECIAL);
        g.drawString("?", (float) (cx - fm.stringWidth("?") / 2.0), (float) (cy + fm.getAscent() / 2.0 - 3));
    }

    // 별 (꼭짓점 5개)
    private static Path2D star(double cx, double cy, double r) {
        Path2D p = new Path2D.Double();
        for (int i = 0; i < 10; i++) {
            double a = -Math.PI / 2 + i * Math.PI / 5;
            double rr = (i % 2 == 0) ? r : r * 0.45;
            double px = cx + Math.cos(a) * rr;
            double py = cy + Math.sin(a) * rr;
            if (i == 0) {
                p.moveTo(px, py);
            } else {
                p.lineTo(px, py);
            }
        }
        p.closePath();
        return p;
    }
}
