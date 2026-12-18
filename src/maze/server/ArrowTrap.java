package maze.server;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.Iterator;
import java.util.List;
import java.util.Random;

import maze.common.MazeMap;

// 화살 함정 방 (방 파일에 gimmick=arrows 또는 gimmick=guard 가 있는 방)
// - 방패 블록(B): 칸마다 정해진 박자로 바닥 ↔ 벽을 오간다. 벽일 때는 화살을 막고 러너도 지나갈 수 없다
// - 화살: 벽 밖에서 방 안으로 날아온다 (arrow_sides: U 위쪽 벽, D 아래쪽 벽, L 왼쪽 벽, R 오른쪽 벽).
//         쏘기 전에 벽 속에서 잠깐 예고한다
// - 관찰자 벽 (guard_max > 0 인 방): 관찰자가 바닥 칸을 클릭해 벽 블록을 세우고 지운다.
//         최대 guard_max개, 서로 상하좌우로 붙어 있어야 한다. 화살과 러너를 막는다
// 판정은 모두 서버가 한다. GameRoom이 러너가 이 방에 있는 동안 tick()을 계속 부른다
// (GameRoom의 synchronized 안에서만 불리므로 따로 동기화하지 않는다)
public class ArrowTrap {

    // 화살 하나
    private static class Arrow {
        int x;
        int y;
        final int dx;           // 날아가는 방향 (+1 오른쪽, -1 왼쪽, 0)
        final int dy;           // 날아가는 방향 (+1 아래, -1 위, 0)
        final long born;        // 생긴 시각 (예고 시간 계산용)
        long lastStep;          // 마지막으로 한 칸 움직인 시각
        boolean moving;         // 예고가 끝나고 날아가는 중인지 (예고 중에는 닿아도 다치지 않음)

        Arrow(int x, int y, int dx, int dy, long now) {
            this.x = x;
            this.y = y;
            this.dx = dx;
            this.dy = dy;
            this.born = now;
            this.lastStep = now;
        }
    }

    private final MazeMap map;
    private final Random random = new Random();
    private final long startTime;

    // 방 파일에서 읽는 값 (없으면 기본값)
    private final int period;       // 방패 블록 한 번 올라갔다 내려오는 시간 (ms). 절반은 벽, 절반은 바닥
    private final int[] phase;      // 열마다 박자를 얼마나 어긋나게 할지 (0~7 → period의 0/8 ~ 7/8)
    private final int arrowEvery;   // 화살을 쏘는 간격 (ms)
    private final int arrowWait;    // 쏘기 전 예고 시간 (ms)
    private final int arrowStep;    // 화살이 한 칸 가는 시간 (ms)
    private final int arrowAim;     // 러너를 노려서 쏠 확률 (%)
    private final int arrowLead;    // 러너가 걷는 중이면 몇 칸 앞을 노릴지 (화살이 닿을 때쯤 러너가 있을 곳)
    private final String sides;     // 화살이 날아오는 벽 (U · D · L · R). 이 순서대로 돌아가며 쏜다
    private final int guardMax;     // 관찰자가 세울 수 있는 벽 블록 수 (0이면 없음)
    private final boolean pierce;   // arrow_pierce=1 : 벽 · 블록을 통과함 (파이어볼)
    private final List<Integer> laneCols = new ArrayList<>(); // arrow_cols=2-11 : 위아래에서 쏠 열을 직접 정함
    private int togglePhase = 0;    // 관찰자 기계 블록 (H · J). 0: H 올라옴 · J 내려감, 1: 반대
    private boolean hasToggles = false;
    private boolean stopped = false; // 함정이 멈춤 (번호를 맞힘). 더 쏘지 않는다
    private int runnerX = -1;       // 마지막 tick 때의 러너 위치 (러너가 서 있는 블록은 올라오지 않게)
    private int runnerY = -1;

    private final List<int[]> shieldCells = new ArrayList<>();   // 방패 블록 칸 (위 → 아래, 왼쪽 → 오른쪽 순서)
    private final List<Integer> topCols = new ArrayList<>();     // 위쪽 벽에서 쏠 수 있는 열
    private final List<Integer> bottomCols = new ArrayList<>();  // 아래쪽 벽에서 쏠 수 있는 열
    private final List<Integer> leftRows = new ArrayList<>();    // 왼쪽 벽에서 쏠 수 있는 줄
    private final List<Integer> rightRows = new ArrayList<>();   // 오른쪽 벽에서 쏠 수 있는 줄
    private final boolean[][] up;   // 방패 블록이 지금 벽인지 (up[y][x])
    private final List<int[]> guard = new ArrayList<>();         // 관찰자가 세운 벽 블록 (세운 순서)
    private final List<Arrow> arrows = new ArrayList<>();
    private long lastShot;
    private int nextSide = 0;
    // 바로 전에 쏜 열(위아래로 날아오는 것) · 줄(좌우로 날아오는 것). 같은 곳에 연달아 쏘지 않는다
    // (연달아 오면 피할 틈이 없어서 그냥 맞으라는 것이 되므로)
    private int lastVerticalLane = -1;
    private int lastHorizontalLane = -1;

    public ArrowTrap(MazeMap map, long now) {
        this.map = map;
        this.startTime = now;
        this.lastShot = now;
        this.period = map.getIntProp("shield_period", 1600);
        this.arrowEvery = map.getIntProp("arrow_every", 450);
        this.arrowWait = map.getIntProp("arrow_wait", 450);
        this.arrowStep = map.getIntProp("arrow_step", 90);
        this.arrowAim = map.getIntProp("arrow_aim", 50);
        this.arrowLead = map.getIntProp("arrow_lead", 3);
        this.sides = map.getProp("arrow_sides", "UD");
        this.guardMax = map.getIntProp("guard_max", 0);
        this.pierce = map.getIntProp("arrow_pierce", 0) == 1;
        String cols = map.getProp("arrow_cols", "");
        if (cols.contains("-")) {
            try {
                int from = Integer.parseInt(cols.split("-")[0].trim());
                int to = Integer.parseInt(cols.split("-")[1].trim());
                for (int x = from; x <= to; x++) {
                    laneCols.add(x);
                }
            } catch (NumberFormatException e) {
                laneCols.clear();
            }
        }

        // shield_phase: 열마다 한 글자 (0~7). 글자가 모자라거나 숫자가 아니면 0
        String p = map.getProp("shield_phase", "");
        int w = map.getWidth();
        int h = map.getHeight();
        phase = new int[w];
        for (int x = 0; x < w; x++) {
            char c = (x < p.length()) ? p.charAt(x) : '0';
            phase[x] = (c >= '0' && c <= '7') ? c - '0' : 0;
        }

        up = new boolean[h][w];
        List<Integer> shieldCols = new ArrayList<>();
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                char tt = map.getTile(x, y);
                if (tt == MazeMap.TOGGLE_A || tt == MazeMap.TOGGLE_B) {
                    hasToggles = true;
                }
                if (map.getTile(x, y) == MazeMap.SHIELD) {
                    shieldCells.add(new int[] { x, y });
                    if (!shieldCols.contains(x)) {
                        shieldCols.add(x);
                    }
                }
            }
        }
        // 쏠 수 있는 열 · 줄: 그 끝이 벽인 곳만 (통로 · 문 칸에서는 쏘지 않음)
        // 방패 블록이 있는 방은 방패가 있는 열에서만 쏜다 (방패로 막을 수 있게)
        if (!laneCols.isEmpty()) {
            // 열을 직접 정한 방: 그 열에서만 위아래로 쏜다 (벽을 통과하는 파이어볼 등)
            topCols.addAll(laneCols);
            bottomCols.addAll(laneCols);
        }
        for (int x = 1; x < w - 1 && laneCols.isEmpty(); x++) {
            if (!shieldCols.isEmpty() && !shieldCols.contains(x)) {
                continue;
            }
            if (map.getTile(x, 0) == MazeMap.WALL && map.getTile(x, 1) != MazeMap.WALL) {
                topCols.add(x);
            }
            if (map.getTile(x, h - 1) == MazeMap.WALL && map.getTile(x, h - 2) != MazeMap.WALL) {
                bottomCols.add(x);
            }
        }
        for (int y = 1; y < h - 1; y++) {
            if (map.getTile(0, y) == MazeMap.WALL && map.getTile(1, y) != MazeMap.WALL) {
                leftRows.add(y);
            }
            if (map.getTile(w - 1, y) == MazeMap.WALL && map.getTile(w - 2, y) != MazeMap.WALL) {
                rightRows.add(y);
            }
        }
    }

    // 이 클래스가 처리하는 gimmick= 이름인지 (그 밖의 이름은 GameRoom의 Gimmick 틀이 처리)
    public static boolean handles(String gimmickName) {
        return gimmickName.equals("arrows") || gimmickName.equals("guard") || gimmickName.equals("fireball");
    }

    // 방 파일에 화살 함정이 있으면 만든다 (없으면 null)
    public static ArrowTrap createFor(MazeMap map, long now) {
        if (!handles(map.getProp("gimmick", ""))) {
            return null;
        }
        return new ArrowTrap(map, now);
    }

    // 지금 막혀 있는 칸인지 (올라온 방패 블록 또는 관찰자가 세운 벽). 러너도 화살도 못 지나감
    public boolean isRaised(int x, int y) {
        if (x < 0 || y < 0 || x >= map.getWidth() || y >= map.getHeight()) {
            return false;
        }
        return up[y][x] || isGuard(x, y) || isToggleUp(x, y);
    }

    // 관찰자 기계 블록이 지금 올라와 있는지 (러너가 서 있는 칸은 올라오지 않음)
    private boolean isToggleUp(int x, int y) {
        if (stopped) {
            return false;   // 번호를 맞혀 함정이 멈추면 블록도 모두 내려간다
        }
        char t = map.getTile(x, y);
        boolean upNow = (t == MazeMap.TOGGLE_A && togglePhase == 0) || (t == MazeMap.TOGGLE_B && togglePhase == 1);
        return upNow && !(x == runnerX && y == runnerY);
    }

    public boolean hasToggles() {
        return hasToggles;
    }

    // 관찰자가 Ctrl: 블록이 모두 반대로 (H ↔ J)
    public void flipToggles() {
        togglePhase = 1 - togglePhase;
    }

    // TOGGLES 메시지 내용 (0 / 1, 함정이 멈췄으면 X = 모두 내려감)
    public String toggleState() {
        if (stopped) {
            return "X";
        }
        return String.valueOf(togglePhase);
    }

    // 함정을 멈춘다 (번호를 맞힘 · 기계에 열쇠): 날아가던 것도 모두 사라지고, 방패 블록은 모두 내려간 채로 멈춘다
    public void stop() {
        stopped = true;
        arrows.clear();
        for (int[] c : shieldCells) {
            up[c[1]][c[0]] = false;
        }
    }

    public boolean isStopped() {
        return stopped;
    }

    private boolean isGuard(int x, int y) {
        for (int[] g : guard) {
            if (g[0] == x && g[1] == y) {
                return true;
            }
        }
        return false;
    }

    public boolean hasGuard() {
        return guardMax > 0;
    }

    // 관찰자가 (x, y)를 클릭함: 벽이 있으면 지우고, 없으면 세운다. 바뀌었으면 true
    // - 세우기: 바닥 칸, 러너가 없는 칸, 최대 개수 미만, (처음이 아니면) 이미 있는 벽과 상하좌우로 붙은 칸
    // - 지우기: 지운 뒤에도 남은 벽이 모두 붙어 있어야 함 (그래서 끝 블록만 지울 수 있음)
    public boolean toggleGuard(int x, int y, int runnerX, int runnerY) {
        if (guardMax <= 0) {
            return false;
        }
        for (int i = 0; i < guard.size(); i++) {
            int[] g = guard.get(i);
            if (g[0] == x && g[1] == y) {
                List<int[]> rest = new ArrayList<>(guard);
                rest.remove(i);
                if (!connected(rest)) {
                    return false;
                }
                guard.remove(i);
                return true;
            }
        }
        if (guard.size() >= guardMax || map.getTile(x, y) != MazeMap.FLOOR
                || (x == runnerX && y == runnerY) || up[y][x]) {
            return false;
        }
        if (!guard.isEmpty()) {
            boolean touching = false;
            for (int[] g : guard) {
                if (Math.abs(g[0] - x) + Math.abs(g[1] - y) == 1) {
                    touching = true;
                }
            }
            if (!touching) {
                return false;
            }
        }
        guard.add(new int[] { x, y });
        return true;
    }

    // 블록들이 상하좌우로 모두 이어져 있는지
    private static boolean connected(List<int[]> cells) {
        if (cells.size() <= 1) {
            return true;
        }
        boolean[] seen = new boolean[cells.size()];
        Deque<Integer> q = new ArrayDeque<>();
        q.add(0);
        seen[0] = true;
        int count = 1;
        while (!q.isEmpty()) {
            int[] c = cells.get(q.poll());
            for (int j = 0; j < cells.size(); j++) {
                int[] d = cells.get(j);
                if (!seen[j] && Math.abs(c[0] - d[0]) + Math.abs(c[1] - d[1]) == 1) {
                    seen[j] = true;
                    count++;
                    q.add(j);
                }
            }
        }
        return count == cells.size();
    }

    // 러너가 서 있는 칸에 날아가는 화살이 있는지 (있으면 그 화살은 없앤다)
    public boolean takeArrowAt(int x, int y) {
        for (Iterator<Arrow> it = arrows.iterator(); it.hasNext();) {
            Arrow a = it.next();
            if (a.moving && a.x == x && a.y == y) {
                it.remove();
                return true;
            }
        }
        return false;
    }

    // 예전 호출 방식 (좌우로 걷는 방향만 알려 줌)
    public void tick(long now, int runnerX, int runnerY, int walkDx, boolean[] result) {
        tick(now, runnerX, runnerY, walkDx, 0, result);
    }

    // 한 번 진행. 바뀐 것이 있으면 result에 표시한다
    // result[0] : 방패 블록이 바뀜, result[1] : 화살이 바뀜, result[2] : 화살이 러너에게 맞음
    // walkDx, walkDy : 러너가 방금 걷고 있던 방향 (서 있으면 0)
    public void tick(long now, int runnerX, int runnerY, int walkDx, int walkDy, boolean[] result) {
        long t = now - startTime;
        int w = map.getWidth();
        int h = map.getHeight();
        this.runnerX = runnerX;
        this.runnerY = runnerY;
        if (stopped) {
            return;
        }

        // 1. 방패 블록: 열마다 어긋난 박자로 벽 ↔ 바닥
        for (int[] c : shieldCells) {
            int x = c[0];
            int y = c[1];
            long local = (t + (long) period * phase[x] / 8) % period;
            boolean wantUp = local < period / 2;
            // 러너가 그 칸에 서 있으면 올라오지 않는다 (러너가 벽에 갇히지 않게)
            if (wantUp && x == runnerX && y == runnerY) {
                wantUp = false;
            }
            if (up[y][x] != wantUp) {
                up[y][x] = wantUp;
                result[0] = true;
            }
        }

        // 2. 화살 움직이기
        for (Iterator<Arrow> it = arrows.iterator(); it.hasNext();) {
            Arrow a = it.next();
            if (!a.moving) {
                if (now - a.born >= arrowWait) {
                    a.moving = true;
                    a.lastStep = now;
                    result[1] = true;
                }
                continue;
            }
            // 막힌 칸(올라온 방패 · 관찰자 벽) 위에 있으면 사라짐 (화살이 있는 칸에 벽을 세운 경우)
            // 파이어볼(pierce)은 벽을 통과하므로 상관없음
            if (!pierce && isRaised(a.x, a.y)) {
                it.remove();
                result[1] = true;
                continue;
            }
            boolean gone = false;
            boolean stepped = false;
            while (now - a.lastStep >= arrowStep) {
                a.lastStep += arrowStep;
                stepped = true;
                int nx = a.x + a.dx;
                int ny = a.y + a.dy;
                boolean outside = nx < 0 || ny < 0 || nx >= w || ny >= h;
                if (outside || (!pierce && (map.getTile(nx, ny) == MazeMap.WALL || isRaised(nx, ny)))) {
                    gone = true;    // 벽 · 방 밖 · 막힌 칸에 부딪혀 사라짐
                    break;
                }
                a.x = nx;
                a.y = ny;
                if (a.x == runnerX && a.y == runnerY) {
                    break;
                }
            }
            if (gone) {
                it.remove();
                result[1] = true;
                continue;
            }
            if (stepped) {
                result[1] = true;
            }
            if (a.x == runnerX && a.y == runnerY) {
                it.remove();
                result[2] = true;
            }
        }

        // 3. 새 화살 쏘기 (정한 벽을 돌아가며, 일부는 러너를 노림)
        if (now - lastShot >= arrowEvery && !sides.isEmpty()) {
            lastShot = now;
            char side = sides.charAt(nextSide % sides.length());
            nextSide++;
            boolean vertical = (side == 'U' || side == 'D');
            List<Integer> lanes = side == 'U' ? topCols : side == 'D' ? bottomCols
                    : side == 'L' ? leftRows : rightRows;
            if (!lanes.isEmpty()) {
                // 위아래에서 오는 화살은 러너의 열을, 좌우에서 오는 화살은 러너의 줄을 노린다
                int here = vertical ? runnerX : runnerY;
                int target = here + (vertical ? walkDx : walkDy) * arrowLead;
                int last = vertical ? lastVerticalLane : lastHorizontalLane;
                int lane;
                if (lanes.contains(target) && target != last && random.nextInt(100) < arrowAim) {
                    lane = target;
                } else if (lanes.contains(here) && here != last && random.nextInt(100) < arrowAim) {
                    lane = here;
                } else {
                    // 바로 전과 다른 곳 중에서 아무 데나
                    List<Integer> others = new ArrayList<>(lanes);
                    others.remove(Integer.valueOf(last));
                    if (others.isEmpty()) {
                        others = lanes;
                    }
                    lane = others.get(random.nextInt(others.size()));
                }
                if (vertical) {
                    lastVerticalLane = lane;
                } else {
                    lastHorizontalLane = lane;
                }
                // 벽 칸에서 생겨서 방 안으로 날아든다
                switch (side) {
                    case 'U': arrows.add(new Arrow(lane, 0, 0, 1, now)); break;
                    case 'D': arrows.add(new Arrow(lane, h - 1, 0, -1, now)); break;
                    case 'L': arrows.add(new Arrow(0, lane, 1, 0, now)); break;
                    default:  arrows.add(new Arrow(w - 1, lane, -1, 0, now)); break;
                }
                result[1] = true;
            }
        }
    }

    // SHIELDS 메시지 내용: 방패 블록마다 1(벽) / 0(바닥). 방 파일을 위 → 아래, 왼쪽 → 오른쪽으로 읽은 순서
    public String shieldState() {
        StringBuilder sb = new StringBuilder();
        for (int[] c : shieldCells) {
            sb.append(up[c[1]][c[0]] ? '1' : '0');
        }
        return sb.toString();
    }

    // ARROWS 메시지 내용: "x,y,방향,날아가는중;..."  방향 D(아래로) U(위로) R(오른쪽으로) L(왼쪽으로),
    // 날아가는중 1 / 예고 0
    public String arrowState() {
        StringBuilder sb = new StringBuilder();
        for (Arrow a : arrows) {
            if (sb.length() > 0) {
                sb.append(';');
            }
            char d = a.dy > 0 ? 'D' : a.dy < 0 ? 'U' : a.dx > 0 ? 'R' : 'L';
            sb.append(a.x).append(',').append(a.y).append(',').append(d).append(',').append(a.moving ? '1' : '0');
        }
        return sb.toString();
    }

    // GUARD 메시지 내용: 관찰자가 세운 벽 "x,y;x,y"
    public String guardState() {
        StringBuilder sb = new StringBuilder();
        for (int[] g : guard) {
            if (sb.length() > 0) {
                sb.append(';');
            }
            sb.append(g[0]).append(',').append(g[1]);
        }
        return sb.toString();
    }
}
