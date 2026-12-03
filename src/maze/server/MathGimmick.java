package maze.server;

import java.util.Random;

import maze.common.MazeMap;
import maze.common.Protocol;

// 곱셈 3문제 (gimmick=math) — 러너 혼자 푸는 기믹 (B)
//
// 1. 장치(Q) 칸에 서서 Ctrl → 두 자리 × 한 자리 문제 3개를 뽑고 첫 문제 창 + 제한 시간(세 문제 합쳐서)
// 2. 맞으면 다음 문제 (MINIGAME_UPDATE). 3개 다 맞으면 성공 → 닫힌 문(D)이 열림
// 3. 틀리거나 시간이 다 되면 실패 → 목숨 -1 → 장치를 다시 조사하면 새 문제 3개로 다시
//    숫자가 아닌 답(오타)은 틀린 것으로 치지 않고 같은 문제를 다시 보여 준다 (시간은 계속 흐름)
//
// 방 파일 설정: time=초 (제한 시간, 없으면 20)
// 쓰는 부품: ② 제한 시간 ③ 미니게임 창
public class MathGimmick extends Gimmick {

    private static final int PROBLEMS = 3;
    private static final int DEFAULT_SECONDS = 20;

    private final Random random = new Random();
    private final int seconds;
    private final int[] left = new int[PROBLEMS];    // 문제마다 앞 수 (10~99)
    private final int[] right = new int[PROBLEMS];   // 뒤 수 (2~9)
    private int current = -1;                        // 지금 문제 번호 (0부터). 문제가 없으면 -1

    public MathGimmick(GameRoom room, MazeMap map) {
        super(room, map);
        seconds = map.getIntProp("time", DEFAULT_SECONDS);
    }

    @Override
    public void onInspect(int x, int y, String dir) {
        if (map.getTile(x, y) != MazeMap.DEVICE) {
            return;
        }
        if (isCleared()) {
            sendClue("계산 장치", "화면이 꺼져 있다. 이미 작동을 멈췄다.");
            return;
        }
        if (isMiniGameOpen()) {
            return;     // 이미 푸는 중
        }
        makeProblems();
        current = 0;
        openMiniGame(Protocol.MG_MATH, problemText(""));
        startTimer(seconds);
    }

    @Override
    public void onAnswer(String text) {
        if (!isMiniGameOpen() || current < 0) {
            return;
        }
        if (!isTimeLeft()) {
            fail();
            return;
        }
        int value;
        try {
            value = Integer.parseInt(text.replace(" ", ""));   // "2 82"처럼 사이 공백은 지워 줌
        } catch (NumberFormatException e) {
            // 숫자가 아님 → 틀린 것으로 치지 않고 같은 문제를 다시 (창이 잠겨 있으므로 꼭 무언가를 보낸다)
            updateMiniGame(problemText("숫자만 입력하세요"));
            return;
        }
        if (value != left[current] * right[current]) {
            fail();
            return;
        }
        current++;
        if (current < PROBLEMS) {
            updateMiniGame(problemText(""));
        } else {
            current = -1;
            clear();
            openAllDoors();
            sendClue("계산 장치", "세 문제 모두 정답! 어디선가 문이 열리는 소리가 났다.");
        }
    }

    @Override
    public void onTimeUp() {
        fail();
    }

    @Override
    public void reset() {
        current = -1;
        sendClue("계산 장치", "삐- 틀렸다. 장치를 다시 조사하면 새 문제가 나온다.");
    }

    // 문제 3개 뽑기 (같은 문제가 겹치지 않게)
    private void makeProblems() {
        for (int i = 0; i < PROBLEMS; i++) {
            boolean same;
            do {
                left[i] = 10 + random.nextInt(90);   // 10~99
                right[i] = 2 + random.nextInt(8);    // 2~9
                same = false;
                for (int j = 0; j < i; j++) {
                    if (left[j] == left[i] && right[j] == right[i]) {
                        same = true;
                    }
                }
            } while (same);
        }
    }

    // 창에 보일 글: "1/3   47 × 6 = ?" (+ 안내)
    private String problemText(String note) {
        String text = (current + 1) + "/" + PROBLEMS + "   " + left[current] + " × " + right[current] + " = ?";
        return note.isEmpty() ? text : text + "   (" + note + ")";
    }
}
