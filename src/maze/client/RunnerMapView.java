package maze.client;

import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Composite;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RadialGradientPaint;
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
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
    private static final double DARK_ROOM_RADIUS = 1.3; // 기억 가시방: 공개가 끝난 뒤 밝은 영역 (칸 수)
    private static final int SHAKE_MS = 260;      // 장애물에 부딪혔을 때 흔들림
    private static final int FLASH_MS = 320;      // 장애물에 부딪혔을 때 붉은 번쩍임

    private MazeMap map;                          // 지금 방 (방을 옮기면 setMap으로 바뀐다)
    private final RunnerSprites sprites = RunnerSprites.get();
    private double cellW;
    private final double cellH = CELL_H;
    private BufferedImage scaledMap;              // 화면 크기에 맞게 미리 줄여 둔 맵 그림
    // 방마다 줄여 둔 그림 (갔던 방에 다시 들어갈 때 다시 줄이지 않도록)
    private final java.util.Map<String, BufferedImage> scaledCache = new java.util.HashMap<>();

    // 스위치 발판 그림 (꺼짐 · 켜짐)
    private static final int LIGHT_FADE_MS = 700;  // 불이 켜질 때 어둠이 걷히는 시간
    private final BufferedImage switchOff = Theme.loadImage("/images/tiles/switch_off.png");
    private final BufferedImage switchOn = Theme.loadImage("/images/tiles/switch_on.png");

    // 화살 함정 방: 방패 블록 (내려감 = 바닥 · 올라옴 = 벽)과 화살 그림
    private final BufferedImage blockDown = Theme.loadImage("/images/tiles/block_down.png");
    private final BufferedImage blockUp = Theme.loadImage("/images/tiles/block_up.png");
    private final BufferedImage arrowImg = Theme.loadImage("/images/tiles/arrow.png");
    // 열쇠 · 기계 · 잠긴 문
    private final BufferedImage keyImg = Theme.loadImage("/images/tiles/key.png");
    private final BufferedImage machineOff = Theme.loadImage("/images/tiles/machine_off.png");
    private final BufferedImage machineOn = Theme.loadImage("/images/tiles/machine_on.png");
    private final BufferedImage gateImg = Theme.loadImage("/images/tiles/gate.png");
    private boolean keyTaken = false;
    // 소지품 (ITEMS) · 포탈 켜짐 (PORTAL). 비석 밝기는 가진 유물 수로 정한다
    private java.util.Set<String> items = new java.util.LinkedHashSet<>();
    private boolean portalOn = false;
    private boolean gateOpen = false;
    private long gateOpenTime = 0;    // 문이 열리는 애니메이션용 (0이면 바로 열린 상태)
    // 관찰자 벽 (기계 방). 관찰자 화면에서는 칸을 클릭해 세우고 지운다
    private final BufferedImage guardImg = Theme.loadImage("/images/tiles/guard.png");
    // 회복 하트 (기믹 방을 풀면 기계 앞에 떨어짐)
    private final BufferedImage heartImg = Theme.loadImage("/images/hp.png");
    private int heartX = -1;
    private int heartY = -1;
    // 파이어볼 방: 파이어볼 · 문양 그림, 기계 블록 상태
    private final BufferedImage fireballImg = Theme.loadImage("/images/tiles/fireball.png");
    private final java.util.Map<Character, BufferedImage> glyphImgs = new java.util.HashMap<>();
    private int togglePhase = 0;          // 0: H 올라옴 · J 내려감, 1: 반대 (서버의 TOGGLES)
    private boolean togglesOff = false;   // TOGGLES:X — 번호를 맞혀 블록이 모두 내려감
    private boolean hideGlyphs = false;   // 관찰자 화면: 문양을 숨김 (러너가 조사해서 알려 줘야 함)
    // 러너가 조사해서 모양을 알게 된 문양 칸 ("방 이름:x:y"). 조사하기 전에는 모양 없이 흐릿한 자국만 보인다
    private final java.util.Set<String> revealedGlyphs = new java.util.HashSet<>();
    private final BufferedImage glyphUnknown = Theme.loadImage("/images/tiles/glyph_unknown.png");
    private java.util.List<int[]> guard = new java.util.ArrayList<>();
    private java.util.function.BiConsumer<Integer, Integer> guardClick;  // null이면 클릭 안 받음 (러너 화면)
    private int hoverX = -1;
    private int hoverY = -1;
    private double lastCamX;          // 마지막으로 그린 카메라 위치 (클릭한 칸 계산용)
    private double lastCamY;
    // 방패 블록 칸 (방 파일을 위 → 아래, 왼쪽 → 오른쪽으로 읽은 순서. 서버의 SHIELDS와 같은 순서)
    private final java.util.List<int[]> shieldCells = new java.util.ArrayList<>();
    private boolean[] shieldUp = new boolean[0];
    // 화살 {x, y, 방향(+1 아래 / -1 위), 날아가는중(1) / 예고(0)}
    private java.util.List<int[]> arrows = new java.util.ArrayList<>();
    private boolean lit = false;                  // 지금 방에 불이 켜져 있는지 (서버가 LIT으로 알려 줌)
    private long litTime = 0;                     // 불이 켜진 시각 (어둠이 걷히는 애니메이션용)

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

    // 기억 가시방 (PREVIEW): previewUntil 전까지 방 전체를 한 화면에 보여 주고,
    // 그 뒤에는 darkRoom이면 시야를 아주 좁게. 방을 옮기거나(setMap) 기믹을 풀면(endDarkRoom) 원래대로
    private long previewUntil = 0;
    private boolean darkRoom = false;
    private double darkSight = DARK_ROOM_RADIUS;   // 어두운 방 시야 (해킹 도움 SIGHT로 넓어짐)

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
        portalOn = false;   // 포탈 방이면 서버가 ROOM 뒤에 PORTAL을 보낸다
        laserAim = new int[0];  // 레이저 방이면 서버가 ROOM 뒤에 LASER를 보낸다
        laserSolved = false;
        // 새 방은 일단 어둡게. 불을 켜 둔 방이면 서버가 ROOM 바로 뒤에 LIT을 보낸다
        lit = false;
        // 함정 방이면 방패 블록 칸을 찾아 둔다 (상태는 서버가 SHIELDS로 보낸다)
        shieldCells.clear();
        for (int y = 0; y < newMap.getHeight(); y++) {
            for (int x = 0; x < newMap.getWidth(); x++) {
                if (newMap.getTile(x, y) == MazeMap.SHIELD) {
                    shieldCells.add(new int[] { x, y });
                }
            }
        }
        shieldUp = new boolean[shieldCells.size()];
        arrows = new java.util.ArrayList<>();
        // 열쇠 · 문 상태는 서버가 ROOM 바로 뒤에 KEY · GATE로 보낸다
        keyTaken = false;
        gateOpen = false;
        guard = new java.util.ArrayList<>();
        togglePhase = 0;
        togglesOff = false;
        heartX = -1;
        floorColors = null;     // 색 바닥은 그 방에서만 (지형주)
        cards = null;           // 카드도 그 방에서만 (서버가 CARD로 다시 보냄)
        shopItems = null;       // 가게 물건도 그 방에서만 (서버가 SHOP으로 다시 보냄)
        // 화살 · 관찰자 벽 · 파이어볼 방은 어둡지 않게 (함정을 보고 피해야 하므로 처음부터 밝다)
        // (기억 가시방처럼 어둠이 중요한 다른 기믹 방은 그대로 어둡다)
        String gimmickName = newMap.getProp("gimmick", "");
        // 카드 짝 맞추기 방도 밝게 (카드 10장을 한눈에 보고 외워야 하므로)
        // 수상한 남자 방도 밝게 (남자 3명의 생김새를 보고 설명해야 하므로)
        // 물건 줍기 가게도 밝게 (물건 이름을 읽어야 하므로)
        if (gimmickName.equals("arrows") || gimmickName.equals("guard") || gimmickName.equals("fireball")
                || gimmickName.equals("card_match") || gimmickName.equals("wanted_man")
                || gimmickName.equals("shop")
                || !newMap.getProp("laser_colors", "").isEmpty()
                || newMap.getIntProp("safe_path", 0) == 1
                || newMap.getIntProp("paint", 0) == 1) {           // 길 찾기 방도 밝게   // 레이저 방도 밝게 (레이저 색과 번호를 한눈에 봐야 하므로)
            lit = true;
            litTime = 0;
        }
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
        // 다른 방이므로 기억 가시방 효과도 끝 (그 방의 기믹이 필요하면 PREVIEW를 다시 보낸다)
        previewUntil = 0;
        darkRoom = false;
        darkSight = DARK_ROOM_RADIUS;   // 넓힌 시야도 원래대로 (도움 받은 방이면 서버가 다시 SIGHT를 보냄)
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

    // 기억 가시방: seconds초 동안 방 전체를 보여 주고, 그 뒤 이 방에서는 아주 어둡게 (PREVIEW)
    public void startPreview(int seconds) {
        previewUntil = System.currentTimeMillis() + seconds * 1000L;
        darkRoom = true;
    }

    // 해킹 도움: 어두운 방 시야를 cells칸 넓힘 (SIGHT)
    public void widenDarkSight(int cells) {
        darkSight = DARK_ROOM_RADIUS + cells;
    }

    // 기믹을 풀었음: 시야를 원래대로 (GIMMICK_CLEAR)
    public void endDarkRoom() {
        previewUntil = 0;
        darkRoom = false;
    }

    // 장애물에 부딪힘
    // 지금 방에 불이 켜짐 (LIT)
    // animate: 스위치를 방금 눌렀으면 true (어둠이 천천히 걷힘), 켜 둔 방에 다시 들어왔으면 false (바로 밝음)
    public void setLit(boolean animate) {
        if (lit) {
            return;
        }
        lit = true;
        litTime = animate ? System.currentTimeMillis() : 0;
    }

    // 방패 블록 상태 (SHIELDS). 블록마다 '1' 벽 / '0' 바닥
    public void setShields(String state) {
        for (int i = 0; i < shieldUp.length && i < state.length(); i++) {
            shieldUp[i] = state.charAt(i) == '1';
        }
    }

    // 회복 하트 (HEART:x:y). x < 0 이면 없음
    public void setHeart(int x, int y) {
        heartX = x;
        heartY = y;
    }

    public boolean isHeartAt(int x, int y) {
        return heartX >= 0 && heartX == x && heartY == y;
    }

    // 회복 하트: 바닥 위에서 위아래로 살짝 떠 있고 붉게 빛남
    private void drawHeart(Graphics2D g2) {
        if (heartX < 0 || heartImg == null) {
            return;
        }
        double cx = (heartX + 0.5) * cellW;
        double cy = (heartY + 0.5) * cellH + Math.sin(System.currentTimeMillis() / 280.0) * cellH * 0.06;
        g2.setPaint(new RadialGradientPaint((float) cx, (float) cy, (float) (cellH * 0.55),
                new float[] { 0f, 1f },
                new Color[] { new Color(255, 80, 100, 110), new Color(255, 80, 100, 0) }));
        g2.fillRect((int) (cx - cellH), (int) (cy - cellH), (int) (cellH * 2), (int) (cellH * 2));
        double size = cellH * 0.7;
        double w = size * heartImg.getWidth() / heartImg.getHeight();
        g2.drawImage(heartImg, (int) Math.round(cx - w / 2), (int) Math.round(cy - size / 2),
                (int) Math.round(w), (int) Math.round(size), null);
    }

    // 기계 블록 상태 (TOGGLES)
    public void setToggles(String state) {
        togglesOff = state.equals("X");
        togglePhase = state.equals("1") ? 1 : 0;
    }

    // 러너가 문양을 조사함: 이제 모양이 보인다
    public void revealGlyph(int x, int y) {
        revealedGlyphs.add(map.getName() + ":" + x + ":" + y);
    }

    // 처음부터 다시 시작: 다시 모르는 상태로
    public void clearRevealedGlyphs() {
        revealedGlyphs.clear();
    }

    // 관찰자 화면은 문양을 숨긴다
    // 길 찾기 방의 숨은 길(h)을 보여 줄지 (관찰자 화면만 true)
    private boolean showSafePath = false;

    public void setShowSafePath(boolean show) {
        showSafePath = show;
        repaint();
    }

    public void setHideGlyphs(boolean hide) {
        hideGlyphs = hide;
    }

    private BufferedImage glyphImage(char t) {
        if (!glyphImgs.containsKey(t)) {
            String name = t == MazeMap.GLYPH_TRIANGLE ? "triangle" : t == MazeMap.GLYPH_SQUARE ? "square"
                    : t == MazeMap.GLYPH_CIRCLE ? "circle" : t == MazeMap.GLYPH_CROSS ? "cross" : "star";
            glyphImgs.put(t, Theme.loadImage("/images/tiles/glyph_" + name + ".png"));
        }
        return glyphImgs.get(t);
    }

    // 관찰자 벽 (GUARD). "x,y;x,y"
    public void setGuard(String state) {
        java.util.List<int[]> list = new java.util.ArrayList<>();
        if (!state.isEmpty()) {
            for (String part : state.split(";")) {
                String[] f = part.split(",");
                if (f.length == 2) {
                    list.add(new int[] { Integer.parseInt(f[0]), Integer.parseInt(f[1]) });
                }
            }
        }
        guard = list;
    }

    // 관찰자 화면: 칸 클릭을 받는다 (클릭한 칸 좌표를 listener에 넘김)
    public void enableGuardClicks(java.util.function.BiConsumer<Integer, Integer> listener) {
        guardClick = listener;
        MouseAdapter m = new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                int[] c = cellAt(e.getX(), e.getY());
                if (c != null) {
                    guardClick.accept(c[0], c[1]);
                }
            }

            @Override
            public void mouseMoved(MouseEvent e) {
                int[] c = cellAt(e.getX(), e.getY());
                hoverX = (c != null) ? c[0] : -1;
                hoverY = (c != null) ? c[1] : -1;
            }

            @Override
            public void mouseExited(MouseEvent e) {
                hoverX = -1;
            }
        };
        addMouseListener(m);
        addMouseMotionListener(m);
        setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR));
    }

    // 화면 좌표 → 맵 칸 (맵 밖이면 null)
    private int[] cellAt(int sx, int sy) {
        int x = (int) Math.floor((sx + lastCamX) / cellW);
        int y = (int) Math.floor((sy + lastCamY) / cellH);
        if (x < 0 || y < 0 || x >= map.getWidth() || y >= map.getHeight()) {
            return null;
        }
        return new int[] { x, y };
    }

    // 화살 목록 (ARROWS). "x,y,방향,날아가는중;..."
    public void setArrows(String state) {
        java.util.List<int[]> list = new java.util.ArrayList<>();
        if (!state.isEmpty()) {
            for (String part : state.split(";")) {
                String[] f = part.split(",");
                if (f.length == 4) {
                    int dx = f[2].equals("R") ? 1 : f[2].equals("L") ? -1 : 0;
                    int dy = f[2].equals("D") ? 1 : f[2].equals("U") ? -1 : 0;
                    list.add(new int[] { Integer.parseInt(f[0]), Integer.parseInt(f[1]),
                            dx, dy, Integer.parseInt(f[3]) });
                }
            }
        }
        arrows = list;
    }

    // 소지품 (ITEMS)
    public void setItems(java.util.Set<String> items) {
        this.items = items;
        repaint();
    }

    // 지금 방 포탈이 켜졌는지 (PORTAL)
    public void setPortalOn(boolean on) {
        portalOn = on;
        repaint();
    }

    // 레이저 방 (LASER): 발사기마다 쏘는 번호판 순서, 풀었는지
    private int[] laserAim = new int[0];
    private boolean laserSolved = false;

    public void setLaser(int[] aim, boolean solved) {
        laserAim = aim;
        laserSolved = solved;
        repaint();
    }

    private static final java.util.Map<String, Color> LASER_COLORS = new java.util.HashMap<>();
    static {
        LASER_COLORS.put("red", new Color(255, 70, 70));
        LASER_COLORS.put("blue", new Color(80, 140, 255));
        LASER_COLORS.put("yellow", new Color(255, 225, 60));
        LASER_COLORS.put("orange", new Color(255, 150, 50));
        LASER_COLORS.put("green", new Color(70, 220, 110));
    }

    // 레이저 발사기 · 번호판 · 열쇠 장치 그림과 레이저 줄기
    private void drawLaserRoom(Graphics2D g2) {
        String[] colors = map.getProp("laser_colors", "").split(",");
        String[] numbers = map.getProp("laser_numbers", "").split(",");
        if (colors.length == 0 || colors[0].isEmpty()) {
            return;
        }
        java.util.List<int[]> emitters = new java.util.ArrayList<>();
        java.util.List<int[]> plates = new java.util.ArrayList<>();
        for (int y = 0; y < map.getHeight(); y++) {
            for (int x = 0; x < map.getWidth(); x++) {
                char t = map.getTile(x, y);
                if (t == MazeMap.LASER) {
                    emitters.add(new int[] { x, y });
                } else if (t == MazeMap.LASER_PLATE) {
                    plates.add(new int[] { x, y });
                } else if (t == MazeMap.KEY_DEVICE) {
                    drawCells(g2, Theme.loadImage("/images/tiles/key_device_" + (laserSolved ? "on" : "off") + ".png"),
                            x, y, 1, 1);
                }
            }
        }
        for (int i = 0; i < plates.size() && i < numbers.length; i++) {
            int[] p = plates.get(i);
            drawCells(g2, Theme.loadImage("/images/tiles/laser_plate_" + numbers[i].trim() + ".png"), p[0], p[1], 1, 1);
        }
        // 레이저 줄기: 발사기 총구(칸 오른쪽 끝) → 번호판 받는 구멍(칸 왼쪽 끝). 살짝 깜빡이는 빛
        java.awt.Stroke old = g2.getStroke();
        double pulse = 0.75 + 0.25 * Math.sin(System.currentTimeMillis() / 160.0);
        for (int i = 0; i < emitters.size() && i < colors.length; i++) {
            int target = i < laserAim.length ? laserAim[i] : 0;
            if (target >= plates.size()) {
                continue;
            }
            int[] e = emitters.get(i);
            int[] p = plates.get(target);
            Color c = LASER_COLORS.getOrDefault(colors[i].trim(), Color.WHITE);
            int x1 = (int) Math.round((e[0] + 0.95) * cellW);
            int y1 = (int) Math.round((e[1] + 0.51) * cellH);
            int x2 = (int) Math.round((p[0] + 0.12) * cellW);
            int y2 = (int) Math.round((p[1] + 0.55) * cellH);
            g2.setStroke(new BasicStroke(9f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g2.setColor(new Color(c.getRed(), c.getGreen(), c.getBlue(), (int) (70 * pulse)));
            g2.drawLine(x1, y1, x2, y2);
            g2.setStroke(new BasicStroke(3f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g2.setColor(new Color(c.getRed(), c.getGreen(), c.getBlue(), 230));
            g2.drawLine(x1, y1, x2, y2);
            g2.setStroke(new BasicStroke(1f));
            g2.setColor(new Color(255, 255, 255, 200));
            g2.drawLine(x1, y1, x2, y2);
        }
        g2.setStroke(old);
        // 발사기는 줄기 위에 (총구가 줄기를 덮게)
        for (int i = 0; i < emitters.size() && i < colors.length; i++) {
            int[] e = emitters.get(i);
            drawCells(g2, Theme.loadImage("/images/tiles/laser_emitter_" + colors[i].trim() + ".png"), e[0], e[1], 1, 1);
        }
    }

    private int relicCount() {
        if (items.contains("relic_mystic_full")) {
            return 4;
        }
        int n = 0;
        for (String id : new String[] { "relic_mystic", "relic_1", "relic_2", "relic_3" }) {
            if (items.contains(id)) {
                n++;
            }
        }
        return n;
    }

    // 그림 한 장을 칸 (x, y)부터 w x h 칸 크기로
    private void drawCells(Graphics2D g2, BufferedImage img, double x, double y, double w, double h) {
        if (img != null) {
            g2.drawImage(img, (int) Math.round(x * cellW), (int) Math.round(y * cellH),
                    (int) Math.round(w * cellW), (int) Math.round(h * cellH), null);
        }
    }

    // 90도 돌린 그림 (세로 벽에 다는 문). 한 번 만든 것은 다시 씀
    private final java.util.Map<BufferedImage, BufferedImage> rotatedCache = new java.util.HashMap<>();

    private BufferedImage rotated(BufferedImage src) {
        if (src == null) {
            return null;
        }
        return rotatedCache.computeIfAbsent(src, s -> {
            BufferedImage r = new BufferedImage(s.getHeight(), s.getWidth(), BufferedImage.TYPE_INT_ARGB);
            Graphics2D g = r.createGraphics();
            g.translate(s.getHeight(), 0);
            g.rotate(Math.PI / 2);
            g.drawImage(s, 0, 0, null);
            g.dispose();
            return r;
        });
    }

    // 같은 글자 칸이 이어진 덩어리의 크기 (포탈 2x3, 출구 2x1). (x, y)가 덩어리의 왼쪽 위일 때만 의미 있음
    private int[] blockSize(int x, int y, char t) {
        int w = 0;
        while (map.getTile(x + w, y) == t) {
            w++;
        }
        int h = 0;
        while (map.getTile(x, y + h) == t) {
            h++;
        }
        return new int[] { w, h };
    }

    // 열쇠를 얻었는지 (KEY)
    public void setKeyTaken(boolean taken) {
        keyTaken = taken;
    }

    // 문이 열렸는지 (GATE). animate: 방금 열었으면 창살이 올라가는 애니메이션
    public void setGateOpen(boolean open, boolean animate) {
        if (open && !gateOpen) {
            gateOpenTime = animate ? System.currentTimeMillis() : 0;
        }
        gateOpen = open;
    }

    public boolean isLit() {
        return lit;
    }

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
        lastCamX = camX;
        lastCamY = camY;

        // 장애물 충돌 흔들림
        long now = System.currentTimeMillis();
        double shake = 0;
        if (hitTime > 0 && now - hitTime < SHAKE_MS) {
            double k = 1 - (now - hitTime) / (double) SHAKE_MS;
            shake = Math.sin((now - hitTime) / 18.0) * 5 * k;
        }

        // 기억 가시방 공개 중: 카메라 대신 방 전체가 한 화면에 들어오게 줄여서 그린다
        boolean previewing = now < previewUntil;

        AffineTransform base = g2.getTransform();
        if (previewing) {
            double scale = Math.min(w / mapW, h / mapH);
            g2.translate((w - mapW * scale) / 2, (h - mapH * scale) / 2);
            g2.scale(scale, scale);
        } else {
            g2.translate(-camX + shake, -camY);
        }

        // 맵
        if (scaledMap != null) {
            g2.drawImage(scaledMap, 0, 0, null);
        } else {
            drawTiles(g2);
        }
        drawSpecialTiles(g2);
        drawFloorColors(g2);
        drawGuard(g2);
        drawHeart(g2);
        drawHover(g2);

        // 러너
        if (placed) {
            drawRunner(g2, rx, ry, t);
        }

        g2.setTransform(base);

        if (previewing) {
            // 공개 중에는 어둠 없이, 남은 초를 위에 크게
            drawPreviewCountdown(g2, w, now);
        } else {
            // 어둠: 러너 둘레만 밝게 (기억 가시방에서는 아주 좁게). 불이 켜진 방은 가장자리만 살짝 어둡게
            float sx = (float) (px - camX + shake);
            float sy = (float) (py - camY);
            // 불이 켜지는 중이면 0 → 1 (0: 어두운 방, 1: 밝은 방)
            float bright = 0f;
            if (lit) {
                bright = (litTime == 0) ? 1f
                        : (float) Math.min(1.0, (now - litTime) / (double) LIGHT_FADE_MS);
            }
            Composite oldComposite = g2.getComposite();
            if (bright < 1f) {
            float radius = (float) (cellH * (darkRoom ? darkSight : LIGHT_RADIUS));
            // 기억 가시방은 밝은 영역 밖을 완전히 검게 (조금이라도 비치면 가시가 보여 기억할 필요가 없어짐)
            int edgeAlpha = darkRoom ? 255 : 238;
            g2.setComposite(AlphaComposite.SrcOver.derive(1f - bright));
            g2.setPaint(new RadialGradientPaint(sx, sy, radius,
                    new float[] { 0f, 0.35f, 0.75f, 1f },
                    new Color[] {
                            new Color(0, 0, 0, 0),
                            new Color(0, 0, 0, 40),
                            new Color(0, 0, 0, darkRoom ? 235 : 200),
                            new Color(0, 0, 0, edgeAlpha) }));
            g2.fillRect(0, 0, w, h);
            // 어둠 속에서도 스위치 발판은 희미하게 보인다 (찾을 수 있도록)
            drawSwitchGlow(g2, camX - shake, camY);
            }
            if (bright > 0f) {
                g2.setComposite(AlphaComposite.SrcOver.derive(bright));
                g2.setPaint(new RadialGradientPaint(w / 2f, h / 2f, Math.max(w, h) * 0.75f,
                        new float[] { 0f, 0.6f, 1f },
                        new Color[] {
                                new Color(0, 0, 0, 0),
                                new Color(0, 0, 0, 25),
                                new Color(0, 0, 0, 90) }));
                g2.fillRect(0, 0, w, h);
            }
            g2.setComposite(oldComposite);

            // 화살 · 파이어볼은 어둠 위에 그린다 (어두운 방에서도 보여야 피할 수 있다)
            if (!arrows.isEmpty()) {
                g2.translate(-camX + shake, -camY);
                drawArrows(g2, now);
                g2.setTransform(base);
            }

            // 따뜻한 빛
            g2.setPaint(new RadialGradientPaint(sx, sy, (float) (cellH * 2.2),
                    new float[] { 0f, 1f },
                    new Color[] { new Color(255, 170, 90, 38), new Color(255, 170, 90, 0) }));
            g2.fillRect(0, 0, w, h);
        }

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

    // 기억 가시방 공개 중 안내 (임시 그림). 방 그림을 가리지 않게 왼쪽 위 구석에
    // (세로로 긴 방은 줄여 그리면 양옆이 비어서 그 자리에 들어간다)
    private void drawPreviewCountdown(Graphics2D g2, int w, long now) {
        int left = (int) Math.ceil((previewUntil - now) / 1000.0);
        g2.setColor(new Color(0, 0, 0, 190));
        g2.fillRoundRect(8, 8, 96, 72, 12, 12);
        g2.setColor(Theme.GOLD);
        g2.setFont(Theme.font(Font.BOLD, 13));
        FontMetrics fm = g2.getFontMetrics();
        String title = "기억하세요";
        g2.drawString(title, 8 + (96 - fm.stringWidth(title)) / 2, 30);
        g2.setFont(Theme.font(Font.BOLD, 30));
        fm = g2.getFontMetrics();
        String num = String.valueOf(left);
        g2.drawString(num, 8 + (96 - fm.stringWidth(num)) / 2, 68);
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
                if (tile == MazeMap.TOGGLE_A || tile == MazeMap.TOGGLE_B) {
                    // 기계 블록: 러너가 서 있는(가는) 칸은 올라오지 않는다 (서버와 같은 규칙)
                    boolean upNow = !togglesOff && (tile == MazeMap.TOGGLE_A) == (togglePhase == 0);
                    if (upNow && placed && (int) Math.round(toX) == x && (int) Math.round(toY) == y) {
                        upNow = false;
                    }
                    BufferedImage img = upNow ? blockUp : blockDown;
                    if (img != null) {
                        g2.drawImage(img, (int) Math.round(x * cellW), (int) Math.round(y * cellH),
                                (int) Math.round(cellW), (int) Math.round(cellH), null);
                    }
                } else if (MazeMap.isGlyph(tile)) {
                    // 관찰자: 아무것도 안 보임. 러너: 조사하기 전에는 흐릿한 자국만, 조사한 뒤에는 모양
                    BufferedImage img = hideGlyphs ? null
                            : revealedGlyphs.contains(map.getName() + ":" + x + ":" + y) ? glyphImage(tile)
                            : glyphUnknown;
                    if (img != null) {
                        g2.drawImage(img, (int) Math.round(x * cellW), (int) Math.round(y * cellH),
                                (int) Math.round(cellW), (int) Math.round(cellH), null);
                    }
                } else if (tile == MazeMap.CODE_MACHINE) {
                    BufferedImage img = gateOpen ? machineOn : machineOff;
                    if (img != null) {
                        g2.drawImage(img, (int) Math.round(x * cellW), (int) Math.round(y * cellH),
                                (int) Math.round(cellW), (int) Math.round(cellH), null);
                    }
                } else if (tile == MazeMap.KEY) {
                    // 아직 안 주운 열쇠: 위아래로 살짝 떠 있음
                    if (!keyTaken && keyImg != null) {
                        double bob = Math.sin(System.currentTimeMillis() / 300.0) * cellH * 0.06;
                        g2.drawImage(keyImg, (int) Math.round(x * cellW), (int) Math.round(y * cellH + bob),
                                (int) Math.round(cellW), (int) Math.round(cellH), null);
                    }
                } else if (tile == MazeMap.MACHINE) {
                    BufferedImage img = gateOpen ? machineOn : machineOff;
                    if (img != null) {
                        g2.drawImage(img, (int) Math.round(x * cellW), (int) Math.round(y * cellH),
                                (int) Math.round(cellW), (int) Math.round(cellH), null);
                    }
                } else if (tile == MazeMap.GATE) {
                    // 잠긴 문: 창살. 열리면 0.6초 동안 위로 올라가며 사라짐
                    double k = 0;
                    if (gateOpen) {
                        k = (gateOpenTime == 0) ? 1
                                : Math.min(1.0, (System.currentTimeMillis() - gateOpenTime) / 600.0);
                    }
                    if (k < 1 && gateImg != null) {
                        Composite oc = g2.getComposite();
                        g2.setComposite(AlphaComposite.SrcOver.derive((float) (1 - k)));
                        g2.drawImage(gateImg, (int) Math.round(x * cellW),
                                (int) Math.round(y * cellH - k * cellH * 0.6),
                                (int) Math.round(cellW), (int) Math.round(cellH), null);
                        g2.setComposite(oc);
                    }
                } else if (tile == MazeMap.SHIELD) {
                    BufferedImage img = isShieldUp(x, y) ? blockUp : blockDown;
                    if (img != null) {
                        g2.drawImage(img, (int) Math.round(x * cellW), (int) Math.round(y * cellH),
                                (int) Math.round(cellW), (int) Math.round(cellH), null);
                    }
                } else if (tile == MazeMap.SWITCH) {
                    BufferedImage img = lit ? switchOn : switchOff;
                    if (img != null) {
                        g2.drawImage(img, (int) Math.round(x * cellW), (int) Math.round(y * cellH),
                                (int) Math.round(cellW), (int) Math.round(cellH), null);
                    }
                } else if (tile == MazeMap.OBSTACLE) {
                    // 장애물 · 가시 (그림 gimmick/spike.png, 없으면 임시 그림: 갈색 상자)
                    if (!drawGimmickImage(g2, "spike", x, y)) {
                        g2.setColor(new Color(0x7A5230));
                        g2.fill(cellRect(x, y, 6));
                        g2.setColor(new Color(0x3E2914));
                        g2.setStroke(new BasicStroke(3f));
                        RoundRectangle2D r = cellRect(x, y, 6);
                        g2.drawLine((int) r.getX(), (int) r.getY(), (int) r.getMaxX(), (int) r.getMaxY());
                        g2.drawLine((int) r.getMaxX(), (int) r.getY(), (int) r.getX(), (int) r.getMaxY());
                    }
                } else if (tile == MazeMap.LEVER) {
                    // 레버 (그림 gimmick/lever.png, 없으면 임시 그림: 받침 + 손잡이)
                    if (!drawGimmickImage(g2, "lever", x, y)) {
                        RoundRectangle2D r = cellRect(x, y, 0);
                        double cx = r.getCenterX();
                        double cy = r.getCenterY();
                        g2.setColor(new Color(0x4A4F66));
                        g2.fillRoundRect((int) (cx - 14), (int) (cy + 6), 28, 10, 4, 4);
                        g2.setColor(new Color(0xC9A46A));
                        g2.setStroke(new BasicStroke(4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                        g2.drawLine((int) cx, (int) (cy + 8), (int) (cx + 12), (int) (cy - 14));
                        g2.setColor(new Color(0xE85B4B));
                        g2.fillOval((int) (cx + 7), (int) (cy - 19), 10, 10);
                    }
                } else if (tile == MazeMap.DEVICE) {
                    // 기믹 장치 (지형주). 조사하면 미니게임 창. 그림 gimmick/device.png, 폭탄 방은 bomb.png
                    // 없으면 임시 그림: 화면이 있는 작은 기계
                    if (!drawGimmickImage(g2, "bomb".equals(map.getProp("gimmick", "")) ? "bomb" : "device", x, y)) {
                        RoundRectangle2D r = cellRect(x, y, 14);
                        g2.setColor(new Color(0x3B4058));
                        g2.fill(r);
                        g2.setColor(new Color(0x8A90A8));
                        g2.setStroke(new BasicStroke(2f));
                        g2.draw(r);
                        double glow = 0.6 + 0.4 * Math.sin(System.currentTimeMillis() / 400.0);
                        g2.setColor(new Color(90, 200, 255, (int) (120 + 100 * glow)));
                        g2.fillRoundRect((int) (r.getX() + r.getWidth() * 0.18), (int) (r.getY() + r.getHeight() * 0.18),
                                (int) (r.getWidth() * 0.64), (int) (r.getHeight() * 0.42), 6, 6);
                    }
                } else if (tile == MazeMap.NOTE) {
                    // 쪽지 (지형주, 그림 gimmick/note.png, 없으면 임시 그림: 접힌 종이 한 장). 색은 조사해야 알 수 있게 모두 같은 그림
                    if (!drawGimmickImage(g2, "note", x, y)) {
                        RoundRectangle2D r = cellRect(x, y, 0);
                        int cx = (int) r.getCenterX();
                        int cy = (int) r.getCenterY();
                        int[] px = { cx - 11, cx + 5, cx + 11, cx + 11, cx - 11 };
                        int[] py = { cy - 13, cy - 13, cy - 7, cy + 13, cy + 13 };
                        g2.setColor(new Color(0xE8DFC8));
                        g2.fillPolygon(px, py, 5);
                        g2.setColor(new Color(0x8C7B5A));
                        g2.setStroke(new BasicStroke(1.5f));
                        g2.drawPolygon(px, py, 5);
                        g2.drawLine(cx + 5, cy - 13, cx + 5, cy - 7);
                        g2.drawLine(cx + 5, cy - 7, cx + 11, cy - 7);
                        g2.drawLine(cx - 6, cy - 2, cx + 6, cy - 2);   // 글씨 줄
                        g2.drawLine(cx - 6, cy + 4, cx + 6, cy + 4);
                    }
                } else if (tile == MazeMap.CARD) {
                    // 카드 (카드 짝 맞추기, 지형주). 서버가 CARD를 보내기 전에는 뒷면
                    int i = tileIndex(MazeMap.CARD, x, y);
                    String fruit = (cards != null && i >= 0 && i < cards.length) ? cards[i] : Protocol.CARD_BACK;
                    RoundRectangle2D r = cellRect(x, y, 0);
                    int ch = (int) (r.getHeight() * 0.86);
                    int cw = ch * 3 / 4;
                    CardFace.draw(g2, (int) (r.getCenterX() - cw / 2), (int) (r.getCenterY() - ch / 2), cw, ch, fruit);
                } else if (tile == MazeMap.DOLL) {
                    // 인형 (거짓말하는 인형, 지형주). 그림 doll1~4.png 위에 번호. 그림이 없으면 임시 그림: 동그란 머리 + 치마 몸
                    RoundRectangle2D r = cellRect(x, y, 0);
                    int cx = (int) r.getCenterX();
                    int top = (int) r.getY();
                    int h = (int) r.getHeight();
                    String no = String.valueOf(tileIndex(MazeMap.DOLL, x, y) + 1);
                    g2.setFont(Theme.font(Font.BOLD, Math.max(11, h / 4)));
                    if (drawGimmickImage(g2, "doll" + no, x, y)) {
                        // 그림 위 번호: 어떤 색 그림이든 보이게 오른쪽 아래 어두운 동그라미 안에
                        int d = h / 3;
                        int bx = (int) r.getMaxX() - d - 2;
                        int by = (int) r.getMaxY() - d - 2;
                        g2.setColor(new Color(20, 20, 30, 200));
                        g2.fillOval(bx, by, d, d);
                        g2.setColor(Color.WHITE);
                        FontMetrics fm = g2.getFontMetrics();
                        g2.drawString(no, bx + (d - fm.stringWidth(no)) / 2, by + (d + fm.getAscent() - fm.getDescent()) / 2);
                    } else {
                        g2.setColor(new Color(0xC0504D));                                  // 몸
                        g2.fillPolygon(new int[] { cx - h / 4, cx + h / 4, cx + h / 3, cx - h / 3 },
                                new int[] { top + h * 9 / 20, top + h * 9 / 20, top + h * 17 / 20, top + h * 17 / 20 }, 4);
                        g2.setColor(new Color(0xF2D3B3));                                  // 머리
                        g2.fillOval(cx - h / 6, top + h / 10, h / 3, h / 3);
                        g2.setColor(new Color(0x5A3A22));                                  // 머리카락
                        g2.fillArc(cx - h / 6, top + h / 10, h / 3, h / 3, 0, 180);
                        g2.setColor(Color.WHITE);                                          // 번호
                        g2.drawString(no, cx - g2.getFontMetrics().stringWidth(no) / 2, top + h * 4 / 5);
                    }
                } else if (tile == MazeMap.ITEM_SPOT) {
                    // 가게 물건 (물건 줍기, 지형주). 담은 물건 · SHOP 전에는 빈 바닥
                    // 그림 items/영어이름.png + 아래에 이름 띠 (가격표를 이름으로 찾으니까). 그림이 없으면 임시 그림: 나무 상자 + 이름
                    int i = tileIndex(MazeMap.ITEM_SPOT, x, y);
                    String item = (shopItems != null && i >= 0 && i < shopItems.length) ? shopItems[i] : "";
                    String file = ITEM_FILES.get(item);
                    if (!item.isEmpty() && file != null && drawGimmickImage(g2, "items/" + file, x, y)) {
                        RoundRectangle2D r = cellRect(x, y, 2);
                        g2.setFont(Theme.font(Font.BOLD, Math.max(10, (int) (r.getHeight() / 5))));
                        FontMetrics fm = g2.getFontMetrics();
                        int bh = fm.getHeight();
                        int by = (int) r.getMaxY() - bh;
                        g2.setColor(new Color(20, 20, 30, 190));
                        g2.fillRoundRect((int) r.getX(), by, (int) r.getWidth(), bh, 6, 6);
                        g2.setColor(Color.WHITE);
                        g2.drawString(item, (int) (r.getCenterX() - fm.stringWidth(item) / 2), by + fm.getAscent());
                    } else if (!item.isEmpty()) {
                        RoundRectangle2D r = cellRect(x, y, 6);
                        g2.setColor(new Color(0x9C6B3E));
                        g2.fill(r);
                        g2.setColor(new Color(0x5E3D1E));
                        g2.setStroke(new BasicStroke(2f));
                        g2.draw(r);
                        g2.setColor(Color.WHITE);
                        g2.setFont(Theme.font(Font.BOLD, Math.max(10, (int) (r.getHeight() / 4))));
                        int sw = g2.getFontMetrics().stringWidth(item);
                        g2.drawString(item, (int) (r.getCenterX() - sw / 2), (int) (r.getCenterY() + r.getHeight() / 10));
                    }
                } else if (tile == MazeMap.COUNTER) {
                    // 계산대 (지형주, 그림 gimmick/counter.png, 없으면 임시 그림: 회색 책상 + "계산"). 여기 서서 Ctrl = 계산
                    if (!drawGimmickImage(g2, "counter", x, y)) {
                        RoundRectangle2D r = cellRect(x, y, 4);
                        g2.setColor(new Color(0x4F5B6E));
                        g2.fill(r);
                        g2.setColor(new Color(0xC9D2E0));
                        g2.setStroke(new BasicStroke(2f));
                        g2.draw(r);
                        g2.setFont(Theme.font(Font.BOLD, Math.max(10, (int) (r.getHeight() / 4))));
                        int sw = g2.getFontMetrics().stringWidth("계산");
                        g2.drawString("계산", (int) (r.getCenterX() - sw / 2), (int) (r.getCenterY() + r.getHeight() / 10));
                    }
                } else if (tile >= '1' && tile <= '4') {
                    // 수상한 남자 (서버가 남자 자리 F를 그림 번호로 바꿈). 그림은 관찰자 현상수배 포스터와 같은 파일
                    BufferedImage man = Theme.loadImage("/images/wanted/man" + tile + ".png");
                    if (man != null) {
                        RoundRectangle2D r = cellRect(x, y, 0);
                        int mh = (int) r.getHeight();
                        int mw = mh * man.getWidth() / man.getHeight();     // 그림 비율 그대로 (140x160)
                        g2.drawImage(man, (int) (r.getCenterX() - mw / 2), (int) r.getY(), mw, mh, null);
                    }
                } else if (tile == MazeMap.ALTAR) {
                    // 제단 (지형주, 그림 gimmick/altar.png, 없으면 임시 그림: 돌 받침). 여기 서서 Ctrl = 위의 인형
                    if (!drawGimmickImage(g2, "altar", x, y)) {
                        RoundRectangle2D r = cellRect(x, y, 10);
                        g2.setColor(new Color(0x6E6A80));
                        g2.fillRoundRect((int) r.getX(), (int) (r.getCenterY()), (int) r.getWidth(), (int) (r.getHeight() / 2), 6, 6);
                        g2.setColor(new Color(0xA9A4C2));
                        g2.setStroke(new BasicStroke(2f));
                        g2.drawRoundRect((int) r.getX(), (int) (r.getCenterY()), (int) r.getWidth(), (int) (r.getHeight() / 2), 6, 6);
                    }
                } else if (tile == MazeMap.DOOR) {
                    // 닫힌 문 (그림 gimmick/door.png, 없으면 임시 그림: 나무 문짝). 서버가 TILE로 바닥으로 바꾸면 다음 프레임부터 사라진다
                    if (!drawGimmickImage(g2, "door", x, y)) {
                        g2.setColor(new Color(0x5B4632));
                        g2.fill(cellRect(x, y, 3));
                        g2.setColor(new Color(0x2A1F18));
                        g2.setStroke(new BasicStroke(3f));
                        RoundRectangle2D r = cellRect(x, y, 3);
                        for (int i = 1; i <= 3; i++) {
                            int lx = (int) (r.getX() + r.getWidth() * i / 4);
                            g2.drawLine(lx, (int) r.getY(), lx, (int) r.getMaxY());
                        }
                    }
                } else if (tile == MazeMap.LETTER) {
                    // 편지 (밟거나 보고 Ctrl → letter_text)
                    drawCells(g2, Theme.loadImage("/images/tiles/letter.png"), x, y, 1, 1);
                } else if (tile == MazeMap.KEY_DEVICE && map.getIntProp("paint", 0) == 1) {
                    // 칠하기 방 기계 (보고 Ctrl → 글씨가 맞으면 문이 열리고, 틀리면 칠한 칸이 모두 지워짐)
                    // 문이 열렸으면(잠긴 문 Z가 없으면) 초록 불
                    drawCells(g2, Theme.loadImage("/images/tiles/key_device_"
                            + (hasTile(MazeMap.LOCKED) ? "off" : "on") + ".png"), x, y, 1, 1);
                } else if (tile == MazeMap.PICKUP) {
                    // 주울 물건: 방 파일의 item= 이름 그림 (두루마리는 scroll_item). 위아래로 살짝 떠 있음
                    String id = map.getProp("item", "");
                    BufferedImage img = Theme.loadImage("/images/tiles/" + (id.equals("scroll") ? "scroll_item" : id) + ".png");
                    double bob = Math.sin(System.currentTimeMillis() / 300.0) * 0.06;
                    drawCells(g2, img, x, y + bob, 1, 1);
                } else if (tile == MazeMap.LOCKED || tile == MazeMap.UNLOCKED) {
                    // 아이템 문 (양쪽으로 열리는 문): door_style = iron / gold / relic
                    // 위 · 아래 가장자리처럼 가로로 붙은 문 칸은 한 장으로 넓게 (양쪽 문이 가운데에서 갈라짐)
                    String style = map.getProp("door_style", "iron");
                    BufferedImage img = Theme.loadImage("/images/tiles/door_" + style
                            + (tile == MazeMap.LOCKED ? "_closed" : "_open") + ".png");
                    boolean vertical = map.getTile(x - 1, y) != tile && map.getTile(x + 1, y) != tile
                            && (map.getTile(x, y - 1) == tile || map.getTile(x, y + 1) == tile);
                    if (vertical) {
                        // 왼쪽 · 오른쪽 가장자리처럼 세로로 붙은 문 칸은 90도 돌린 한 장 (위아래로 갈라짐)
                        if (map.getTile(x, y - 1) != tile) {
                            int h = 0;
                            while (map.getTile(x, y + h) == tile) {
                                h++;
                            }
                            drawCells(g2, rotated(img), x, y, 1, h);
                        }
                    } else if (map.getTile(x - 1, y) != tile) {
                        int w = 0;
                        while (map.getTile(x + w, y) == tile) {
                            w++;
                        }
                        drawCells(g2, img, x, y, w, 1);
                    }
                } else if (tile == MazeMap.PAINTED) {
                    // 칠한 바닥 (칠하기 방): 주황색
                    RoundRectangle2D r = cellRect(x, y, 2);
                    g2.setColor(new Color(255, 140, 30, 200));
                    g2.fill(r);
                    g2.setStroke(new BasicStroke(1.5f));
                    g2.setColor(new Color(200, 95, 10));
                    g2.draw(r);
                } else if (tile == MazeMap.SAFE_PATH && showSafePath) {
                    // 숨은 길: 관찰자 화면에만 은은하게 빛나는 칸
                    double glow = 0.75 + 0.25 * Math.sin(System.currentTimeMillis() / 300.0);
                    RoundRectangle2D r = cellRect(x, y, 4);
                    g2.setColor(new Color(255, 214, 90, (int) (95 * glow)));
                    g2.fill(r);
                    g2.setStroke(new BasicStroke(2f));
                    g2.setColor(new Color(255, 226, 120, (int) (220 * glow)));
                    g2.draw(r);
                } else if (tile == MazeMap.STELE) {
                    // 비석: 가진 유물 수(0~4)만큼 밝아짐
                    drawCells(g2, Theme.loadImage("/images/tiles/stele_" + relicCount() + ".png"), x, y, 1, 1);
                } else if (tile == MazeMap.PORTAL) {
                    // 포탈 (2x3칸 한 장): 왼쪽 위 칸에서 한 번만 그림
                    if (map.getTile(x - 1, y) != MazeMap.PORTAL && map.getTile(x, y - 1) != MazeMap.PORTAL) {
                        int[] wh = blockSize(x, y, MazeMap.PORTAL);
                        drawCells(g2, Theme.loadImage(portalOn ? "/images/tiles/portal_on.png"
                                : "/images/tiles/portal_off.png"), x, y, wh[0], wh[1]);
                    }
                }
                // 출구(E)는 배경(RoomImages)의 금빛 통로 그림(exit_up/right/down/left)으로 그려진다
            }
        }
        drawLaserRoom(g2);
        drawPaintAnswer(g2);
    }

    // 바닥 글씨 방: 칠해야 할 칸(paint_answer)을 흰 점선으로 (관찰자 화면만)
    // 지금 방에 이 글자 칸이 하나라도 있는지
    private boolean hasTile(char c) {
        for (int y = 0; y < map.getHeight(); y++) {
            for (int x = 0; x < map.getWidth(); x++) {
                if (map.getTile(x, y) == c) {
                    return true;
                }
            }
        }
        return false;
    }

    private void drawPaintAnswer(Graphics2D g2) {
        String answer = map.getProp("paint_answer", "");
        if (!showSafePath || answer.isEmpty()) {
            return;
        }
        String[] at = map.getProp("paint_at", "0,0").split(",");
        int ax = Integer.parseInt(at[0].trim());
        int ay = Integer.parseInt(at[1].trim());
        String[] rows = answer.split("/");
        java.awt.Stroke dash = new BasicStroke(2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND, 1f, new float[] { 5f, 4f }, 0f);
        for (int ry = 0; ry < rows.length; ry++) {
            for (int rx = 0; rx < rows[ry].length(); rx++) {
                if (rows[ry].charAt(rx) != 'X') {
                    continue;
                }
                RoundRectangle2D r = cellRect(ax + rx, ay + ry, 5);
                if (map.getTile(ax + rx, ay + ry) != MazeMap.PAINTED) {
                    g2.setColor(new Color(255, 255, 255, 45));
                    g2.fill(r);
                }
                g2.setStroke(dash);
                g2.setColor(new Color(255, 255, 255, 230));
                g2.draw(r);
            }
        }
    }

    // ---- 지형주 기믹 칸 그림 ----
    // 그림 파일: /images/gimmick/이름.png (128x110, 배경 투명. 칸 크기에 맞춰 늘려 그림)
    // 파일이 없으면 false → 부른 쪽이 원래 임시 그림(코드 그림)을 그린다.
    // Theme.loadImage가 없는 파일도 null로 기억해 두므로 매 프레임 파일을 다시 찾지 않는다
    private boolean drawGimmickImage(Graphics2D g2, String name, int x, int y) {
        BufferedImage img = Theme.loadImage("/images/gimmick/" + name + ".png");
        if (img == null) {
            return false;
        }
        g2.drawImage(img, (int) Math.round(x * cellW), (int) Math.round(y * cellH),
                (int) Math.round(cellW), (int) Math.round(cellH), null);
        return true;
    }

    // 물건 줍기 물건 이름 → 그림 파일 이름 (/images/gimmick/items/파일.png)
    // prices.txt는 서버 · 관찰자 책이 2칸(물건|가격)으로 읽어서 칸을 늘리지 않고 여기에 둔다. 물건을 늘리면 여기도 한 줄
    private static final java.util.Map<String, String> ITEM_FILES = new java.util.HashMap<>();
    static {
        ITEM_FILES.put("가위", "scissors");
        ITEM_FILES.put("종이책", "book");
        ITEM_FILES.put("우산", "umbrella");
        ITEM_FILES.put("시계", "clock");
        ITEM_FILES.put("컵", "cup");
        ITEM_FILES.put("모자", "hat");
        ITEM_FILES.put("장갑", "gloves");
        ITEM_FILES.put("열쇠고리", "keyring");
        ITEM_FILES.put("손전등", "flashlight");
        ITEM_FILES.put("공책", "notebook");
        ITEM_FILES.put("물병", "bottle");
        ITEM_FILES.put("인형", "teddy");
    }

    // 물건 그림 경로 (관찰자 책 가격 전단지도 러너 바닥과 같은 그림을 쓴다). 모르는 물건이면 null
    static String itemImagePath(String item) {
        String file = ITEM_FILES.get(item);
        return file == null ? null : "/images/gimmick/" + "items/" + file + ".png";
    }

    private boolean isShieldUp(int x, int y) {
        for (int i = 0; i < shieldCells.size(); i++) {
            int[] c = shieldCells.get(i);
            if (c[0] == x && c[1] == y) {
                return shieldUp[i];
            }
        }
        return false;
    }

    // 화살: 예고 중이면 날아갈 줄에 붉은 경고 줄을 깜빡이고, 날아가는 중이면 빛나는 화살
    // a = {x, y, dx, dy, 날아가는중}
    private void drawArrows(Graphics2D g2, long now) {
        Composite old = g2.getComposite();
        boolean blink = (now / 120) % 2 == 0;
        boolean fire = "fire".equals(map.getProp("arrow_style", ""));
        BufferedImage img = fire ? fireballImg : arrowImg;
        for (int[] a : arrows) {
            double cx = (a[0] + 0.5) * cellW;
            double cy = (a[1] + 0.5) * cellH;
            if (a[4] == 0) {
                // 예고: 날아갈 줄 전체에 옅은 붉은 줄 + 벽 속에서 깜빡이는 화살촉
                g2.setColor(fire ? new Color(255, 140, 30, blink ? 60 : 32) : new Color(255, 60, 60, blink ? 55 : 30));
                if (a[2] == 0) {
                    g2.fillRect((int) Math.round(a[0] * cellW + cellW * 0.3), 0,
                            (int) Math.round(cellW * 0.4), (int) Math.round(map.getHeight() * cellH));
                } else {
                    g2.fillRect(0, (int) Math.round(a[1] * cellH + cellH * 0.3),
                            (int) Math.round(map.getWidth() * cellW), (int) Math.round(cellH * 0.4));
                }
                cx += a[2] * cellW * 0.35;
                cy += a[3] * cellH * 0.35;
                g2.setComposite(AlphaComposite.SrcOver.derive(blink ? 0.9f : 0.45f));
            }
            // 빛 번짐
            g2.setPaint(new RadialGradientPaint((float) cx, (float) cy, (float) (cellH * 0.6),
                    new float[] { 0f, 1f },
                    new Color[] { new Color(255, 120, 80, 120), new Color(255, 120, 80, 0) }));
            g2.fillRect((int) (cx - cellH), (int) (cy - cellH), (int) (cellH * 2), (int) (cellH * 2));
            if (img != null) {
                AffineTransform t = g2.getTransform();
                g2.translate(cx, cy);
                // 그림은 위쪽을 향함. 날아가는 방향으로 돌린다
                g2.rotate(Math.atan2(a[2], -a[3]));
                // 칸보다 조금 크게 (불꽃이 옆 칸까지 번져 보이게)
                double k = fire ? 1.25 : 1.3;
                g2.drawImage(img, (int) Math.round(-cellW * k / 2), (int) Math.round(-cellH * k / 2),
                        (int) Math.round(cellW * k), (int) Math.round(cellH * k), null);
                g2.setTransform(t);
            }
            g2.setComposite(old);
        }
    }

    // 관찰자 벽: 푸른 기운이 도는 철벽
    private void drawGuard(Graphics2D g2) {
        for (int[] c : guard) {
            if (guardImg != null) {
                g2.drawImage(guardImg, (int) Math.round(c[0] * cellW), (int) Math.round(c[1] * cellH),
                        (int) Math.round(cellW), (int) Math.round(cellH), null);
            }
        }
    }

    // 관찰자 화면: 마우스가 올라간 칸 테두리
    // ---- 색 바닥 (5번 동물 색 바닥, 지형주) ----
    // 서버가 COLORS로 칸마다 색 번호를 보냄 (1 빨강 · 2 파랑 · 3 초록 · 4 검정 · 5 흰색, 0 = 색 없음)
    // 색약이어도 구분되게 칸 구석에 색 이름 첫 글자를 같이 그린다
    private static final Color[] FLOOR_COLORS = {
            null, new Color(220, 60, 60), new Color(60, 110, 235), new Color(60, 180, 85),
            new Color(15, 15, 18), new Color(245, 245, 245) };
    private int[][] floorColors = null;   // [y][x], 없으면 null

    // "12345:00110:…" → 칸마다 숫자. 빈 글이면 지움
    public void setFloorColors(String rows) {
        if (rows == null || rows.isEmpty()) {
            floorColors = null;
        } else {
            String[] lines = rows.split(":");
            floorColors = new int[lines.length][];
            for (int y = 0; y < lines.length; y++) {
                floorColors[y] = new int[lines[y].length()];
                for (int x = 0; x < lines[y].length(); x++) {
                    int c = lines[y].charAt(x) - '0';
                    floorColors[y][x] = (c >= 1 && c < FLOOR_COLORS.length) ? c : 0;
                }
            }
        }
        repaint();
    }

    // ---- 카드 짝 맞추기 (7번, 지형주) ----
    // 서버가 CARD:차례:카드10장:남은기회 를 보냄. 카드 번호 = 방의 C 칸을 위에서부터 줄 순서로
    private String[] cards = null;   // 없으면 null (모두 뒷면으로 그림)

    // "사과,?,?,포도,…" (뒷면은 ?). 빈 글이면 지움
    public void setCards(String list) {
        cards = (list == null || list.isEmpty()) ? null : list.split(",");
        repaint();
    }

    // ---- 물건 줍기 가게 (12번, 지형주) ----
    // 서버가 SHOP:물건,물건,,… 을 보냄. 물건 번호 = 방의 U 칸을 위에서부터 줄 순서로, 빈칸 = 이미 담음
    private String[] shopItems = null;   // 없으면 null (물건을 안 그림)

    public void setShop(String list) {
        // split(",", -1): 끝에 빈칸(담은 물건)이 있어도 칸 수가 줄지 않게
        shopItems = (list == null || list.isEmpty()) ? null : list.split(",", -1);
        repaint();
    }

    // (x, y) 칸이 그 글자(카드 C · 인형 I · 제단 A) 중 몇 번째인지 (위에서부터 줄 순서, 0부터. 아니면 -1)
    // 서버 기믹도 같은 순서로 번호를 매긴다
    private int tileIndex(char letter, int cx, int cy) {
        int i = 0;
        for (int y = 0; y < map.getHeight(); y++) {
            for (int x = 0; x < map.getWidth(); x++) {
                if (map.getTile(x, y) == letter) {
                    if (x == cx && y == cy) {
                        return i;
                    }
                    i++;
                }
            }
        }
        return -1;
    }

    private void drawFloorColors(Graphics2D g2) {
        if (floorColors == null) {
            return;
        }
        g2.setFont(Theme.font(Font.BOLD, 13));
        for (int y = 0; y < floorColors.length; y++) {
            for (int x = 0; x < floorColors[y].length; x++) {
                int c = floorColors[y][x];
                if (c == 0) {
                    continue;
                }
                int px = (int) Math.round(x * cellW);
                int py = (int) Math.round(y * cellH);
                int cw = (int) Math.round(cellW);
                int ch = (int) Math.round(cellH);
                Color col = FLOOR_COLORS[c];
                g2.setColor(new Color(col.getRed(), col.getGreen(), col.getBlue(), 170));
                g2.fillRect(px + 2, py + 2, cw - 4, ch - 4);
                g2.setColor(c == 5 ? Color.DARK_GRAY : Color.WHITE);
                g2.drawString(Protocol.FLOOR_COLOR_NAMES[c].substring(0, 1), px + 6, py + 18);
            }
        }
    }

    private void drawHover(Graphics2D g2) {
        if (guardClick == null || hoverX < 0) {
            return;
        }
        g2.setColor(new Color(120, 200, 255, 200));
        g2.setStroke(new BasicStroke(3f));
        g2.draw(cellRect(hoverX, hoverY, 3));
    }

    // 어두운 방의 스위치 발판: 문양 자리에 희미한 푸른 빛 (어둠 위에 그린다)
    private void drawSwitchGlow(Graphics2D g2, double camX, double camY) {
        // 천천히 깜빡임
        double pulse = 0.75 + 0.25 * Math.sin(System.currentTimeMillis() / 450.0);
        for (int y = 0; y < map.getHeight(); y++) {
            for (int x = 0; x < map.getWidth(); x++) {
                if (map.getTile(x, y) != MazeMap.SWITCH) {
                    continue;
                }
                float cx = (float) ((x + 0.5) * cellW - camX);
                float cy = (float) ((y + 0.47) * cellH - camY);
                g2.setPaint(new RadialGradientPaint(cx, cy, (float) (cellH * 0.55),
                        new float[] { 0f, 0.35f, 1f },
                        new Color[] {
                                new Color(150, 195, 240, (int) (150 * pulse)),
                                new Color(110, 160, 220, (int) (60 * pulse)),
                                new Color(110, 160, 220, 0) }));
                g2.fillRect((int) (cx - cellH), (int) (cy - cellH), (int) (cellH * 2), (int) (cellH * 2));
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
