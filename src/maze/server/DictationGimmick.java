package maze.server;

import java.util.List;

import maze.common.DataFile;
import maze.common.MazeMap;
import maze.common.Protocol;

// 긴 문장 받아쓰기 (gimmick=dictation) — 러너 혼자 푸는 기믹 (B)
//
// 1. 장치(Q) 칸에 서서 Ctrl → 서버가 문장을 뽑아 미니게임 창(MINIGAME:DICTATION:문장) + 제한 시간(TIMER)
// 2. 러너가 문장을 똑같이 입력하고 Enter → ANSWER:입력한 글
// 3. 시간 안에 같으면 성공 → 닫힌 문(D)이 열림
//    다르거나 시간이 다 되면 실패 → 목숨 -1 → 창이 닫힘 → 장치를 다시 조사하면 새 문장으로 다시
//
// 같은지 비교: 앞뒤 공백은 지우고, 띄어쓰기 여러 칸은 한 칸으로 본다. 그 밖에는 글자 하나까지 같아야 한다
// 해킹 도움: 제한 시간 +5초 (장치를 조사하기 전에 받아도 타이머를 시작할 때 더함, 재도전에도 유지)
// 방 파일 설정: time=초 (제한 시간, 없으면 10)
// 쓰는 부품: ① 데이터 파일(src/data/dictation.txt) ② 제한 시간 ③ 미니게임 창
public class DictationGimmick extends Gimmick {

    private static final String DATA_FILE = "/data/dictation.txt";
    private static final int ASSIST_SECONDS = 5;   // 해킹 도움: 제한 시간 +5초
    private static final int DEFAULT_SECONDS = 10;

    private final List<String> sentences;   // 못 읽었으면 null → 이 기믹은 동작하지 않음
    private final int seconds;
    private boolean assisted = false;        // 해킹 도움을 받았는지
    private String answer = null;            // 지금 문제의 정답 문장 (서버만 앎). 문제가 없으면 null

    public DictationGimmick(GameRoom room, MazeMap map) {
        super(room, map);
        sentences = loadData(DATA_FILE);
        seconds = map.getIntProp("time", DEFAULT_SECONDS);
    }

    @Override
    public void onInspect(int x, int y, String dir) {
        // 장치 칸에 서 있어야 한다 (조사는 서 있는 칸 기준)
        if (map.getTile(x, y) != MazeMap.DEVICE) {
            return;
        }
        if (isCleared()) {
            sendClue("받아쓰기 장치", "화면이 꺼져 있다. 이미 작동을 멈췄다.");
            return;
        }
        if (sentences == null) {
            sendClue("받아쓰기 장치", "고장 난 것 같다. (데이터 파일을 읽지 못함 — 서버 창 확인)");
            return;
        }
        // 이미 문제를 푸는 중이면 무시 (러너 화면도 창이 떠 있으면 Ctrl을 막지만, 판정은 서버라 여기서도 막는다)
        if (isMiniGameOpen()) {
            return;
        }
        // 방금 문장(틀린 문장)은 빼고 뽑는다
        answer = DataFile.pickRandomExcept(sentences, answer);
        openMiniGame(Protocol.MG_DICTATION, answer);
        startTimer(timeLimit());
    }

    @Override
    public void onAnswer(String text) {
        if (!isMiniGameOpen() || answer == null) {
            return;     // 문제를 내지 않았는데 온 답
        }
        if (!isTimeLeft()) {
            fail();     // 시간이 끝난 뒤 도착한 답 (0.2초 확인 사이에 온 것)
            return;
        }
        if (normalize(text).equals(normalize(answer))) {
            clear();            // GameRoom이 창 닫기 · 타이머 멈춤을 해 준다
            openAllDoors();
            sendClue("받아쓰기 장치", "딩동! 정확하다. 어디선가 문이 열리는 소리가 났다.");
        } else {
            fail();
        }
    }

    @Override
    public boolean canAssist() {
        return true;
    }

    // 해킹 성공: 제한 시간 +5초. 타이머는 장치를 조사할 때 시작하는데 해킹은 방에 들어오자마자 할 수 있다
    // → 받았다는 것을 기억해 두고 타이머를 시작할 때마다 더한다 (실패 후 재도전에도 유지)
    // 이미 돌고 있으면 지금 타이머에도 바로 더한다 (안 돌고 있으면 addTime은 아무것도 안 함)
    @Override
    public void onAssist() {
        assisted = true;
        addTime(ASSIST_SECONDS);
        sendAssistEffect("제한 시간이 " + ASSIST_SECONDS + "초 늘어납니다");
    }

    // 이번에 잴 제한 시간 (도움을 받았으면 +5초)
    private int timeLimit() {
        return assisted ? seconds + ASSIST_SECONDS : seconds;
    }

    // 제한 시간이 다 됨 → 실패
    @Override
    public void onTimeUp() {
        fail();
    }

    // 실패 후 살아 있으면: 창은 이미 닫혀 있음 (GameRoom). 장치를 다시 조사하면 새 문장으로 시작
    @Override
    public void reset() {
        sendClue("받아쓰기 장치", "삐- 틀렸다. 장치를 다시 조사하면 새 문장이 나온다.");
    }

    // 비교용: 앞뒤 공백 지우기 + 띄어쓰기 여러 칸(전각 공백 포함)을 한 칸으로
    static String normalize(String s) {
        return s.strip().replaceAll("[\\s\\u3000]+", " ");
    }
}
