package maze.server;

import maze.common.MazeMap;
import maze.common.Protocol;
import maze.common.Stopwatch;

// 10.00초 맞추기 (gimmick=stopwatch) — 러너 혼자 푸는 기믹 (B)
//
// 1. 장치(Q) 칸에 서서 Ctrl → 서버가 시작 시각을 기억 + 러너 화면에 스톱워치 창 (MINIGAME:STOPWATCH:안내)
//    화면 숫자는 9초까지 그대로, 그 뒤로는 5배 느리게 올라간다 (공식은 maze.common.Stopwatch 한 곳)
// 2. 러너가 왼쪽 Ctrl · Space → ANSWER:STOP
// 3. 서버가 "지금 - 시작 시각"을 같은 공식으로 바꿔서 10.00초 ± 범위 안이면 성공 → 닫힌 문(D)이 열림
//    범위 밖이거나 11.00초가 되도록 안 멈추면 실패 → 목숨 -1 → 장치를 다시 조사하면 처음부터
//
// 판정을 서버 시계로 하는 이유: 이 게임은 판정을 모두 서버가 한다 (클라이언트가 보낸 숫자를 믿지 않음)
//   답이 네트워크로 늦게 닿는 시간은 9초 뒤에는 화면 시간으로 1/5로 줄어서 거의 차이가 없다
// 해킹 도움: 9초 뒤 ×0.2 → ×0.1 (Stopwatch.ASSIST_DIVIDE). 나누는 수를 MINIGAME_UPDATE:10으로 러너 화면에 알린다
//   창이 도는 중에 받으면 서버 · 화면 둘 다 Stopwatch.shiftedStart로 시작 시각을 옮겨 지금 숫자에서 이어서 느려진다
//   실패 후 재도전해도 느린 채로 둔다 (해킹은 기믹당 1번)
// 방 파일 설정: range=0.01초 단위 허용 범위 (없으면 5 → 9.95 ~ 10.05초)
// 쓰는 부품: ② runLater (안 멈췄을 때) ③ 미니게임 창 ④ 타이밍형 창 · 공식
public class StopwatchGimmick extends Gimmick {

    private static final int TARGET = 1000;        // 10.00초 (0.01초 단위)
    private static final int GIVE_UP = 1100;       // 11.00초가 되면 실패
    private static final int DEFAULT_RANGE = 5;    // ±0.05초

    private final int range;
    private long startTime;                         // 스톱워치를 시작한 서버 시각 (ms)
    private int divide = Stopwatch.SLOW_DIVIDE;     // 9초 뒤 느려지는 나누는 수 (해킹하면 10)

    public StopwatchGimmick(GameRoom room, MazeMap map) {
        super(room, map);
        range = map.getIntProp("range", DEFAULT_RANGE);
    }

    @Override
    public void onInspect(int x, int y, String dir) {
        if (map.getTile(x, y) != MazeMap.DEVICE) {
            return;
        }
        if (isCleared()) {
            sendClue("스톱워치 장치", "화면이 꺼져 있다. 이미 작동을 멈췄다.");
            return;
        }
        if (isMiniGameOpen()) {
            return;     // 이미 돌고 있음
        }
        startTime = System.currentTimeMillis();
        openMiniGame(Protocol.MG_STOPWATCH, "정확히 10.00초에 멈추세요! ("
                + Stopwatch.format(TARGET - range) + " ~ " + Stopwatch.format(TARGET + range) + "초)");
        if (divide != Stopwatch.SLOW_DIVIDE) {
            updateMiniGame(String.valueOf(divide));   // 해킹을 먼저 받았으면 느린 배율을 바로 알려 줌
        }
        // 안 멈추고 11.00초가 되면 실패 (방을 나가거나 성공 · 실패하면 GameRoom이 취소해 준다)
        runLater(Stopwatch.realMsFor(GIVE_UP, divide), this::checkGiveUp);
    }

    // 11.00초가 됐는지 확인. 도중에 해킹으로 느려졌으면 아직 안 됐으므로 남은 만큼 다시 예약
    private void checkGiveUp() {
        long left = Stopwatch.realMsFor(GIVE_UP, divide) - (System.currentTimeMillis() - startTime);
        if (left > 0) {
            runLater(left, this::checkGiveUp);
            return;
        }
        sendClue("스톱워치 장치", Stopwatch.format(GIVE_UP) + "초가 지나 버렸다.");
        fail();
    }

    @Override
    public boolean canAssist() {
        return true;
    }

    // 해킹 성공: 9초 뒤 10배 느리게. 창이 도는 중이면 지금 숫자에서 이어서 느려지게 시작 시각을 옮긴다
    @Override
    public void onAssist() {
        if (isMiniGameOpen()) {
            startTime = Stopwatch.shiftedStart(startTime, System.currentTimeMillis(), divide, Stopwatch.ASSIST_DIVIDE);
        }
        divide = Stopwatch.ASSIST_DIVIDE;
        updateMiniGame(String.valueOf(divide));   // 창이 떠 있을 때만 보내짐
        sendAssistEffect("9초 뒤 스톱워치가 10배 느려집니다");
    }

    @Override
    public void onAnswer(String text) {
        if (!isMiniGameOpen() || !text.equals(Protocol.MG_STOP)) {
            return;     // 스톱워치가 안 돌고 있는데 온 답, 다른 답
        }
        int stopped = Stopwatch.hundredths(System.currentTimeMillis() - startTime, divide);
        String shown = Stopwatch.format(stopped);
        if (Math.abs(stopped - TARGET) <= range) {
            clear();            // GameRoom이 창 닫기 · runLater 취소를 해 준다
            openAllDoors();
            sendClue("스톱워치 장치", shown + "초! 딱 맞췄다. 어디선가 문이 열리는 소리가 났다.");
        } else {
            sendClue("스톱워치 장치", shown + "초에 멈췄다. "
                    + (stopped < TARGET ? "조금 빨랐다." : "조금 늦었다."));
            fail();
        }
    }

    // 실패 후 살아 있으면: 창은 이미 닫혀 있음. 장치를 다시 조사하면 처음부터
    @Override
    public void reset() {
        sendClue("스톱워치 장치", "삐- 다시 조사하면 처음부터 다시 잰다.");
    }
}
