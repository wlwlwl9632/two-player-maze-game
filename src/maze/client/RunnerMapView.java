package maze.client;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RadialGradientPaint;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;

import javax.swing.JComponent;
import javax.swing.Timer;

import maze.common.MazeMap;
import maze.common.Protocol;

// 러너 화면의 미로 부분
// - 맵 그림 위에 러너를 그리고, 러너를 따라 화면(카메라)이 움직인다
// - 러너 주변만 밝고 나머지는 어둡다
// - 위치는 서버가 보낸 POS를 받았을 때만 바뀐다 (setRunner)
public class RunnerMapView extends JComponent {

    private static final long serialVersionUID = 1L;

    // 화면에 보이는 영역 크기
    public static final int VIEW_W = 496;
    public static final int VIEW_H = 386;

    // 화면에 그릴 한 칸의 세로 크기(px). 가로는 맵 그림의 칸 비율을 따른다
    private static final double CELL_H = 60;

    private static final int STEP_MS = 160;       // 한 칸 이동 애니메이션 시간
    private static final double LIGHT_RADIUS = 3.4; // 밝은 영역 반지름 (칸 수)
    private static final int SHAKE_MS = 260;      // 장애물에 부딪혔을 때 흔들림
    private static final int FLASH_MS = 320;      // 장애물에 부딪혔을 때 붉은 번쩍임

    private MazeMap map;                          // 지금 방 (방을 옮기면 setMap으로 바뀐다)
    private final RunnerSprites sprites = RunnerSprites.get();
    private double cellW;
    private final double cellH = CELL_H;
    private BufferedImage scaledMap;              // 화면 크기에 맞게 미리 줄여 둔 맵 그림
    // 방마다 줄여 둔 그림 (갔던 방에 다시 들어갈 때 다시 줄이지 않도록)
    private final java.util.Map<String, BufferedImage> scaledCache = new java.util.HashMap<>();

    // 러너 상태
    private boolean placed = false;
    private String dir = Protocol.UP;
    private double fromX, fromY;                  // 애니메이션 시작 칸
    private double toX, toY;                      // 애니메이션 도착 칸
    private long stepStart = 0;
    private boolean stepping = false;
    // 이동 중에 도착한 다음 위치들. 지금 한 칸을 다 걸은 뒤 차례로 걷는다
    private final java.util.ArrayDeque<Object[]> pending = new java.util.ArrayDeque<>();

    // 효과
    private long hitTime = -1;
    private String overlayTitle = null;
    private String overlaySub = null;
    private Color overlayColor = Theme.GOLD;

    private final Timer frameTimer;

    public RunnerMapView(MazeMap map) {
        setPreferredSize(new Dimension(VIEW_W, VIEW_H));
        setOpaque(true);
        setMap(map);

        // 화면 갱신 (약 60fps)
        frameTimer = new Timer(16, e -> repaint());
        frameTimer.start();
    }

    // 방을 옮김 (ROOM). 뒤이어 오는 POS로 러너가 새 방에 바로 놓인다
    public void setMap(MazeMap newMap) {
        this.map = newMap;
        // 그림이 없는 방은 칸 그림을 이어 붙여 만든 그림 (RoomImages)
        BufferedImage img = RoomImages.get(newMap);
        if (img != null) {
            // 그림의 칸 비율 그대로 (예: 128x110 이면 가로가 조금 더 넓은 칸)
            double srcCellW = (double) img.getWidth() / newMap.getWidth();
            double srcCellH = (double) img.getHeight() / newMap.getHeight();
            cellW = srcCellW * (cellH / srcCellH);
            scaledMap = scaledCache.get(newMap.getName());
            if (scaledMap == null) {
                scaledMap = scale(img,
                        (int) Math.round(cellW * newMap.getWidth()),
                        (int) Math.round(cellH * newMap.getHeight()));
                scaledCache.put(newMap.getName(), scaledMap);
            }
        } else {
            cellW = cellH;
            scaledMap = null;   // 그림이 없으면 칸을 색으로 그린다
        }
        // 다른 방이므로 걷던 애니메이션은 버리고, 다음 POS에서 바로 놓는다
        pending.clear();
        stepping = false;
        placed = false;
    }

    // ---------------- 서버 메시지 반영 ----------------

    // 러너 위치 · 방향 (POS)
    public void setRunner(int x, int y, String newDir) {
        // 처음이거나, 마지막으로 받은 칸에서 한 칸보다 멀면(다시 시작 등) 바로 옮김
        // (애니메이션 중간 위치가 아니라 '받은 칸' 기준으로 거리를 재야
        //  방향키를 번갈아 누를 때 순간이동으로 잘못 판단하지 않는다)
        int[] last = lastTarget();
        if (!placed || Math.abs(last[0] - x) + Math.abs(last[1] - y) > 1) {
            pending.clear();
            fromX = toX = x;
            fromY = toY = y;
            stepping = false;
            placed = true;
            dir = newDir;
            return;
        }
        // 걷는 중이면 지금 칸을 다 걸은 뒤에 이어서 (대각선으로 미끄러지지 않게)
        if (stepping || !pending.isEmpty()) {
            pending.add(new Object[] { x, y, newDir });
            return;
        }
        startStep(x, y, newDir);
    }

    // 마지막으로 받은(또는 걷고 있는) 목표 칸
    private int[] lastTarget() {
        if (!pending.isEmpty()) {
            Object[] p = pending.peekLast();
            return new int[] { (int) p[0], (int) p[1] };
        }
        return new int[] { (int) toX, (int) toY };
    }

    // 지금 칸(toX, toY)에서 (x, y)로 한 칸 걷기 시작. 같은 칸이면 방향만 바꿈
    private void startStep(int x, int y, String newDir) {
        dir = newDir;
        if (toX == x && toY == y) {
            stepping = false;
            return;
        }
        fromX = toX;
        fromY = toY;
        toX = x;
        toY = y;
        stepStart = System.currentTimeMillis();
        stepping = true;
    }

    // 장애물에 부딪힘
    public void hit() {
        hitTime = System.currentTimeMillis();
    }

    // 화면 가운데 큰 글씨 (게임 오버 · 탈출 성공). title이 null이면 지움
    public void setOverlay(String title, String sub, Color color) {
        overlayTitle = title;
        overlaySub = sub;
        overlayColor = color;
    }

    public void stop() {
        frameTimer.stop();
    }

    // ---------------- 위치 계산 ----------------

    private double progress() {
        if (!stepping) {
            return 1;
        }
        double t = (System.currentTimeMillis() - stepStart) / (double) STEP_MS;
        if (t >= 1) {
            stepping = false;
            // 기다리던 다음 칸이 있으면 이어서 걷기 (방향만 바뀌는 것은 바로 처리)
            while (!stepping && !pending.isEmpty()) {
                Object[] next = pending.poll();
                startStep((int) next[0], (int) next[1], (String) next[2]);
            }
            return stepping ? 0 : 1;
        }
        return t;
    }

    // ---------------- 그리기 ----------------

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);

        int w = getWidth();
        int h = getHeight();
        g2.setClip(new RoundRectangle2D.Float(0, 0, w, h, 10, 10));
        g2.setColor(Color.BLACK);
        g2.fillRect(0, 0, w, h);

        double t = progress();
        double rx = fromX + (toX - fromX) * t;
        double ry = fromY + (toY - fromY) * t;

        // 러너 중심의 맵 좌표(px)
        double px = (rx + 0.5) * cellW;
        double py = (ry + 0.5) * cellH;

        // 카메라: 러너를 가운데에 두되 맵 밖은 되도록 안 보이게
        double mapW = cellW * map.getWidth();
        double mapH = cellH * map.getHeight();
        double camX = cameraOffset(px, mapW, w);
        double camY = cameraOffset(py, mapH, h);

        // 장애물 충돌 흔들림
        long now = System.currentTimeMillis();
        double shake = 0;
        if (hitTime > 0 && now - hitTime < SHAKE_MS) {
            double k = 1 - (now - hitTime) / (double) SHAKE_MS;
            shake = Math.sin((now - hitTime) / 18.0) * 5 * k;
        }

        AffineTransform base = g2.getTransform();
        g2.translate(-camX + shake, -camY);

        // 맵
        if (scaledMap != null) {
            g2.drawImage(scaledMap, 0, 0, null);
        } else {
            drawTiles(g2);
        }
        drawSpecialTiles(g2);

        // 러너
        if (placed) {
            drawRunner(g2, rx, ry, t);
        }

        g2.setTransform(base);

        // 어둠: 러너 둘레만 밝게
        float sx = (float) (px - camX + shake);
        float sy = (float) (py - camY);
        float radius = (float) (cellH * LIGHT_RADIUS);
        g2.setPaint(new RadialGradientPaint(sx, sy, radius,
                new float[] { 0f, 0.35f, 0.75f, 1f },
                new Color[] {
                        new Color(0, 0, 0, 0),
                        new Color(0, 0, 0, 40),
                        new Color(0, 0, 0, 200),
                        new Color(0, 0, 0, 238) }));
        g2.fillRect(0, 0, w, h);

        // 따뜻한 빛
        g2.setPaint(new RadialGradientPaint(sx, sy, (float) (cellH * 2.2),
                new float[] { 0f, 1f },
                new Color[] { new Color(255, 170, 90, 38), new Color(255, 170, 90, 0) }));
        g2.fillRect(0, 0, w, h);

        // 장애물 충돌: 붉은 번쩍임
        if (hitTime > 0 && now - hitTime < FLASH_MS) {
            int alpha = (int) (110 * (1 - (now - hitTime) / (double) FLASH_MS));
            g2.setColor(new Color(200, 30, 30, alpha));
            g2.fillRect(0, 0, w, h);
        }

        // 게임 오버 · 탈출 성공
        if (overlayTitle != null) {
            drawOverlay(g2, w, h);
        }

        // 테두리
        g2.setClip(null);
        g2.setColor(Theme.PANEL_BORDER);
        g2.setStroke(new BasicStroke(1f));
        g2.draw(new RoundRectangle2D.Float(0, 0, w - 1, h - 1, 10, 10));

        g2.dispose();
    }

    // 맵이 화면보다 크면 러너를 따라가고(맵 끝에서는 멈춤), 작으면 가운데 정렬
    private static double cameraOffset(double target, double mapSize, double viewSize) {
        if (mapSize <= viewSize) {
            return (mapSize - viewSize) / 2;
        }
        double cam = target - viewSize / 2;
        return Math.max(0, Math.min(cam, mapSize - viewSize));
    }

    // 러너 그리기 (발이 칸 아래쪽에 오도록)
    private void drawRunner(Graphics2D g2, double rx, double ry, double t) {
        BufferedImage img;
        if (stepping) {
            int frame = (int) (t * RunnerSprites.WALK_FRAMES);
            img = sprites.getWalk(dir, frame);
        } else {
            img = sprites.getStand(dir);
        }

        double cx = (rx + 0.5) * cellW;
        double bottom = (ry + 1) * cellH - cellH * 0.08;

        // 발밑 그림자
        g2.setColor(new Color(0, 0, 0, 90));
        double shadowW = cellW * 0.5;
        g2.fillOval((int) (cx - shadowW / 2), (int) (bottom - cellH * 0.08),
                (int) shadowW, (int) (cellH * 0.16));

        if (img == null) {
            // 캐릭터 그림이 없을 때 대신 원을 그림
            g2.setColor(Theme.OBSERVER_COLOR);
            int r = (int) (cellH * 0.6);
            g2.fillOval((int) (cx - r / 2.0), (int) (bottom - r), r, r);
            return;
        }
        double drawH = cellH * 1.15;
        double drawW = drawH * img.getWidth() / img.getHeight();
        g2.drawImage(img, (int) Math.round(cx - drawW / 2), (int) Math.round(bottom - drawH),
                (int) Math.round(drawW), (int) Math.round(drawH), null);
    }

    // 맵 그림이 없을 때: 칸을 색으로
    private void drawTiles(Graphics2D g2) {
        for (int y = 0; y < map.getHeight(); y++) {
            for (int x = 0; x < map.getWidth(); x++) {
                g2.setColor(map.getTile(x, y) == MazeMap.WALL
                        ? new Color(0x2B3045) : new Color(0x565D78));
                g2.fill(cellRect(x, y, 1));
            }
        }
    }

    // 그림에 없는 칸 (장애물 · 출구)은 그 위에 따로 그린다
    // 나중에 사물 이미지가 생기면 여기서 이미지로 바꾸면 된다
    private void drawSpecialTiles(Graphics2D g2) {
        for (int y = 0; y < map.getHeight(); y++) {
            for (int x = 0; x < map.getWidth(); x++) {
                char tile = map.getTile(x, y);
                if (tile == MazeMap.OBSTACLE) {
                    g2.setColor(new Color(0x7A5230));
                    g2.fill(cellRect(x, y, 6));
                    g2.setColor(new Color(0x3E2914));
                    g2.setStroke(new BasicStroke(3f));
                    RoundRectangle2D r = cellRect(x, y, 6);
                    g2.drawLine((int) r.getX(), (int) r.getY(), (int) r.getMaxX(), (int) r.getMaxY());
                    g2.drawLine((int) r.getMaxX(), (int) r.getY(), (int) r.getX(), (int) r.getMaxY());
                } else if (tile == MazeMap.DOOR) {
                    // 닫힌 문 (임시 그림: 나무 문짝). 서버가 TILE로 바닥으로 바꾸면 다음 프레임부터 사라진다
                    g2.setColor(new Color(0x5B4632));
                    g2.fill(cellRect(x, y, 3));
                    g2.setColor(new Color(0x2A1F18));
                    g2.setStroke(new BasicStroke(3f));
                    RoundRectangle2D r = cellRect(x, y, 3);
                    for (int i = 1; i <= 3; i++) {
                        int lx = (int) (r.getX() + r.getWidth() * i / 4);
                        g2.drawLine(lx, (int) r.getY(), lx, (int) r.getMaxY());
                    }
                } else if (tile == MazeMap.EXIT) {
                    g2.setColor(new Color(60, 200, 90, 120));
                    g2.fill(cellRect(x, y, 4));
                    g2.setColor(new Color(90, 230, 120));
                    g2.setStroke(new BasicStroke(2f));
                    g2.draw(cellRect(x, y, 4));
                }
            }
        }
    }

    private RoundRectangle2D cellRect(int x, int y, double inset) {
        return new RoundRectangle2D.Double(x * cellW + inset, y * cellH + inset,
                cellW - inset * 2, cellH - inset * 2, 6, 6);
    }

    private void drawOverlay(Graphics2D g2, int w, int h) {
        g2.setColor(new Color(10, 12, 20, 170));
        g2.fillRect(0, 0, w, h);

        g2.setFont(Theme.font(Font.BOLD, 30));
        FontMetrics fm = g2.getFontMetrics();
        g2.setColor(overlayColor);
        g2.drawString(overlayTitle, (w - fm.stringWidth(overlayTitle)) / 2, h / 2 - 4);

        if (overlaySub != null) {
            g2.setFont(Theme.font(Font.PLAIN, 14));
            fm = g2.getFontMetrics();
            g2.setColor(Theme.TEXT);
            g2.drawString(overlaySub, (w - fm.stringWidth(overlaySub)) / 2, h / 2 + 26);
        }
    }

    // 큰 그림을 한 번만 부드럽게 줄여 둔다 (매 프레임 줄이면 느림)
    private static BufferedImage scale(BufferedImage src, int w, int h) {
        BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = out.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        // 한 번에 크게 줄이면 거칠어지므로 반씩 여러 번 줄임
        BufferedImage cur = src;
        int cw = src.getWidth();
        int ch = src.getHeight();
        while (cw / 2 >= w && ch / 2 >= h) {
            cw /= 2;
            ch /= 2;
            BufferedImage half = new BufferedImage(cw, ch, BufferedImage.TYPE_INT_ARGB);
            Graphics2D hg = half.createGraphics();
            hg.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            hg.drawImage(cur, 0, 0, cw, ch, null);
            hg.dispose();
            cur = half;
        }
        g.drawImage(cur, 0, 0, w, h, null);
        g.dispose();
        return out;
    }
}
