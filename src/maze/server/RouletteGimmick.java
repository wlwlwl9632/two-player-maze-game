package maze.server;

import maze.common.MazeMap;
import maze.common.Protocol;
import maze.common.Roulette;

// 룰렛 777 (gimmick=roulette) — 러너 혼자 푸는 기믹 (B)
//
// 1. 장치(Q) 칸에 서서 Ctrl → 러너 화면에 룰렛 창 (MINIGAME:ROULETTE:1배 속도)
//    칸 3개의 그림이 바뀐다. 1칸 1배 · 2칸 2배 · 3칸 4배 빠르게 (maze.common.Roulette)
// 2. 러너가 왼쪽 Ctrl · Space를 누를 때마다 왼쪽 칸부터 멈춤 → ANSWER:칸번호:그림
// 3. 멈춘 그림이 7이 아니면 바로 실패 → 목숨 -1 → 장치를 다시 조사하면 처음부터
//    세 칸 모두 7이면 성공 → 닫힌 문(D)이 열림
//
// 멈춘 그림은 러너 화면이 정한다 (그림이 0.1초마다 바뀌어서 서버 시계로 정하면 "화면은 7인데 실패"가 생김)
// 서버는 순서(1 → 2 → 3) · 있는 그림인지 · 7인지만 확인한다. 순서가 틀리거나 이상한 답은 무시
// 방 파일 설정: speed=1배일 때 그림 하나가 보이는 시간 ms (없으면 400 → 2칸 200 · 3칸 100)
// 해킹 도움: speed를 2배로 늘려 updateMiniGame → 모든 칸이 50% 느려짐 (slowDown()). 창을 열기 전에 받으면 열 때부터 느림
// 쓰는 부품: ③ 미니게임 창 ④ 타이밍형 창 · 그림 목록
public class RouletteGimmick extends Gimmick {

    private final int baseSpeed;
    private int speed;          // 지금 1배 속도 (해킹하면 2배로)
    private int nextReel;       // 다음에 멈출 칸 (1부터)

    public RouletteGimmick(GameRoom room, MazeMap map) {
        super(room, map);
        baseSpeed = map.getIntProp("speed", Roulette.DEFAULT_SPEED);
        speed = baseSpeed;
    }

    @Override
    public void onInspect(int x, int y, String dir) {
        if (map.getTile(x, y) != MazeMap.DEVICE) {
            return;
        }
        if (isCleared()) {
            sendClue("룰렛 장치", "화면이 꺼져 있다. 이미 작동을 멈췄다.");
            return;
        }
        if (isMiniGameOpen()) {
            return;     // 이미 돌고 있음
        }
        nextReel = 1;
        openMiniGame(Protocol.MG_ROULETTE, String.valueOf(speed));
    }

    @Override
    public void onAnswer(String text) {
        if (!isMiniGameOpen()) {
            return;
        }
        // "칸번호:그림"
        String[] parts = text.split(":");
        if (parts.length != 2) {
            return;
        }
        int reel;
        try {
            reel = Integer.parseInt(parts[0]);
        } catch (NumberFormatException e) {
            return;
        }
        String symbol = parts[1];
        if (reel != nextReel || !Roulette.isSymbol(symbol)) {
            return;     // 순서가 틀림 (같은 칸 두 번 등) · 없는 그림 → 무시
        }
        if (!symbol.equals(Roulette.SEVEN)) {
            sendClue("룰렛 장치", reel + "번째 칸이 " + symbol + "에 멈췄다. 꽝!");
            fail();
            return;
        }
        if (reel < Roulette.REELS) {
            nextReel++;
            return;     // 다음 칸 (러너 화면은 이미 다음 칸이 돌고 있어서 보낼 것 없음)
        }
        clear();        // GameRoom이 창을 닫아 준다
        openAllDoors();
        sendClue("룰렛 장치", "7 7 7! 잭팟! 어디선가 문이 열리는 소리가 났다.");
    }

    @Override
    public boolean canAssist() {
        return true;
    }

    @Override
    public void onAssist() {
        slowDown();
        sendAssistEffect("룰렛이 절반 속도로 느려집니다");
    }

    // 해킹 성공 때 (onAssist): 모든 칸이 50% 느려짐
    // 해킹은 기믹당 1번이라, 실패 후 다시 해도 느린 채로 둔다
    void slowDown() {
        speed = baseSpeed * 2;
        updateMiniGame(String.valueOf(speed));   // 창이 떠 있을 때만 보내짐
    }

    @Override
    public void reset() {
        sendClue("룰렛 장치", "삐- 다시 조사하면 처음부터 다시 돈다.");
    }
}
