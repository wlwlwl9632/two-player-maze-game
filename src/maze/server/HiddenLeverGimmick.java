package maze.server;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

import maze.common.MazeMap;

// 숨겨진 레버 4개 (gimmick=hidden_lever) — 러너 혼자 푸는 기믹 (B)
//
// 1. 방에 들어오면 서버가 벽 옆 바닥 칸 4곳을 뽑아 기억 (러너 화면엔 안 보냄) + 제한 시간(TIMER, time=초)
// 2. 러너가 아무 칸에서 Ctrl → 레버 자리면 그 칸을 L로 바꿈(TILE) + CLUE:레버:찾았다 (n/4)
//    아니면 안 찾은 레버가 2칸 안에 있을 때 "바람 소리", 없으면 "아무것도 없다" (벌은 없음, 시간이 벌)
// 3. 4개를 다 찾으면 성공 → 닫힌 문(D)이 열림
//    시간이 다 되면 실패 → 목숨 -1 → 찾은 레버를 다시 바닥으로, 새 자리 4곳 + 시간 처음부터
//
// 후보 칸: 상하좌우에 벽(#)이 붙은 바닥(.) 칸. 단 입구 통로(P) · 문(D) 바로 옆은 뺀다
// 4곳은 서로 3칸 이상 떨어지게 뽑는다 (한곳에 몰리지 않게)
// 방을 나갔다 오면: 찾은 레버는 그대로, 남은 시간을 이어서 잰다
//   (GameRoom이 onLeave 전에 타이머를 멈추므로 getRemainingSeconds()는 0 → 끝나는 시각을 여기서 따로 기억)
// 해킹 도움: 제한 시간 +10초 (addTime과 함께 endTime도 늘림 → 나갔다 와도 늘어난 채로 이어서)
//   실패 후 재도전(reset)에도 +10초를 유지한다
// 방 파일 설정: time=초 (제한 시간, 없으면 60)
// 쓰는 부품: ② 제한 시간
public class HiddenLeverGimmick extends Gimmick {

    private static final int DEFAULT_SECONDS = 60;
    private static final int LEVERS = 4;
    private static final int ASSIST_SECONDS = 10;  // 해킹 도움: 제한 시간 +10초
    private static final int MIN_GAP = 3;      // 레버끼리 최소 거리 (가로 + 세로 칸 수)
    private static final int NEAR = 2;         // 이 거리 안에 안 찾은 레버가 있으면 "바람 소리"
    private static final int PICK_TRIES = 100; // 떨어지게 뽑기를 다시 해 보는 횟수

    private final int seconds;
    private final List<int[]> candidates = new ArrayList<>();   // 레버를 숨길 수 있는 칸 {x, y}
    private final Random random = new Random();

    private List<int[]> levers = null;        // 이번 판 레버 자리 (null = 아직 안 뽑음)
    private boolean[] found = new boolean[LEVERS];
    private int foundCount = 0;
    private long endTime = 0;                 // 제한 시간이 끝나는 시각 (ms)
    private long remainMs = 0;                // 방을 나갈 때 남은 시간 (다시 들어오면 이어서)
    private boolean assisted = false;         // 해킹 도움을 받았는지 (재도전 때도 +10초)

    public HiddenLeverGimmick(GameRoom room, MazeMap map) {
        super(room, map);
        int t = map.getIntProp("time", DEFAULT_SECONDS);
        if (t <= 0) {
            log("time=" + t + " 은 쓸 수 없어 " + DEFAULT_SECONDS + "초로 함");   // 0이면 들어오자마자 실패가 되풀이됨
            t = DEFAULT_SECONDS;
        }
        seconds = t;
        for (int y = 0; y < map.getHeight(); y++) {
            for (int x = 0; x < map.getWidth(); x++) {
                if (map.getTile(x, y) == MazeMap.FLOOR && nextTo(x, y, MazeMap.WALL)
                        && !nextTo(x, y, MazeMap.PASSAGE) && !nextTo(x, y, MazeMap.DOOR)) {
                    candidates.add(new int[] { x, y });
                }
            }
        }
        if (candidates.size() < LEVERS) {
            log("레버를 숨길 벽 옆 바닥 칸이 " + LEVERS + "개보다 적음: " + candidates.size() + "개");
        }
    }

    private boolean ready() {
        return candidates.size() >= LEVERS;
    }

    @Override
    public void onEnter() {
        if (isCleared()) {
            return;
        }
        if (!ready()) {
            sendClue("레버", "벽이 너무 매끈하다. (레버 자리 문제 — 서버 창 확인)");
            return;
        }
        if (levers == null) {
            hideLevers();
            startLeverTimer(seconds * 1000L);
            sendClue("레버", "벽 어딘가에 레버 " + LEVERS + "개가 숨어 있다. " + seconds + "초 안에 찾자! (벽 옆에서 Ctrl)");
        } else {
            startLeverTimer(remainMs);
            sendClue("레버", "남은 레버 " + (LEVERS - foundCount) + "개. 남은 시간 " + toSeconds(remainMs) + "초.");
        }
    }

    @Override
    public void onLeave() {
        if (levers != null && !isCleared()) {
            remainMs = Math.max(1000, endTime - System.currentTimeMillis());   // 타이머는 GameRoom이 이미 멈춤
        }
    }

    // 서 있는 칸 조사
    @Override
    public void onInspect(int x, int y, String dir) {
        if (!ready() || levers == null || isCleared() || !isTimeLeft()) {
            return;
        }
        int k = leverAt(x, y);
        if (k >= 0 && found[k]) {
            sendClue("레버", "이미 당긴 레버다.");
            return;
        }
        if (k >= 0) {
            found[k] = true;
            foundCount++;
            changeTile(x, y, MazeMap.LEVER);
            if (foundCount == LEVERS) {
                clear();            // 타이머는 GameRoom이 멈춰 줌
                openAllDoors();
                sendClue("레버", "철컥! 레버 " + LEVERS + "개를 모두 당겼다. 어디선가 문이 열리는 소리가 났다.");
            } else {
                sendClue("레버", "철컥! 레버를 찾았다. (" + foundCount + "/" + LEVERS + ")");
            }
            return;
        }
        if (nearHidden(x, y)) {
            sendClue("레버", "가까운 곳에서 바람 소리가 난다.");
        } else {
            sendClue("레버", "아무것도 없다.");
        }
    }

    @Override
    public boolean canAssist() {
        return true;
    }

    // 해킹 성공: 제한 시간 +10초. 지금 도는 타이머(addTime)와 나갔다 올 때 쓰는 끝나는 시각(endTime)을 같이 늘린다
    @Override
    public void onAssist() {
        assisted = true;
        if (levers != null && isTimeLeft()) {
            addTime(ASSIST_SECONDS);
            endTime += ASSIST_SECONDS * 1000L;
        }
        sendAssistEffect("제한 시간이 " + ASSIST_SECONDS + "초 늘어납니다");
    }

    // 처음 · 재도전 때 제한 시간 (도움을 받았으면 +10초)
    private long fullTimeMs() {
        return (assisted ? seconds + ASSIST_SECONDS : seconds) * 1000L;
    }

    // 시간이 다 됨 → 실패
    @Override
    public void onTimeUp() {
        fail();
    }

    // 실패 뒤 (살아 있으면): 찾은 레버를 바닥으로 되돌리고 새 자리에 숨김 + 시간 처음부터
    @Override
    public void reset() {
        for (int i = 0; i < LEVERS; i++) {
            if (found[i]) {
                changeTile(levers.get(i)[0], levers.get(i)[1], MazeMap.FLOOR);
            }
        }
        hideLevers();
        startLeverTimer(fullTimeMs());
        sendClue("레버", "레버가 다시 벽 속으로 숨었다. 다시 " + toSeconds(fullTimeMs()) + "초!");
    }

    // ---------------- 숨기기 · 시간 ----------------

    // 후보 칸에서 4곳 (서로 MIN_GAP 이상 떨어지게. 몇 번 해도 안 되면 거리 조건 없이)
    private void hideLevers() {
        List<int[]> picked = null;
        for (int t = 0; t < PICK_TRIES && picked == null; t++) {
            picked = pickApart(MIN_GAP);
        }
        if (picked == null) {
            log("레버를 서로 떨어지게 뽑지 못해 거리 조건 없이 뽑음");
            picked = pickApart(0);
        }
        levers = picked;
        found = new boolean[LEVERS];
        foundCount = 0;
    }

    // 후보를 섞은 뒤 앞에서부터, 이미 고른 칸과 gap 이상 떨어진 칸만 고름. 4곳이 안 되면 null
    private List<int[]> pickApart(int gap) {
        List<int[]> shuffled = new ArrayList<>(candidates);
        Collections.shuffle(shuffled, random);
        List<int[]> picked = new ArrayList<>();
        for (int[] c : shuffled) {
            boolean ok = true;
            for (int[] p : picked) {
                if (distance(c, p[0], p[1]) < gap) {
                    ok = false;
                    break;
                }
            }
            if (ok) {
                picked.add(c);
                if (picked.size() == LEVERS) {
                    return picked;
                }
            }
        }
        return null;
    }

    // 제한 시간 시작 + 끝나는 시각을 따로 기억 (나갔다 올 때 이어서 재려고)
    private void startLeverTimer(long ms) {
        int sec = toSeconds(ms);
        startTimer(sec);
        endTime = System.currentTimeMillis() + sec * 1000L;
    }

    // 내림 (23.8초 남았으면 23초, 최소 1초)
    // 올림으로 하면 나갔다 올 때마다 1초 가까이 늘어나서, 문 밖에 한 발 나갔다 오기를 되풀이하면 시간이 끝없이 늘어남
    private static int toSeconds(long ms) {
        return (int) Math.max(1, ms / 1000);
    }

    // ---------------- 칸 계산 ----------------

    // (x, y) 상하좌우 중에 그 글자 칸이 있는지 (방 밖은 getTile이 벽)
    private boolean nextTo(int x, int y, char c) {
        return map.getTile(x - 1, y) == c || map.getTile(x + 1, y) == c
                || map.getTile(x, y - 1) == c || map.getTile(x, y + 1) == c;
    }

    // (x, y)가 몇 번 레버 자리인지 (아니면 -1)
    private int leverAt(int x, int y) {
        for (int i = 0; i < levers.size(); i++) {
            if (levers.get(i)[0] == x && levers.get(i)[1] == y) {
                return i;
            }
        }
        return -1;
    }

    // (x, y)에서 NEAR 칸 안에 안 찾은 레버가 있는지
    private boolean nearHidden(int x, int y) {
        for (int i = 0; i < levers.size(); i++) {
            if (!found[i] && distance(levers.get(i), x, y) <= NEAR) {
                return true;
            }
        }
        return false;
    }

    // 가로 칸 수 + 세로 칸 수
    private static int distance(int[] a, int x, int y) {
        return Math.abs(a[0] - x) + Math.abs(a[1] - y);
    }
}
