package maze.server;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

import maze.common.MazeMap;
import maze.common.Protocol;

// 동물 힌트 색 바닥 (gimmick=color_floor) — 러너와 관찰자가 같이 푸는 기믹 (C)
//
// 1. 방에 들어오면 방이 밝아지고, 잠시 뒤 1라운드
// 2. 라운드마다: 바닥을 5색으로 칠함(COLORS) + 벽화의 동물(CLUE) + 제한 시간(TIMER, time=초)
//    러너가 동물 이름을 채팅으로 → 관찰자가 책 "동물" 탭에서 색을 찾아 알려 줌 → 러너가 그 색 칸으로
// 3. 시간이 다 되면 서버가 "러너가 지금 서 있는 칸"의 색으로 판정
//    맞으면 다음 라운드 (3라운드까지 맞으면 성공 → 닫힌 문(D)이 열림)
//    틀리면 목숨 -1 → 잠시 뒤 1라운드부터 다시 (동물 · 색 배치 모두 새로 뽑음)
//
// 바닥 칠하기: 바닥(.) 칸을 2x2 덩어리로 나눠 덩어리마다 5색 중 하나. 5색이 모두 나오게,
//             라운드를 시작할 때 러너가 서 있는 덩어리는 정답 색이 아니게 (가만히 있어서는 못 맞힘)
// 데이터: src/data/animals.txt  동물|색|그림이름 (색은 빨강 파랑 초록 검정 흰색. 관찰자 책과 같은 파일)
// 방 파일 설정: time=초 (라운드마다 제한 시간, 없으면 20)
// 쓰는 부품: ① 데이터 파일 ② 제한 시간 · runLater
public class ColorFloorGimmick extends Gimmick {

    private static final String DATA_FILE = "/data/animals.txt";
    private static final int ROUNDS = 3;
    private static final int DEFAULT_SECONDS = 20;
    private static final long START_MS = 2000;     // 방에 들어와서 1라운드까지
    private static final long BREAK_MS = 3000;     // 라운드 사이 · 실패 뒤 다시 시작까지

    private final List<String[]> animals;          // {동물, 색, 그림이름}. 못 읽었으면 null → 동작하지 않음
    private final int seconds;
    private final Random random = new Random();

    private List<String[]> picked = new ArrayList<>();   // 이번 판의 동물 3마리 (서로 다름)
    private int round = 0;                               // 지금 라운드 (1부터, 0 = 시작 전)
    private int answer = 0;                              // 이번 라운드 정답 색 번호 (1~5)
    private int[][] colors;                              // 칸마다 색 번호 [y][x] (0 = 색 없음)

    public ColorFloorGimmick(GameRoom room, MazeMap map) {
        super(room, map);
        animals = loadAnimals();
        seconds = map.getIntProp("time", DEFAULT_SECONDS);
    }

    // animals.txt 읽기: 한 줄 = 동물|색|그림이름. 모양이 틀린 줄이 있으면 서버 창에 남기고 null
    private List<String[]> loadAnimals() {
        List<String> lines = loadData(DATA_FILE);
        if (lines == null) {
            return null;
        }
        List<String[]> list = new ArrayList<>();
        for (String line : lines) {
            String[] cols = line.split("\\|");
            if (cols.length != 3 || colorNumber(cols[1].strip()) == 0) {
                log("animals.txt 줄 모양이 틀림 (동물|색|그림이름, 색은 빨강 파랑 초록 검정 흰색): " + line);
                return null;
            }
            list.add(new String[] { cols[0].strip(), cols[1].strip(), cols[2].strip() });
        }
        if (list.size() < ROUNDS) {
            log("animals.txt 동물이 " + ROUNDS + "마리보다 적음");
            return null;
        }
        return list;
    }

    @Override
    public void onEnter() {
        if (isCleared()) {
            return;
        }
        sendToRunner(Protocol.LIT + "0");   // 바닥 색이 다 보이게 방을 밝힘
        if (animals == null) {
            sendClue("벽화", "벽화가 지워져 있다. (데이터 파일을 읽지 못함 — 서버 창 확인)");
            return;
        }
        round = 0;
        sendClue("벽화", "벽에 그림이 걸릴 자리가 있다. 곧 바닥에 색이 칠해진다!");
        runLater(START_MS, this::startGame);
    }

    // 1라운드부터: 이번 판 동물 3마리를 새로 뽑는다
    private void startGame() {
        List<String[]> copy = new ArrayList<>(animals);
        Collections.shuffle(copy, random);
        picked = new ArrayList<>(copy.subList(0, ROUNDS));
        startRound(1);
    }

    private void startRound(int n) {
        round = n;
        String[] animal = picked.get(n - 1);
        answer = colorNumber(animal[1]);
        paintFloor();
        sendToRunner(Protocol.LIT + "0");   // 라운드마다 한 번 더 (이 방에서 게임이 시작되면 처음 LIT은 화면이 생기기 전에 와서 사라짐)
        sendColors();
        sendClue("벽화 (" + n + "/" + ROUNDS + ")", animal[0] + " 그림이 그려져 있다. 무슨 색일까?");
        startTimer(seconds);
    }

    // 시간이 다 됨 → 러너 발밑 판정
    @Override
    public void onTimeUp() {
        if (round == 0) {
            return;
        }
        int stood = colorAt(getRunnerX(), getRunnerY());
        if (stood != answer) {
            String where = stood == 0 ? "색이 없는 칸" : Protocol.FLOOR_COLOR_NAMES[stood];
            round = 0;
            clearColors();
            sendClue("바닥", "발밑은 " + where + "이었다. 틀렸다!");
            fail();
            return;
        }
        if (round < ROUNDS) {
            int next = round + 1;
            clearColors();
            sendClue("바닥", round + "라운드 통과! 잠시 뒤 다음 그림이 걸린다.");
            runLater(BREAK_MS, () -> startRound(next));
            return;
        }
        round = 0;
        clearColors();
        clear();
        openAllDoors();
        sendClue("벽화", ROUNDS + "라운드 모두 통과! 어디선가 문이 열리는 소리가 났다.");
    }

    // 실패 후 살아 있으면: 잠시 뒤 1라운드부터 (동물도 새로)
    @Override
    public void reset() {
        sendClue("벽화", "처음부터 다시! 곧 새 그림이 걸린다.");
        runLater(BREAK_MS, this::startGame);
    }

    // ---------------- 바닥 칠하기 ----------------

    // 바닥(.) 칸을 2x2 덩어리로 묶어 덩어리마다 색. 조건을 만족할 때까지 다시 칠함 (몇 번이면 거의 됨)
    private void paintFloor() {
        int w = map.getWidth();
        int h = map.getHeight();
        int blocksW = (w + 1) / 2;
        int blocksH = (h + 1) / 2;
        int runnerBlockX = (getRunnerX() - 1) / 2;
        int runnerBlockY = (getRunnerY() - 1) / 2;
        for (int tries = 0; tries < 100; tries++) {
            int[][] block = new int[blocksH][blocksW];
            for (int by = 0; by < blocksH; by++) {
                for (int bx = 0; bx < blocksW; bx++) {
                    block[by][bx] = 1 + random.nextInt(5);
                }
            }
            colors = new int[h][w];
            boolean[] used = new boolean[6];
            for (int y = 0; y < h; y++) {
                for (int x = 0; x < w; x++) {
                    if (map.getTile(x, y) == MazeMap.FLOOR && x >= 1 && y >= 1) {
                        colors[y][x] = block[(y - 1) / 2][(x - 1) / 2];
                        used[colors[y][x]] = true;
                    }
                }
            }
            boolean allColors = used[1] && used[2] && used[3] && used[4] && used[5];
            boolean runnerOk = runnerBlockX < 0 || runnerBlockY < 0
                    || block[runnerBlockY][runnerBlockX] != answer;
            if (allColors && runnerOk) {
                return;
            }
        }
        // (방이 너무 작아 조건을 못 맞춰도 그대로 진행)
    }

    // COLORS:줄0:줄1:… 줄마다 칸 하나에 숫자 한 글자
    private void sendColors() {
        StringBuilder sb = new StringBuilder(Protocol.COLORS);
        for (int y = 0; y < colors.length; y++) {
            if (y > 0) {
                sb.append(':');
            }
            for (int x = 0; x < colors[y].length; x++) {
                sb.append(colors[y][x]);
            }
        }
        sendToRunner(sb.toString());
    }

    private void clearColors() {
        colors = null;
        sendToRunner(Protocol.COLORS);
    }

    private int colorAt(int x, int y) {
        if (colors == null || y < 0 || y >= colors.length || x < 0 || x >= colors[y].length) {
            return 0;
        }
        return colors[y][x];
    }

    // "빨강" → 1 … "흰색" → 5, 모르는 색 → 0
    private static int colorNumber(String name) {
        for (int i = 1; i < Protocol.FLOOR_COLOR_NAMES.length; i++) {
            if (Protocol.FLOOR_COLOR_NAMES[i].equals(name)) {
                return i;
            }
        }
        return 0;
    }
}
