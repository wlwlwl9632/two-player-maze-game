package maze.server;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

import maze.common.DataFile;
import maze.common.MazeMap;
import maze.common.Protocol;

// 거짓말하는 인형 (gimmick=liar_doll) — 러너와 관찰자가 같이 푸는 기믹 (C)
//
// 1. 방에 들어오면 동화 한 권과 거짓말하는 인형(1~4)을 뽑음 → 러너에게 "「제목」 이야기" 단서
//    인형 셋은 동화와 맞는 말, 하나는 틀린 말을 한다
// 2. 인형 앞 제단(A)에서 Ctrl → 선택 창 [말 듣기] [거짓말쟁이로 고르기]
//    말 듣기 = 창이 닫히고 CLUE:인형 n:대사 (몇 번이든 다시 들을 수 있음)
//    고르기 = 확인 창 → 예 = 판정 / 아니오 = 닫기
// 3. 러너가 들은 말을 채팅으로 → 관찰자가 책상 동화책을 읽고 거짓말쟁이를 찾음
// 4. 맞으면 성공 → 닫힌 문(D)이 열림. 틀리면 목숨 -1 → 다른 동화 · 새 대사로 다시
//
// 인형(I)은 지나갈 수 없다 (onMove에서 막음). 번호는 위에서부터 줄 순서, 같은 줄이면 왼쪽부터 1~4
// 제단(A)도 같은 순서 → n번째 제단 = n번 인형
// 데이터: src/data/dolls.txt  묶음 = 동화 한 권, 첫 줄 제목, 그 아래 주제|O 또는 X|대사
// 쓰는 부품: ① 데이터 파일 ③ 선택형 · 확인형 창
public class LiarDollGimmick extends Gimmick {

    private static final String DATA_FILE = "/data/dolls.txt";
    private static final int DOLLS = 4;
    private static final String TRUE_MARK = "O";
    private static final String LIE_MARK = "X";

    // 창 단계: 지금 열린 창이 무엇인지 (ANSWER:1이 "말 듣기"인지 "예"인지 구분하려고)
    private static final int STAGE_NONE = 0;
    private static final int STAGE_MENU = 1;      // [말 듣기] [거짓말쟁이로 고르기]
    private static final int STAGE_CONFIRM = 2;   // 정말 고를지 [예] [아니오]

    // 동화 한 권 (dolls.txt의 묶음 하나)
    private static class Story {
        String title;
        List<String[]> truths = new ArrayList<>();   // {주제, 대사}
        List<String[]> lies = new ArrayList<>();
    }

    private final List<Story> stories;               // 못 읽었으면 null → 동작하지 않음
    private final List<int[]> altars = new ArrayList<>();   // 제단 자리 {x, y} (위에서부터 줄 순서)
    private int dollCount = 0;
    private final Random random = new Random();

    private Story story = null;                      // 이번 판 동화 (null = 아직 안 뽑음)
    private final String[] lines = new String[DOLLS]; // 인형마다 대사
    private int liar = -1;                           // 거짓말하는 인형 (0~3)
    private int stage = STAGE_NONE;
    private int chosen = -1;                         // 창을 연 제단 (0~3)

    public LiarDollGimmick(GameRoom room, MazeMap map) {
        super(room, map);
        for (int y = 0; y < map.getHeight(); y++) {
            for (int x = 0; x < map.getWidth(); x++) {
                if (map.getTile(x, y) == MazeMap.ALTAR) {
                    altars.add(new int[] { x, y });
                } else if (map.getTile(x, y) == MazeMap.DOLL) {
                    dollCount++;
                }
            }
        }
        if (altars.size() != DOLLS || dollCount != DOLLS) {
            log("인형(I) · 제단(A)이 " + DOLLS + "개씩이 아님: 인형 " + dollCount + "개, 제단 " + altars.size() + "개");
        }
        stories = loadStories();
    }

    // dolls.txt 읽기. 동화마다 제목 + 맞는 말 · 틀린 말. 모양이 틀리면 서버 창에 남기고 null
    private List<Story> loadStories() {
        List<List<String>> sets;
        try {
            sets = DataFile.loadSets(DATA_FILE);
        } catch (IOException e) {
            log("데이터 파일 읽기 실패: " + e.getMessage());
            return null;
        }
        List<Story> list = new ArrayList<>();
        for (List<String> set : sets) {
            Story s = new Story();
            s.title = set.get(0).strip();
            if (s.title.contains("|")) {
                // 제목 줄을 빠뜨리면 첫 대사가 제목이 되고 그 대사는 사라지므로 미리 알림
                log("dolls.txt 묶음 첫 줄은 동화 제목이어야 함: " + s.title);
                return null;
            }
            for (int i = 1; i < set.size(); i++) {
                String[] cols = set.get(i).split("\\|");
                if (cols.length != 3 || cols[0].isBlank() || cols[2].isBlank()) {
                    log("dolls.txt 줄 모양이 틀림 (주제|O 또는 X|대사): " + set.get(i));
                    return null;
                }
                String[] line = { cols[0].strip(), cols[2].strip() };
                if (cols[1].strip().equals(TRUE_MARK)) {
                    s.truths.add(line);
                } else if (cols[1].strip().equals(LIE_MARK)) {
                    s.lies.add(line);
                } else {
                    log("dolls.txt O · X가 아님: " + set.get(i));
                    return null;
                }
            }
            // 어느 거짓말을 뽑아도 주제가 다른 맞는 말이 3개 이상 있어야 함
            if (s.lies.isEmpty()) {
                log("dolls.txt 「" + s.title + "」에 거짓말(X)이 없음");
                return null;
            }
            for (String[] lie : s.lies) {
                if (truthsExcept(s, lie[0]).size() < DOLLS - 1) {
                    log("dolls.txt 「" + s.title + "」: 주제 '" + lie[0] + "'가 아닌 맞는 말(O)이 3개보다 적음");
                    return null;
                }
            }
            list.add(s);
        }
        return list;
    }

    private boolean ready() {
        return stories != null && altars.size() == DOLLS && dollCount == DOLLS;
    }

    @Override
    public void onEnter() {
        if (isCleared()) {
            return;
        }
        if (!ready()) {
            sendClue("인형", "인형들이 아무 말도 하지 않는다. (데이터 파일 · 인형 자리 문제 — 서버 창 확인)");
            return;
        }
        if (story == null) {
            newRound();     // 처음 들어올 때 한 번. 나갔다 와도 그대로 (실패했을 때만 새로)
        }
        sendClue("인형", "인형 4개가 「" + story.title + "」 이야기를 하고 있다. 하나는 거짓말쟁이다.");
    }

    // 인형 칸으로는 못 들어감 (풀고 난 뒤에도)
    @Override
    public boolean onMove(int nx, int ny, char tile) {
        return tile == MazeMap.DOLL;
    }

    @Override
    public void onLeave() {
        stage = STAGE_NONE;     // 창은 GameRoom이 닫아 줌
    }

    // 제단에서 Ctrl → 그 인형의 선택 창 (다른 창이 열려 있어도 새로 연다. 러너가 Esc로 닫았을 수도 있으므로)
    @Override
    public void onInspect(int x, int y, String dir) {
        if (!ready() || story == null) {
            return;
        }
        int k = altarAt(x, y);
        if (k < 0) {
            return;
        }
        if (isCleared()) {
            sendClue("인형 " + (k + 1), "인형은 조용히 눈을 감고 있다.");
            return;
        }
        chosen = k;
        stage = STAGE_MENU;
        openMiniGame(Protocol.MG_CHOICE, "인형 " + (k + 1) + " 앞이다.|말 듣기|거짓말쟁이로 고르기");
    }

    @Override
    public void onAnswer(String text) {
        if (!isMiniGameOpen() || isCleared() || chosen < 0) {
            return;
        }
        if (stage == STAGE_MENU) {
            if (text.equals("1")) {
                stage = STAGE_NONE;
                closeMiniGame();
                sendClue("인형 " + (chosen + 1), lines[chosen]);
            } else if (text.equals("2")) {
                stage = STAGE_CONFIRM;
                openMiniGame(Protocol.MG_CONFIRM, "인형 " + (chosen + 1) + "을(를) 거짓말쟁이로 고를까요? (틀리면 목숨 -1)");
            } else {
                openMiniGame(Protocol.MG_CHOICE, "인형 " + (chosen + 1) + " 앞이다.|말 듣기|거짓말쟁이로 고르기");
            }
        } else if (stage == STAGE_CONFIRM) {
            if (text.equals(Protocol.MG_YES)) {
                stage = STAGE_NONE;
                if (chosen == liar) {
                    clear();
                    openAllDoors();
                    sendClue("인형 " + (chosen + 1), "인형이 고개를 푹 숙였다. 정답! 어디선가 문이 열리는 소리가 났다.");
                } else {
                    fail();     // → 살아 있으면 reset()
                }
            } else {
                stage = STAGE_NONE;
                closeMiniGame();
            }
        }
    }

    // 틀린 인형을 골랐음 → 다른 동화 · 새 대사
    @Override
    public void reset() {
        stage = STAGE_NONE;
        newRound();
        sendClue("인형", "인형들이 깔깔 웃더니 다른 이야기를 시작했다. 「" + story.title + "」");
    }

    // ---------------- 뽑기 ----------------

    // 동화 (방금 것 말고) → 거짓말 1개 → 그 주제가 아닌 맞는 말 3개 → 인형 4개에 섞어서
    private void newRound() {
        story = DataFile.pickRandomExcept(stories, story);
        String[] lie = DataFile.pickRandom(story.lies);
        List<String[]> truths = truthsExcept(story, lie[0]);
        Collections.shuffle(truths, random);
        liar = random.nextInt(DOLLS);
        int t = 0;
        for (int i = 0; i < DOLLS; i++) {
            lines[i] = (i == liar) ? lie[1] : truths.get(t++)[1];
        }
    }

    // 주제가 topic이 아닌 맞는 말 (같은 주제가 두 번 나오지 않게 주제마다 하나만)
    private List<String[]> truthsExcept(Story s, String topic) {
        List<String[]> list = new ArrayList<>();
        List<String> used = new ArrayList<>();
        for (String[] line : s.truths) {
            if (!line[0].equals(topic) && !used.contains(line[0])) {
                list.add(line);
                used.add(line[0]);
            }
        }
        return list;
    }

    // (x, y)가 몇 번째 제단인지 (아니면 -1)
    private int altarAt(int x, int y) {
        for (int i = 0; i < altars.size(); i++) {
            if (altars.get(i)[0] == x && altars.get(i)[1] == y) {
                return i;
            }
        }
        return -1;
    }
}
