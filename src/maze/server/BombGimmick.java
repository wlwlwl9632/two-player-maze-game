package maze.server;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

import maze.common.MazeMap;
import maze.common.Protocol;
import maze.common.TableFile;

// 폭탄 선 자르기 (gimmick=bomb) — 러너와 관찰자가 같이 푸는 기믹 (C)
//
// 1. 폭탄(Q) 칸에 서서 Ctrl → 러너 화면에 폭탄 창 (MINIGAME:BOMB:모양|전구 색|자른 전선들)
//    창 왼쪽 위 전구 하나 = 모양(네모 · 원 · 타원) × 색(빨주노초파), 아래에 전선 5개
// 2. 러너가 전구를 채팅으로 설명 → 관찰자가 책 6 · 7 · 8쪽(모양별)에서 전구 색 → 자를 전선을 알려 줌
// 3. 러너가 전선 버튼 → ANSWER:색 → 맞으면 그 전선이 잘리고 새 전구 (MINIGAME_UPDATE, 창은 그대로)
//    5개를 다 자르면 성공 → 닫힌 문(D)이 열림
// 4. 틀린 전선 = 폭발 = 목숨 -1. **새 폭탄 없이 문이 날아가 그냥 다음 방으로** (12/02 사용자 결정, "실패 = 재도전"의 예외)
//
// 전구 모양은 폭탄 하나에 한 번만 (처음 들어올 때) 뽑는다 → 관찰자는 처음에 그 모양 쪽을 펴 두고 색만 듣는다
// 다음 전구 뽑기: 남은 전선 중 정답을 먼저 → 정해 둔 모양 표에서 그 전선으로 가는 전구 색
// (전구를 먼저 뽑으면 이미 자른 전선이 정답이 될 수 있음. 표가 1:1이라 거꾸로 찾기가 늘 된다)
// 나갔다 와도 자른 전선 · 지금 전구는 그대로. Esc로 닫고 다시 Ctrl하면 이어서
// 데이터: src/data/bomb_square.txt · bomb_circle.txt · bomb_oval.txt (전구 색|자를 전선) — 관찰자 책과 같은 파일
// 쓰는 부품: ① 데이터 파일(TableFile) ③ 선택형 창
public class BombGimmick extends Gimmick {

    // Protocol.BOMB_SHAPES와 같은 순서 (네모 · 원 · 타원)
    private static final String[] SHAPE_FILES = { "/data/bomb_square.txt", "/data/bomb_circle.txt", "/data/bomb_oval.txt" };
    private static final String[] SHAPES = Protocol.BOMB_SHAPES;
    private static final List<String> COLORS = Arrays.asList(Protocol.BOMB_COLORS);

    // 모양마다 "자를 전선 → 전구 색" (책 표를 거꾸로). 정답 전선을 먼저 고르고 전구 색을 찾으려고
    private final List<Map<String, String>> bulbForWire = new ArrayList<>();
    private boolean dataOk;
    private int bombs = 0;      // 폭탄(Q) 칸 수
    private final Random random = new Random();

    private final List<String> cut = new ArrayList<>();   // 자른 전선 (자른 순서)
    private String shape = null;    // 전구 모양 (null = 아직 안 뽑음). 한 번 뽑으면 폭탄이 끝날 때까지 그대로
    private int shapeIndex;         // shape의 번호 (SHAPES · bulbForWire 순서)
    private String bulb;            // 지금 전구 색
    private String answer;          // 지금 자를 전선
    private boolean exploded = false;

    public BombGimmick(GameRoom room, MazeMap map) {
        super(room, map);
        for (int y = 0; y < map.getHeight(); y++) {
            for (int x = 0; x < map.getWidth(); x++) {
                if (map.getTile(x, y) == MazeMap.DEVICE) {
                    bombs++;
                }
            }
        }
        if (bombs == 0) {
            log("폭탄(Q) 칸이 없음");
        }
        dataOk = loadData();
    }

    // 세 파일 읽기 + 검사: 줄 5개, 전구 색 5색이 한 번씩, 전선 색 5색이 한 번씩 (= 1:1)
    private boolean loadData() {
        for (String file : SHAPE_FILES) {
            Map<String, String> reverse = new HashMap<>();
            List<String> bulbs = new ArrayList<>();
            try {
                for (String[] row : TableFile.load(file, 2)) {
                    String bulbColor = row[0];
                    String wire = row[1];
                    if (!COLORS.contains(bulbColor) || !COLORS.contains(wire)) {
                        log(file + " 색은 빨강 · 주황 · 노랑 · 초록 · 파랑만: " + bulbColor + "|" + wire);
                        return false;
                    }
                    if (bulbs.contains(bulbColor) || reverse.containsKey(wire)) {
                        log(file + " 전구 색 · 전선 색은 한 번씩만 (1:1): " + bulbColor + "|" + wire);
                        return false;
                    }
                    bulbs.add(bulbColor);
                    reverse.put(wire, bulbColor);
                }
            } catch (IOException e) {
                log("데이터 파일 읽기 실패: " + e.getMessage());
                return false;
            }
            if (reverse.size() != COLORS.size()) {
                log(file + " 줄이 " + COLORS.size() + "개여야 함: " + reverse.size() + "개");
                return false;
            }
            bulbForWire.add(reverse);
        }
        return true;
    }

    private boolean ready() {
        return dataOk && bombs > 0;
    }

    @Override
    public void onEnter() {
        if (!ready()) {
            sendClue("폭탄", "폭탄이 고장 나 있다. (데이터 파일 · 폭탄 칸 문제 — 서버 창 확인)");
            return;
        }
        if (exploded) {
            sendClue("폭탄", "터진 폭탄 조각만 남아 있다. 문은 날아가 열려 있다.");
            return;
        }
        if (isCleared()) {
            return;
        }
        if (shape == null) {
            pickNext();     // 처음 들어올 때 한 번. 나갔다 와도 그대로
        }
        String text = "째깍째깍… 폭탄이다! 폭탄 위에서 Ctrl → 전구 모양 · 색을 관찰자에게 알려 주고 자를 전선을 들어라. 틀리면 펑!";
        if (!cut.isEmpty()) {
            text += " (자른 전선 " + cut.size() + "/" + COLORS.size() + ")";
        }
        sendClue("폭탄", text);
    }

    @Override
    public void onInspect(int x, int y, String dir) {
        if (map.getTile(x, y) != MazeMap.DEVICE || !ready()) {
            return;
        }
        if (exploded) {
            sendClue("폭탄", "이미 터진 폭탄이다. 열린 문으로 가자.");
            return;
        }
        if (isCleared()) {
            sendClue("폭탄", "전선이 모두 잘렸다. 폭탄은 멈췄다.");
            return;
        }
        // 열려 있어도 다시 보낸다: Esc는 러너 화면에서만 닫히고 서버는 모름 → 막으면 다시 못 엶
        openMiniGame(Protocol.MG_BOMB, content());
    }

    @Override
    public void onAnswer(String text) {
        if (!isMiniGameOpen() || isCleared() || exploded) {
            return;
        }
        if (!COLORS.contains(text) || cut.contains(text)) {
            return;     // 없는 색 · 이미 자른 전선 → 무시 (러너 화면은 자른 전선 버튼을 막아 둠)
        }
        if (!text.equals(answer)) {
            exploded = true;            // fail() 안에서 reset()이 불리므로 먼저 표시
            sendClue("폭탄", text + " 전선을 자르자… 펑!!!");
            fail();                     // GIMMICK_FAIL → 창 닫힘 → 목숨 -1 → (살아 있으면) reset()
            return;
        }
        cut.add(text);
        if (cut.size() == COLORS.size()) {
            clear();                    // 창은 GameRoom이 닫아 줌
            openAllDoors();
            sendClue("폭탄", "마지막 " + text + " 전선을 잘랐다. 째깍 소리가 멈췄다! 어디선가 문이 열리는 소리가 났다.");
            return;
        }
        pickNext();
        updateMiniGame(content());
        sendClue("폭탄", text + " 전선을 잘랐다. 전구가 바뀌었다! (" + cut.size() + "/" + COLORS.size() + ")");
    }

    // 틀린 전선으로 폭발한 뒤 (목숨이 남아 있을 때만 불림) → 다시 도전 없이 문이 열림
    @Override
    public void reset() {
        if (!exploded) {
            return;     // 이 기믹은 폭발 말고는 실패가 없다
        }
        openAllDoors();
        sendClue("폭탄", "폭발로 문이 날아갔다! 목숨 하나를 잃었지만 다음 방으로 갈 수 있다.");
    }

    // ---------------- 전구 뽑기 ----------------

    // 모양(처음 한 번만) → 남은 전선 중 정답 → 그 모양 표에서 그 전선으로 가는 전구 색
    private void pickNext() {
        if (shape == null) {
            shapeIndex = random.nextInt(SHAPES.length);
            shape = SHAPES[shapeIndex];
        }
        List<String> left = new ArrayList<>(COLORS);
        left.removeAll(cut);
        answer = left.get(random.nextInt(left.size()));
        bulb = bulbForWire.get(shapeIndex).get(answer);
    }

    // 창 내용: 모양|전구 색|자른 전선,자른 전선…
    private String content() {
        return shape + "|" + bulb + "|" + String.join(",", cut);
    }
}
