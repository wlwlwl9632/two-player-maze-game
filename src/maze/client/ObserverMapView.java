package maze.client;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Image;
import java.awt.image.BufferedImage;
import java.util.Arrays;

import javax.swing.ImageIcon;
import javax.swing.JPanel;

import maze.common.MazeMap;
import maze.common.Protocol;

// 관찰자 화면의 지도 (책상 위 핸드폰을 펼치면 보인다)
// ※ 지금은 칸 단위 지도. 방 구조가 정해지면 방 단위 지도(가 본 방만 표시)로 바꿀 예정
// - 맵 전체를 한 화면에 보여 준다 (러너 화면과 달리 화면이 움직이지 않음)
// - 서버가 EXPLORED로 알려 준 칸만 보이고, 나머지는 어둡게 가린다
// - 러너의 현재 위치(POS)를 표시한다
// - 메시지를 받을 때만 repaint() 하므로 Timer가 필요 없다
public class ObserverMapView extends JPanel {

    private static final long serialVersionUID = 1L;

    private static final int PADDING = 10;

    private static final Color UNKNOWN = new Color(0x0B0D14);     // 아직 탐색하지 않은 칸
    private static final Color GRID = new Color(0x262A3A);        // 칸 경계선

    private MazeMap map;        // 러너가 있는 방 (방을 옮기면 setMap으로 바뀐다)
    private int cols;           // 가로 칸 수
    private int rows;           // 세로 칸 수
    private final int viewW;    // 이 지도가 배치될 크기
    private final int viewH;

    // 지도를 그릴 위치와 크기 (생성자에서 한 번 계산)
    private int mapX;
    private int mapY;
    private int mapW;
    private int mapH;
    private Image mapImage;     // 지도 크기에 맞게 미리 줄여 둔 맵 그림 (없으면 null)

    // 밝혀진 칸 (explored[y][x], 서버 · MazeMap과 같은 순서)
    private boolean[][] explored;

    // 러너 위치
    private boolean placed = false;
    private int runnerX;
    private int runnerY;
    private String runnerDir = Protocol.UP;

    // viewW, viewH : 이 지도가 배치될 크기 (그 크기에 맞춰 지도를 그린다)
    public ObserverMapView(MazeMap map, int viewW, int viewH) {
        this.viewW = viewW;
        this.viewH = viewH;
        setPreferredSize(new Dimension(viewW, viewH));
        setBackground(Color.BLACK);
        setMap(map);
    }

    // 러너가 다른 방으로 옮김 (ROOM): 그 방 지도로 바꾸고 다시 어둡게 한다
    // (뒤이어 서버가 그 방에서 밝혀 둔 칸(EXPLORED)과 위치(POS)를 다시 보낸다)
    public void setMap(MazeMap map) {
        this.map = map;
        this.cols = map.getWidth();
        this.rows = map.getHeight();
        this.explored = new boolean[rows][cols];
        this.placed = false;

        // 지도 크기: 그림의 가로세로 비율을 지키면서 화면 안에 들어가게
        // 그림이 없는 방은 칸 그림을 이어 붙여 만든 그림 (RoomImages)
        BufferedImage img = RoomImages.get(map);
        int imgW = (img != null) ? img.getWidth() : cols;
        int imgH = (img != null) ? img.getHeight() : rows;

        int availW = viewW - PADDING * 2;
        int availH = viewH - PADDING * 2;
        // 먼저 세로에 맞춰 보고, 가로가 넘치면 가로에 맞춤
        mapH = availH;
        mapW = availH * imgW / imgH;
        if (mapW > availW) {
            mapW = availW;
            mapH = availW * imgH / imgW;
        }
        // 가운데 정렬
        mapX = (viewW - mapW) / 2;
        mapY = (viewH - mapH) / 2;

        // 그림은 여기서 한 번만 줄여 둔다 (그릴 때마다 줄이면 느리고 거칠다)
        // ImageIcon으로 감싸면 줄이는 작업이 끝날 때까지 기다려 준다 (ClientView 배경과 같은 방식)
        if (img != null) {
            mapImage = new ImageIcon(img.getScaledInstance(mapW, mapH, Image.SCALE_SMOOTH)).getImage();
        } else {
            mapImage = null;
        }
        repaint();
    }

    // ---------------- 서버 메시지 반영 ----------------

    // EXPLORED:x:y
    public void reveal(int x, int y) {
        if (x < 0 || y < 0 || x >= cols || y >= rows) {
            return;
        }
        explored[y][x] = true;
        repaint();
    }

    // POS:x:y:방향
    public void setRunner(int x, int y, String dir) {
        runnerX = x;
        runnerY = y;
        runnerDir = dir;
        placed = true;
        repaint();
    }

    // GAME_RESET: 지도를 다시 어둡게 (뒤이어 오는 EXPLORED, POS로 다시 채워짐)
    public void reset() {
        for (boolean[] row : explored) {
            Arrays.fill(row, false);
        }
        placed = false;
        repaint();
    }

    // ---------------- 칸 위치 ----------------

    // 칸의 왼쪽 · 위쪽 화면 좌표
    // 칸 크기를 먼저 구하면 소수점이 버려져 오차가 쌓이므로, 곱한 다음 나눈다
    private int cellLeft(int x) {
        return mapX + x * mapW / cols;
    }

    private int cellTop(int y) {
        return mapY + y * mapH / rows;
    }

    // ---------------- 그리기 ----------------

    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);    // 배경(검정) 칠하기

        // 1) 맵 그림 (그림이 없으면 칸을 색으로)
        if (mapImage != null) {
            g.drawImage(mapImage, mapX, mapY, this);
        } else {
            drawTiles(g);
        }

        // 2) 장애물 · 출구, 3) 아직 탐색하지 않은 칸 가리기
        for (int y = 0; y < rows; y++) {
            for (int x = 0; x < cols; x++) {
                int left = cellLeft(x);
                int top = cellTop(y);
                int w = cellLeft(x + 1) - left;
                int h = cellTop(y + 1) - top;

                if (!explored[y][x]) {
                    g.setColor(UNKNOWN);
                    g.fillRect(left, top, w, h);
                } else {
                    drawSpecialTile(g, map.getTile(x, y), left, top, w, h);
                }
            }
        }

        // 칸 경계선 (지도 읽기 쉽게)
        g.setColor(GRID);
        for (int x = 0; x <= cols; x++) {
            g.drawLine(cellLeft(x), mapY, cellLeft(x), mapY + mapH);
        }
        for (int y = 0; y <= rows; y++) {
            g.drawLine(mapX, cellTop(y), mapX + mapW, cellTop(y));
        }

        // 4) 러너 (가리기 다음에 그려야 러너가 가려지지 않는다)
        if (placed) {
            drawRunner(g);
        }

        // 테두리
        g.setColor(Theme.PANEL_BORDER);
        g.drawRect(0, 0, getWidth() - 1, getHeight() - 1);
    }

    // 러너: 주황색 원 + 캐릭터 그림
    private void drawRunner(Graphics g) {
        int left = cellLeft(runnerX);
        int top = cellTop(runnerY);
        int w = cellLeft(runnerX + 1) - left;
        int h = cellTop(runnerY + 1) - top;
        int size = Math.min(w, h);
        int cx = left + w / 2;
        int cy = top + h / 2;

        g.setColor(Theme.RUNNER_COLOR);
        g.drawOval(cx - size / 2, cy - size / 2, size - 1, size - 1);

        BufferedImage img = RunnerSprites.get().getStand(runnerDir);
        if (img == null) {
            // 캐릭터 그림이 없으면 점으로
            g.fillOval(cx - size / 4, cy - size / 4, size / 2, size / 2);
            return;
        }
        int drawH = h;
        int drawW = drawH * img.getWidth() / img.getHeight();
        g.drawImage(img, cx - drawW / 2, cy - drawH / 2, drawW, drawH, null);
    }

    // 맵 그림이 없을 때: 벽은 어둡게, 나머지는 밝게
    private void drawTiles(Graphics g) {
        for (int y = 0; y < rows; y++) {
            for (int x = 0; x < cols; x++) {
                if (map.getTile(x, y) == MazeMap.WALL) {
                    g.setColor(new Color(0x2B3045));
                } else {
                    g.setColor(new Color(0x565D78));
                }
                g.fillRect(cellLeft(x), cellTop(y),
                        cellLeft(x + 1) - cellLeft(x), cellTop(y + 1) - cellTop(y));
            }
        }
    }

    // 맵 그림에 없는 칸 (러너 화면과 같은 색)
    private void drawSpecialTile(Graphics g, char tile, int left, int top, int w, int h) {
        int m = Math.min(w, h) / 8;     // 칸 안쪽 여백
        if (tile == MazeMap.OBSTACLE) {
            g.setColor(new Color(0x7A5230));
            g.fillRect(left + m, top + m, w - m * 2, h - m * 2);
            g.setColor(new Color(0x3E2914));
            g.drawLine(left + m, top + m, left + w - m, top + h - m);
            g.drawLine(left + w - m, top + m, left + m, top + h - m);
        } else if (tile == MazeMap.EXIT) {
            g.setColor(new Color(60, 200, 90, 120));
            g.fillRect(left + m, top + m, w - m * 2, h - m * 2);
            g.setColor(new Color(90, 230, 120));
            g.drawRect(left + m, top + m, w - m * 2, h - m * 2);
        }
    }
}
