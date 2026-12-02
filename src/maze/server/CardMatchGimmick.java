package maze.server;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

import maze.common.MazeMap;
import maze.common.Protocol;

// 카드 짝 맞추기 (gimmick=card_match) — 러너와 관찰자가 같이 푸는 기믹 (C)
//
// 1. 방에 들어오면 과일 5쌍(10장)을 섞어 5초 동안 앞면 공개 (러너 방 바닥 · 관찰자 책상 "카드판" 둘 다)
// 2. 모두 뒷면이 되면 차례대로: 러너가 C 칸에서 Ctrl로 1장 → 관찰자가 카드판에서 1장 클릭 (OBS:CARD:번호)
//    같은 과일이면 두 장 다 앞면으로 남음. 다르면 1.5초 보여 준 뒤 다시 뒷면 + 기회 -1
// 3. 5쌍을 다 찾으면 성공 → 닫힌 문(D)이 열림. 기회 3번을 다 쓰면 실패 → 목숨 -1, 다시 섞고 공개부터
//
// 카드 번호: 방의 C 칸을 위에서부터 줄 순서로 0~9 (관찰자 카드판도 같은 배치 2줄 × 5칸)
// 차례는 서버가 관리한다. 차례가 아닐 때 온 입력 · 이미 앞면인 카드는 실패로 치지 않고 무시
// 방을 나갔다 오면: 찾은 짝 · 남은 기회는 그대로. 외우는 중이었으면 공개를 처음부터, 틀린 두 장을 보던 중이면 바로 정리
// 쓰는 부품: ② runLater (5초 공개 · 1.5초 보여 주기) ⑥ 관찰자 입력 OBS
public class CardMatchGimmick extends Gimmick {

    private static final int CARDS = Protocol.CARD_FRUITS.length * 2;   // 10장
    private static final int CHANCES = 3;
    private static final long SHOW_MS = 5000;     // 처음 공개
    private static final long MISS_MS = 1500;     // 틀린 두 장을 보여 주는 시간

    private final List<int[]> spots = new ArrayList<>();   // 카드 자리 {x, y} (맵의 C 칸, 위에서부터 줄 순서)
    private final Random random = new Random();

    private final String[] cards = new String[CARDS];      // 자리마다 과일
    private final boolean[] matched = new boolean[CARDS];  // 짝을 찾은 카드 (앞면으로 남음)
    private String turn = null;                            // 차례 (Protocol.CARD_SHOW · RUNNER · OBSERVER · CARD_WAIT). null = 아직 안 섞음
    private int first = -1;                                // 이번 차례에 러너가 뒤집은 카드
    private int second = -1;                               // 이번 차례에 관찰자가 뒤집은 카드
    private int chances = CHANCES;
    private int pairs = 0;
    private int round = 0;    // 예약(runLater)할 때마다 +1. 예약해 둔 일이 늦게 돌아도 그 뒤의 공개 · 틀림을 건드리지 않게

    public CardMatchGimmick(GameRoom room, MazeMap map) {
        super(room, map);
        for (int y = 0; y < map.getHeight(); y++) {
            for (int x = 0; x < map.getWidth(); x++) {
                if (map.getTile(x, y) == MazeMap.CARD) {
                    spots.add(new int[] { x, y });
                }
            }
        }
        if (spots.size() != CARDS) {
            log("카드 자리(C)가 " + CARDS + "개가 아님: " + spots.size() + "개");
        }
    }

    private boolean ready() {
        return spots.size() == CARDS;
    }

    @Override
    public void onEnter() {
        if (isCleared()) {
            sendState();    // 다 맞춘 카드판을 다시 보여 줌
            return;
        }
        if (!ready()) {
            sendClue("카드", "카드가 몇 장 없어졌다. (카드 자리 문제 — 서버 창 확인)");
            return;
        }
        if (turn == null) {
            shuffle();
        }
        if (turn.equals(Protocol.CARD_SHOW)) {
            startShow();    // 처음이거나, 외우는 중에 나갔다 옴 → 공개를 처음부터
        } else if (turn.equals(Protocol.CARD_WAIT)) {
            endMiss();      // 틀린 두 장을 보던 중에 나갔다 옴 → 바로 정리
        } else {
            sendState();
            sendClue("카드", "짝을 " + pairs + "쌍 찾았다. 남은 기회 " + chances + "번.");
        }
    }

    // 러너 차례: 서 있는 C 칸의 카드를 뒤집음
    @Override
    public void onInspect(int x, int y, String dir) {
        if (!ready() || turn == null || isCleared()) {
            return;
        }
        int i = spotAt(x, y);
        if (i < 0) {
            return;
        }
        if (turn.equals(Protocol.CARD_SHOW)) {
            sendClue("카드", "지금은 카드를 외울 시간이다.");
            return;
        }
        if (turn.equals(Protocol.OBSERVER)) {
            sendClue("카드", "관찰자가 짝을 고를 차례다.");
            return;
        }
        if (!turn.equals(Protocol.RUNNER)) {
            return;     // 틀린 두 장을 보여 주는 중
        }
        if (matched[i]) {
            sendClue("카드", "이미 짝을 찾은 카드다.");
            return;
        }
        first = i;
        turn = Protocol.OBSERVER;
        sendState();
        sendClue("카드", cards[i] + " 카드를 뒤집었다. 관찰자가 짝을 고를 차례.");
    }

    // 관찰자 차례: OBS:CARD:번호
    @Override
    public void onObserver(String text) {
        if (!ready() || turn == null || isCleared() || !turn.equals(Protocol.OBSERVER)) {
            return;
        }
        if (!text.startsWith(Protocol.CARD_PICK)) {
            return;
        }
        int i;
        try {
            i = Integer.parseInt(text.substring(Protocol.CARD_PICK.length()).strip());
        } catch (NumberFormatException e) {
            return;
        }
        if (i < 0 || i >= CARDS || i == first || matched[i]) {
            return;     // 범위 밖 · 러너가 고른 카드 · 이미 앞면 → 무시 (다시 고르면 됨)
        }
        second = i;
        if (cards[first].equals(cards[second])) {
            matched[first] = true;
            matched[second] = true;
            pairs++;
            first = -1;
            second = -1;
            if (pairs == Protocol.CARD_FRUITS.length) {
                turn = Protocol.CARD_DONE;
                sendState();
                clear();
                openAllDoors();
                sendClue("카드", "짝을 모두 찾았다! 어디선가 문이 열리는 소리가 났다.");
                return;
            }
            turn = Protocol.RUNNER;
            sendState();
            sendClue("카드", "짝이 맞았다! (" + pairs + "/" + Protocol.CARD_FRUITS.length + "쌍) 다시 러너 차례.");
            return;
        }
        // 틀림 → 두 장을 잠깐 보여 준 뒤 뒷면으로
        chances--;
        turn = Protocol.CARD_WAIT;
        sendState();
        sendClue("카드", cards[first] + " · " + cards[second] + " — 짝이 아니다. 남은 기회 " + chances + "번.");
        int myRound = ++round;
        runLater(MISS_MS, () -> {
            if (myRound == round && Protocol.CARD_WAIT.equals(turn)) {
                endMiss();
            }
        });
    }

    // 틀린 두 장을 뒷면으로. 기회를 다 썼으면 실패
    private void endMiss() {
        first = -1;
        second = -1;
        if (chances <= 0) {
            fail();     // → 살아 있으면 reset()에서 다시 섞음
            return;
        }
        turn = Protocol.RUNNER;
        sendState();
        sendClue("카드", "카드가 다시 뒤집혔다. 러너 차례.");
    }

    // 기회를 다 써서 목숨이 줄었음 → 다시 섞고 공개부터
    @Override
    public void reset() {
        shuffle();
        startShow();
    }

    // ---------------- 섞기 · 공개 · 보내기 ----------------

    private void shuffle() {
        List<String> deck = new ArrayList<>();
        for (String fruit : Protocol.CARD_FRUITS) {
            deck.add(fruit);
            deck.add(fruit);
        }
        Collections.shuffle(deck, random);
        for (int i = 0; i < CARDS; i++) {
            cards[i] = deck.get(i);
            matched[i] = false;
        }
        first = -1;
        second = -1;
        chances = CHANCES;
        pairs = 0;
        turn = Protocol.CARD_SHOW;
    }

    // 5초 동안 앞면 공개 → 러너 차례
    private void startShow() {
        turn = Protocol.CARD_SHOW;
        sendState();
        sendClue("카드", "카드 10장이 잠깐 뒤집혔다. " + (SHOW_MS / 1000) + "초 동안 외우자!");
        int myRound = ++round;
        runLater(SHOW_MS, () -> {
            if (myRound == round && Protocol.CARD_SHOW.equals(turn)) {
                turn = Protocol.RUNNER;
                sendState();
                sendClue("카드", "카드가 모두 엎어졌다. 러너 차례: 카드 칸에서 Ctrl.");
            }
        });
    }

    // 두 화면에 카드판 전체: CARD:차례:카드10장:남은기회
    private void sendState() {
        boolean allOpen = turn.equals(Protocol.CARD_SHOW) || turn.equals(Protocol.CARD_DONE);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < CARDS; i++) {
            if (i > 0) {
                sb.append(',');
            }
            boolean open = allOpen || matched[i] || i == first || i == second;
            sb.append(open ? cards[i] : Protocol.CARD_BACK);
        }
        broadcast(Protocol.CARD + turn + ":" + sb + ":" + chances);
    }

    // (x, y)가 몇 번 카드 자리인지 (아니면 -1)
    private int spotAt(int x, int y) {
        for (int i = 0; i < spots.size(); i++) {
            if (spots.get(i)[0] == x && spots.get(i)[1] == y) {
                return i;
            }
        }
        return -1;
    }
}
