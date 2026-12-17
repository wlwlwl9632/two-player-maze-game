package maze.server;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

import maze.common.MazeMap;
import maze.common.Protocol;

// 어두운 방 쪽지 계산 (gimmick=note_calc) — 러너와 관찰자가 같이 푸는 기믹 (C)
//
// 1. 어두운 방 곳곳에 쪽지(?) 5장. 쪽지 칸에서 Ctrl → "초록 쪽지: ● ● ● ● ━" 단서 (색은 조사해야 앎. 색 이름은 책 표와 같게)
//    러너가 부호를 채팅으로 → 관찰자가 책 "모스부호" 탭에서 숫자를 찾고, 계산 순서대로 계산
//    계산 순서 (책과 같음): 흰색(시작) → 초록(+) → 파랑(×) → 빨강(-) → 노랑(÷), 앞에서부터 차례대로
// 2. 5장을 다 읽고 장치(Q)에서 Ctrl → 숫자 입력 창 → 답
//    맞으면 성공 → 닫힌 문(D)이 열림. 숫자가 아닌 답은 틀린 것으로 치지 않고 다시 입력
//    틀리면 목숨 -1 → 숫자 5개 · 쪽지 자리를 새로 뽑음 (쪽지를 처음부터 다시 모아야 함)
// 3. 다 안 읽고 장치를 조사하면 "n/5장" 안내만
//
// 숫자: 흰색 1~9, 초록 0~9, 파랑 2~9, 빨강 0~9, 노랑 2~9.
//       빼기 결과가 음수가 아니고 나누기가 나누어떨어질 때까지 다시 뽑는다 (답은 0 이상의 정수)
// 데이터: src/data/morse.txt  숫자|부호 (0~9 열 줄. 관찰자 책과 같은 파일)
// 방 파일: 쪽지 자리 ? 를 정확히 5개. 어느 자리에 어느 색이 놓일지는 판마다 섞는다
// 쓰는 부품: ① 데이터 파일 ③ 미니게임 창
public class NoteCalcGimmick extends Gimmick {

    private static final String DATA_FILE = "/data/morse.txt";
    // 쪽지 색 (계산 순서와 같은 순서. 책 "다섯 색의 계산" 표의 이름 그대로)
    private static final String[] NOTE_COLORS = { "흰색", "초록", "파랑", "빨강", "노랑" };
    private static final int NOTES = NOTE_COLORS.length;

    private final String[] morse;                     // morse[숫자] = 부호. 못 읽었으면 null → 동작하지 않음
    private final List<int[]> spots = new ArrayList<>();   // 쪽지 자리 {x, y} (맵의 ? 칸)
    private final Random random = new Random();

    private final int[] numbers = new int[NOTES];    // 색마다 숫자 (NOTE_COLORS 순서)
    private final int[] spotColor = new int[NOTES];  // 자리마다 놓인 색 번호 (spots와 같은 순서)
    private final boolean[] read = new boolean[NOTES]; // 색마다 읽었는지 (같은 쪽지를 두 번 세지 않게)
    private int readCount = 0;
    private int answer = 0;
    private boolean picked = false;                   // 이번 판 숫자를 뽑았는지

    public NoteCalcGimmick(GameRoom room, MazeMap map) {
        super(room, map);
        morse = loadMorse();
        for (int y = 0; y < map.getHeight(); y++) {
            for (int x = 0; x < map.getWidth(); x++) {
                if (map.getTile(x, y) == MazeMap.NOTE) {
                    spots.add(new int[] { x, y });
                }
            }
        }
        if (spots.size() != NOTES) {
            log("쪽지 자리(?)가 " + NOTES + "개가 아님: " + spots.size() + "개");
        }
    }

    // morse.txt 읽기: 한 줄 = 숫자|부호. 0~9가 다 있어야 함. 아니면 서버 창에 남기고 null
    private String[] loadMorse() {
        List<String> lines = loadData(DATA_FILE);
        if (lines == null) {
            return null;
        }
        String[] codes = new String[10];
        for (String line : lines) {
            String[] cols = line.split("\\|");
            if (cols.length != 2 || cols[0].strip().length() != 1 || !Character.isDigit(cols[0].strip().charAt(0))) {
                log("morse.txt 줄 모양이 틀림 (숫자|부호): " + line);
                return null;
            }
            codes[cols[0].strip().charAt(0) - '0'] = cols[1].strip();
        }
        for (int d = 0; d < 10; d++) {
            if (codes[d] == null) {
                log("morse.txt에 " + d + "의 부호가 없음");
                return null;
            }
        }
        return codes;
    }

    private boolean ready() {
        return morse != null && spots.size() == NOTES;
    }

    @Override
    public void onEnter() {
        if (isCleared()) {
            return;
        }
        if (!ready()) {
            sendClue("쪽지", "쪽지가 모두 젖어서 읽을 수 없다. (데이터 파일 · 쪽지 자리 문제 — 서버 창 확인)");
            return;
        }
        if (!picked) {
            newGame();      // 처음 들어올 때 한 번. 나갔다 와도 숫자는 그대로 (실패했을 때만 새로)
        }
        sendClue("쪽지", "어두운 방 어딘가에 쪽지가 흩어져 있다. (" + readCount + "/" + NOTES + "장)");
    }

    @Override
    public void onInspect(int x, int y, String dir) {
        if (!ready() || !picked) {
            return;
        }
        char tile = map.getTile(x, y);
        if (tile == MazeMap.NOTE) {
            inspectNote(x, y);
        } else if (tile == MazeMap.DEVICE) {
            inspectDevice();
        }
    }

    // 쪽지 칸: 그 자리에 놓인 색의 쪽지 내용 (풀고 난 뒤에도 다시 읽을 수 있음)
    private void inspectNote(int x, int y) {
        for (int i = 0; i < NOTES; i++) {
            if (spots.get(i)[0] == x && spots.get(i)[1] == y) {
                int c = spotColor[i];
                if (!read[c]) {
                    read[c] = true;
                    readCount++;
                }
                sendClue(NOTE_COLORS[c] + " 쪽지", morse[numbers[c]]);
                return;
            }
        }
    }

    // 장치 칸: 5장을 다 읽었으면 숫자 입력 창
    private void inspectDevice() {
        if (isCleared()) {
            sendClue("계산 장치", "화면이 꺼져 있다. 이미 작동을 멈췄다.");
            return;
        }
        if (isMiniGameOpen()) {
            return;
        }
        if (readCount < NOTES) {
            sendClue("계산 장치", "숫자를 넣는 장치다. 쪽지를 " + readCount + "/" + NOTES + "장 읽었다. 아직 모자란다.");
            return;
        }
        openMiniGame(Protocol.MG_NUMBER, "쪽지 다섯 장을 계산한 답은?");
    }

    @Override
    public void onAnswer(String text) {
        if (!isMiniGameOpen() || isCleared()) {
            return;
        }
        int value;
        try {
            value = Integer.parseInt(text.replace(" ", ""));
        } catch (NumberFormatException e) {
            updateMiniGame("쪽지 다섯 장을 계산한 답은?   (숫자만 입력하세요)");
            return;
        }
        if (value != answer) {
            fail();
            return;
        }
        clear();
        openAllDoors();
        sendClue("계산 장치", "정답! 어디선가 문이 열리는 소리가 났다.");
    }

    // 틀렸음 → 숫자 · 쪽지 자리를 새로 뽑고 처음부터 다시 모으게
    @Override
    public void reset() {
        newGame();
        sendClue("계산 장치", "삐- 틀렸다. 쪽지의 글씨가 모두 바뀌었다. 다시 읽어 오자.");
    }

    // ---------------- 숫자 뽑기 ----------------

    private void newGame() {
        pickNumbers();
        List<Integer> order = new ArrayList<>();
        for (int c = 0; c < NOTES; c++) {
            order.add(c);
        }
        Collections.shuffle(order, random);     // 자리 i에 색 order[i]
        for (int i = 0; i < NOTES; i++) {
            spotColor[i] = order.get(i);
            read[i] = false;
        }
        readCount = 0;
        picked = true;
    }

    // (흰색 + 초록) × 파랑 - 빨강 ÷ 노랑 을 앞에서부터 차례대로. 조건이 맞을 때까지 다시 뽑음
    private void pickNumbers() {
        while (true) {
            int white = 1 + random.nextInt(9);   // 1~9
            int green = random.nextInt(10);      // 0~9
            int blue = 2 + random.nextInt(8);    // 2~9 (× 1은 너무 쉬움)
            int red = random.nextInt(10);        // 0~9
            int yellow = 2 + random.nextInt(8);  // 2~9 (÷ 1은 너무 쉬움, ÷ 0은 안 됨)
            int value = (white + green) * blue - red;
            if (value < 0 || value % yellow != 0) {
                continue;   // 음수가 되거나 나누어떨어지지 않음 → 다시
            }
            numbers[0] = white;
            numbers[1] = green;
            numbers[2] = blue;
            numbers[3] = red;
            numbers[4] = yellow;
            answer = value / yellow;
            return;
        }
    }
}
