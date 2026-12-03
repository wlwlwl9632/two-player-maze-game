package maze.client;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.List;
import java.util.Random;
import java.util.function.Consumer;

import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import javax.swing.Timer;

// 관찰자 해킹 미니게임 (핸드폰 안에서 열림)
//
// 밝은 통로 + 검은 벽으로 된 미로. 시작점(초록)에서 왼쪽 버튼을 누른 채로 끌어서 도착점(금색)까지 가면 성공
// 실패: 벽에 닿음 · 손을 뗌 · 창 밖으로 나감 · 시간 초과 · 해킹 중에 핸드폰을 내려놓음
//
// 미로는 해킹할 때마다 새로 만든다 (makeMaze). 글자 칸: # 벽, . 통로, S 시작, E 도착
// 갈림 칸 7x4 (통로 2칸 + 벽 1칸 = 3칸 간격) 위에서 왼쪽 열 → 오른쪽 열로 가는 구불구불한 한 줄 길
//
// 판정은 이 클라이언트가 하고, 결과(성공/실패)만 onResult로 알린다 (ObserverGameScreen이 서버로 보냄)
public class HackPanel extends JPanel {

    private static final long serialVersionUID = 1L;

    public static final int WIDTH = 440;
    public static final int HEIGHT = 280;

    private static final int CELL = 20;             // 미로 한 칸 (22x14칸 = 440x280 = 패널 크기)
    private static final int TIME_BAR_H = 7;        // 남은 시간 막대 (맨 위 벽 줄 위에 겹쳐 그림)
    private static final long TIME_LIMIT_MS = 10_000;   // 제한 시간 (해 보고 조절)
    private static final double STEP = 2.0;         // 벽 검사 간격(px). 직전 점 ~ 지금 점을 이만큼씩 잘라 본다

    // 미로 만들기: 갈림 칸(node) 하나 = 통로 2x2칸, 갈림 칸 사이 = 벽 1칸 (이어지면 그 벽을 통로로)
    private static final int NODES_X = 7;           // 1 + 7 x 3 = 22칸
    private static final int NODES_Y = 4;           // 1 + 4 x 3 = 13칸 (+ 맨 아래 벽 1줄 = 14)
    private static final int GAP = 3;               // 갈림 칸 간격 (통로 2 + 벽 1)
    private static final int MIN_NODES = 14;        // 길이 이보다 짧으면 다시 만듦 (너무 쉬운 길 방지, 전체 28개)
    private static final int MAZE_W = 22;
    private static final int MAZE_H = 14;

    private static final Color WALL = new Color(0x07080D);
    private static final Color PATH = new Color(0x9FE8FF);
    private static final Color START = new Color(0x4CD97B);
    private static final Color GOAL = Theme.GOLD;
    private static final Color TRAIL = new Color(0x2B6BFF);

    private enum State { IDLE, READY, DRAGGING, DONE }

    private final Consumer<Boolean> onResult;      // 결과 알림 (true 성공 / false 실패)
    private final Random random = new Random();
    private final Timer clock;                     // 남은 시간 확인 + 다시 그리기

    private char[][] maze;          // 이번 판 미로 (maze[y][x])
    private State state = State.IDLE;
    private long deadline;          // 이 시각이 지나면 시간 초과
    private Point last;             // 끄는 중 직전 마우스 위치
    private final List<Point> trail = new ArrayList<>();  // 지나온 길 (그리기용)
    private String message = "";    // 아래 안내 (결과 · 실패 이유)

    public HackPanel(Consumer<Boolean> onResult) {
        this.onResult = onResult;
        setPreferredSize(new Dimension(WIDTH, HEIGHT));
        // 자리가 모자라도 GridBagLayout이 10x10으로 줄여 버리지 않게 (줄면 미로 좌표가 어긋남)
        setMinimumSize(new Dimension(WIDTH, HEIGHT));
        setBackground(WALL);

        clock = new Timer(30, e -> {
            if ((state == State.READY || state == State.DRAGGING)
                    && System.currentTimeMillis() >= deadline) {
                finish(false, "시간 초과");
            }
            repaint();
        });

        MouseAdapter mouse = new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                if (state != State.READY || !SwingUtilities.isLeftMouseButton(e)) {
                    return;
                }
                // 시작점 위에서 눌러야 시작 (다른 곳을 누르면 무시, 다시 누를 수 있음)
                if (tileAt(e.getX(), e.getY()) == 'S') {
                    state = State.DRAGGING;
                    last = e.getPoint();
                    trail.clear();
                    trail.add(last);
                    message = "도착점(금색)까지 끌고 가세요";
                } else {
                    message = "초록 시작점에서 눌러 주세요";
                }
            }

            @Override
            public void mouseDragged(MouseEvent e) {
                if (state != State.DRAGGING) {
                    return;
                }
                // 끄는 동안에는 패널 밖으로 나가도 이벤트가 계속 온다 (좌표가 음수 · 폭보다 큼)
                // → mouseExited만 믿지 않고 직접 범위를 확인한다
                if (e.getX() < 0 || e.getY() < 0 || e.getX() >= getWidth() || e.getY() >= getHeight()) {
                    finish(false, "창 밖으로 나감");
                    return;
                }
                moveTo(e.getPoint());
            }

            @Override
            public void mouseReleased(MouseEvent e) {
                if (state == State.DRAGGING && SwingUtilities.isLeftMouseButton(e)) {
                    finish(false, "손을 뗌");
                }
            }

            @Override
            public void mouseExited(MouseEvent e) {
                if (state == State.DRAGGING) {
                    finish(false, "창 밖으로 나감");
                }
            }
        };
        addMouseListener(mouse);
        addMouseMotionListener(mouse);
    }

    // ---------------- 미로 만들기 ----------------

    // 해킹할 때마다 새 미로. 왼쪽 열의 아무 갈림 칸(S) → 오른쪽 열의 아무 갈림 칸(E)
    private char[][] makeMaze() {
        List<int[]> path = null;
        // 길이 너무 짧으면 다시 (보통 몇 번 안에 나옴. 혹시 몰라 횟수 제한)
        for (int tries = 0; tries < 100; tries++) {
            path = randomPath(random.nextInt(NODES_Y), random.nextInt(NODES_Y));
            if (path.size() >= MIN_NODES) {
                break;
            }
        }
        return carve(path);
    }

    // 무작위 깊이 우선 탐색: 갈 수 있는 이웃 중 아무 데나 가 보고, 막히면 한 칸 되돌아간다
    // 도착 칸에 닿은 순간의 스택 = 시작 → 도착 길 (같은 칸을 두 번 지나지 않는 한 줄 길)
    private List<int[]> randomPath(int startY, int goalY) {
        boolean[][] visited = new boolean[NODES_Y][NODES_X];
        Deque<int[]> stack = new ArrayDeque<>();
        stack.push(new int[] { 0, startY });
        visited[startY][0] = true;
        int[][] dirs = { { 1, 0 }, { -1, 0 }, { 0, 1 }, { 0, -1 } };
        while (!stack.isEmpty()) {
            int[] now = stack.peek();
            if (now[0] == NODES_X - 1 && now[1] == goalY) {
                break;  // 도착
            }
            List<int[]> next = new ArrayList<>();
            for (int[] d : dirs) {
                int nx = now[0] + d[0];
                int ny = now[1] + d[1];
                if (nx >= 0 && ny >= 0 && nx < NODES_X && ny < NODES_Y && !visited[ny][nx]) {
                    next.add(new int[] { nx, ny });
                }
            }
            if (next.isEmpty()) {
                stack.pop();    // 막힘 → 되돌아감
                continue;
            }
            Collections.shuffle(next, random);
            int[] go = next.get(0);
            visited[go[1]][go[0]] = true;
            stack.push(go);
        }
        // 스택은 맨 위가 도착 → 뒤집어서 시작부터
        List<int[]> path = new ArrayList<>(stack);
        Collections.reverse(path);
        return path;
    }

    // 길을 글자 칸으로: 갈림 칸은 2x2 통로, 이어진 두 갈림 칸 사이 벽 1칸도 통로로
    private static char[][] carve(List<int[]> path) {
        char[][] m = new char[MAZE_H][MAZE_W];
        for (char[] row : m) {
            java.util.Arrays.fill(row, '#');
        }
        for (int i = 0; i < path.size(); i++) {
            int[] n = path.get(i);
            char c = (i == 0) ? 'S' : (i == path.size() - 1) ? 'E' : '.';
            fill(m, 1 + n[0] * GAP, 1 + n[1] * GAP, 2, 2, c);
            if (i > 0) {
                int[] p = path.get(i - 1);
                if (p[1] == n[1]) {     // 가로로 이어짐: 사이 벽 세로 2칸
                    fill(m, 1 + Math.min(p[0], n[0]) * GAP + 2, 1 + n[1] * GAP, 1, 2, '.');
                } else {                // 세로로 이어짐: 사이 벽 가로 2칸
                    fill(m, 1 + n[0] * GAP, 1 + Math.min(p[1], n[1]) * GAP + 2, 2, 1, '.');
                }
            }
        }
        return m;
    }

    private static void fill(char[][] m, int x, int y, int w, int h, char c) {
        for (int yy = y; yy < y + h; yy++) {
            for (int xx = x; xx < x + w; xx++) {
                m[yy][xx] = c;
            }
        }
    }

    // ---------------- 시작 · 끝 ----------------

    // 해킹 시작: 새 미로를 만들고 제한 시간 시작
    public void start() {
        maze = makeMaze();
        trail.clear();
        last = null;
        message = "초록 시작점에서 왼쪽 버튼을 누른 채로 끌어 금색 도착점까지!";
        deadline = System.currentTimeMillis() + TIME_LIMIT_MS;
        state = State.READY;
        clock.start();
        repaint();
    }

    // 결과 없이 그만둠 (서버가 ASSIST_END를 보냄: 러너가 방을 나감 등). 서버로는 아무것도 보내지 않는다
    public void cancel() {
        clock.stop();
        state = State.IDLE;
    }

    // 해킹 중인지 (시작했고 아직 결과가 안 남)
    public boolean isRunning() {
        return state == State.READY || state == State.DRAGGING;
    }

    // 결과는 한 번만 (실패 뒤 손을 떼서 또 실패가 나는 일 없게 state로 막는다)
    private void finish(boolean ok, String why) {
        if (state == State.DONE || state == State.IDLE) {
            return;
        }
        state = State.DONE;
        clock.stop();
        message = ok ? "해킹 성공!" : "해킹 실패: " + why;
        repaint();
        onResult.accept(ok);
    }

    // 해킹 중에 핸드폰을 내려놓으면(패널이 화면에서 빠짐) 실패
    @Override
    public void removeNotify() {
        finish(false, "핸드폰을 내려놓음");
        super.removeNotify();
    }

    // ---------------- 판정 ----------------

    // 직전 점 → 지금 점을 STEP(px)씩 잘라 모든 점을 검사한다
    // (마우스를 빨리 움직이면 이벤트가 수십 px씩 띄엄띄엄 와서, 끝점만 보면 얇은 벽을 건너뛸 수 있다)
    private void moveTo(Point p) {
        double dx = p.x - last.x;
        double dy = p.y - last.y;
        int steps = Math.max(1, (int) Math.ceil(Math.hypot(dx, dy) / STEP));
        for (int i = 1; i <= steps; i++) {
            int x = (int) Math.round(last.x + dx * i / steps);
            int y = (int) Math.round(last.y + dy * i / steps);
            char t = tileAt(x, y);
            if (t == '#') {
                trail.add(new Point(x, y));
                finish(false, "벽에 닿음");
                return;
            }
            if (t == 'E') {
                trail.add(new Point(x, y));
                finish(true, "");
                return;
            }
        }
        last = p;
        trail.add(p);
    }

    // 화면 좌표 (px, py)의 칸 글자. 미로 밖은 벽
    private char tileAt(int px, int py) {
        if (maze == null) {
            return '#';
        }
        int cx = Math.floorDiv(px - originX(), CELL);
        int cy = Math.floorDiv(py - originY(), CELL);
        if (cy < 0 || cy >= maze.length || cx < 0 || cx >= maze[cy].length) {
            return '#';
        }
        return maze[cy][cx];
    }

    // 미로를 패널 가운데에
    private int originX() {
        int w = (maze == null) ? 0 : maze[0].length * CELL;
        return (getWidth() - w) / 2;
    }

    private int originY() {
        int h = (maze == null) ? 0 : maze.length * CELL;
        return (getHeight() - h) / 2;
    }

    // ---------------- 그리기 ----------------

    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);
        Graphics2D g2 = (Graphics2D) g;
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        if (maze == null) {
            drawMessage(g2);
            return;
        }

        int ox = originX();
        int oy = originY();
        for (int y = 0; y < maze.length; y++) {
            for (int x = 0; x < maze[y].length; x++) {
                char t = maze[y][x];
                if (t == '#') {
                    continue;   // 벽은 배경색 그대로
                }
                g2.setColor(t == 'S' ? START : t == 'E' ? GOAL : PATH);
                g2.fillRect(ox + x * CELL, oy + y * CELL, CELL, CELL);
            }
        }

        // 지나온 길
        if (trail.size() > 1) {
            g2.setColor(TRAIL);
            g2.setStroke(new BasicStroke(3f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            for (int i = 1; i < trail.size(); i++) {
                Point a = trail.get(i - 1);
                Point b = trail.get(i);
                g2.drawLine(a.x, a.y, b.x, b.y);
            }
        }

        // 남은 시간 막대 (맨 위. 미로 맨 위 줄은 모두 벽이라 가려도 됨)
        if (isRunning()) {
            double left = Math.max(0, deadline - System.currentTimeMillis()) / (double) TIME_LIMIT_MS;
            g2.setColor(new Color(0x30344A));
            g2.fillRect(0, 0, getWidth(), TIME_BAR_H);
            g2.setColor(left > 0.3 ? START : new Color(0xFF5A5A));
            g2.fillRect(0, 0, (int) (getWidth() * left), TIME_BAR_H);
        }

        drawMessage(g2);
    }

    // 아래쪽 안내 한 줄 (결과는 가운데에 크게)
    private void drawMessage(Graphics2D g2) {
        if (message.isEmpty()) {
            return;
        }
        boolean big = state == State.DONE;
        g2.setFont(Theme.font(Font.BOLD, big ? 20 : 12));
        FontMetrics fm = g2.getFontMetrics();
        int tw = fm.stringWidth(message);
        int x = (getWidth() - tw) / 2;
        int y = big ? getHeight() / 2 : getHeight() - 6;
        g2.setColor(new Color(0, 0, 0, 170));
        g2.fillRoundRect(x - 10, y - fm.getAscent() - 4, tw + 20, fm.getHeight() + 6, 10, 10);
        g2.setColor(big ? (message.startsWith("해킹 성공") ? START : new Color(0xFF6B6B)) : Theme.TEXT);
        g2.drawString(message, x, y);
    }
}
