package maze.client;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics;
import java.util.Arrays;

import javax.swing.JPanel;

// 관찰자 화면의 지도 (책상 위 핸드폰을 펼치면 보인다)
// - 방 단위 지도: 전체 지도(world.txt)의 한 칸 = 방 하나
// - 러너가 가 본 방만 보이고, 지금 있는 방은 주황색으로 표시한다
// - 방 안에서의 위치 · 문은 그리지 않는다 (관찰자는 대략적인 위치만 알면 됨)
// - 서버가 보내는 ROOM:열:행을 받을 때마다 그 방을 "가 본 방"으로 기억한다
//   (서버는 고칠 필요 없음. 기억은 관찰자 클라이언트가 한다)
public class ObserverMapView extends JPanel {

    private static final long serialVersionUID = 1L;

    // 전체 지도 크기 (images/MazeMap.png와 같은 12열 x 14행, 바깥 테두리 포함)
    private static final int WORLD_COLS = 12;
    private static final int WORLD_ROWS = 14;

    private static final int PADDING = 10;
    private static final int ROOM_GAP = 2;      // 방 사이 틈 (방이 따로따로 보이게)

    private static final Color VISITED = new Color(0x7A8199);     // 가 본 방
    private static final Color CURRENT = Theme.RUNNER_COLOR;      // 지금 있는 방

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

    // GAME_RESET: 가 본 방을 모두 잊음 (뒤이어 서버가 시작 방 ROOM을 보낸다)
    public void reset() {
        for (boolean[] row : visited) {
            Arrays.fill(row, false);
        }
        curRoomX = -1;
        curRoomY = -1;
        repaint();
    }

    // ---------------- 그리기 ----------------

    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);    // 배경(검정) 칠하기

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

        // 테두리
        g.setColor(Theme.PANEL_BORDER);
        g.drawRect(0, 0, getWidth() - 1, getHeight() - 1);
    }
}
