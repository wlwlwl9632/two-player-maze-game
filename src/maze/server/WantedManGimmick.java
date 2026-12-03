package maze.server;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

import maze.common.MazeMap;
import maze.common.Protocol;

// 수상한 남자 찾기 (gimmick=wanted_man) — 러너와 관찰자가 같이 푸는 기믹 (C)
//
// 1. 방에 들어오면 남자 그림 4장(man1~4) 중 3장을 뽑아 남자 자리(F) 3곳에 세움 → TILE로 그 칸을 그림 번호 '1'~'4'로
//    그중 1명이 수배자 → 관찰자에게만 WANTED:그림번호 (책상 현상수배 포스터)
// 2. 러너가 남자들의 생김새(모자 · 안경 · 수염 · 옷 색)를 채팅으로 설명 → 관찰자가 포스터와 비교해서 알려 줌
// 3. 러너가 그 남자 앞 제단(A)에서 Ctrl → 확인 창 → 예 = 판정
// 4. 맞으면 성공 → 닫힌 문(D)이 열림. 틀리면 목숨 -1 → 3명 · 수배자를 새로 뽑음 (수배자는 방금과 다른 그림)
//
// 자리 번호(0~2)와 그림 번호(1~4)는 다르다: men[자리] = 그 자리에 선 남자의 그림 번호
// 남자 자리 · 제단 번호는 위에서부터 줄 순서, 같은 줄이면 왼쪽부터 → n번째 제단 = n번째 남자
// 남자 칸은 지나갈 수 없다 (onMove에서 막음)
// 쓰는 부품: ③ 확인형 창, 관찰자에게만 보내기(sendToObserver)
public class WantedManGimmick extends Gimmick {

    private static final int MEN = 3;              // 방에 세우는 남자 수
    private static final int PICTURES = 4;         // 남자 그림 수 (/images/wanted/man1~4.png)

    private final List<int[]> spots = new ArrayList<>();    // 남자 자리 {x, y}
    private final List<int[]> altars = new ArrayList<>();   // 제단 자리 {x, y}
    private final Random random = new Random();

    private int[] men = null;          // 자리마다 그림 번호 (null = 아직 안 뽑음)
    private int wantedSpot = -1;       // 수배자가 선 자리 (0~2)
    private int wantedPicture = 0;     // 수배자 그림 번호 (1~4). 다시 뽑을 때 이것과 다르게
    private int chosen = -1;           // 확인 창을 연 제단 (0~2)

    public WantedManGimmick(GameRoom room, MazeMap map) {
        super(room, map);
        for (int y = 0; y < map.getHeight(); y++) {
            for (int x = 0; x < map.getWidth(); x++) {
                if (map.getTile(x, y) == MazeMap.MAN_SPOT) {
                    spots.add(new int[] { x, y });
                } else if (map.getTile(x, y) == MazeMap.ALTAR) {
                    altars.add(new int[] { x, y });
                }
            }
        }
        if (spots.size() != MEN || altars.size() != MEN) {
            log("남자 자리(F) · 제단(A)이 " + MEN + "개씩이 아님: 남자 자리 " + spots.size() + "개, 제단 " + altars.size() + "개");
        }
    }

    private boolean ready() {
        return spots.size() == MEN && altars.size() == MEN;
    }

    @Override
    public void onEnter() {
        if (isCleared()) {
            return;
        }
        if (!ready()) {
            sendClue("남자", "아무도 없다. (남자 자리 문제 — 서버 창 확인)");
            return;
        }
        if (men == null) {
            newRound();     // 처음 들어올 때 한 번. 나갔다 와도 그대로 (실패했을 때만 새로)
        }
        sendToObserver(Protocol.WANTED + wantedPicture);   // 관찰자 화면이 바뀌었을 수도 있으니 들어올 때마다
        sendClue("남자", "남자 " + MEN + "명이 서 있다. 그중 하나가 현상수배범이다. 생김새를 관찰자에게 설명하자.");
    }

    // 남자 칸으로는 못 들어감 (풀고 난 뒤에도)
    @Override
    public boolean onMove(int nx, int ny, char tile) {
        return spotAt(nx, ny) >= 0;
    }

    @Override
    public void onLeave() {
        chosen = -1;        // 창은 GameRoom이 닫아 줌
    }

    // 제단에서 Ctrl → 그 남자를 지목할지 확인 창
    @Override
    public void onInspect(int x, int y, String dir) {
        if (!ready() || men == null) {
            return;
        }
        int k = altarAt(x, y);
        if (k < 0) {
            return;
        }
        if (isCleared()) {
            sendClue("남자 " + (k + 1), "남자는 딴청을 피우고 있다.");
            return;
        }
        chosen = k;
        openMiniGame(Protocol.MG_CONFIRM, (k + 1) + "번 남자를 수배자로 지목할까요? (틀리면 목숨 -1)");
    }

    @Override
    public void onAnswer(String text) {
        if (!isMiniGameOpen() || isCleared() || chosen < 0) {
            return;
        }
        int k = chosen;
        chosen = -1;
        if (!text.equals(Protocol.MG_YES)) {
            closeMiniGame();    // 아니오 (그 밖의 답도 판정하지 않고 닫기)
            return;
        }
        if (k == wantedSpot) {
            clear();            // 창은 GameRoom이 닫아 줌
            openAllDoors();
            sendClue("남자 " + (k + 1), "잡았다! 현상수배범이 맞다. 어디선가 문이 열리는 소리가 났다.");
        } else {
            fail();             // → 살아 있으면 reset()
        }
    }

    // 엉뚱한 사람을 지목했음 → 3명 · 수배자 새로
    @Override
    public void reset() {
        chosen = -1;
        newRound();
        sendToObserver(Protocol.WANTED + wantedPicture);
        sendClue("남자", "남자들이 뒤섞였다. 현상수배 포스터도 새로 붙었다.");
    }

    // ---------------- 뽑기 ----------------

    // 그림 1~4를 섞어 앞에서 3장 → 자리마다 세움. 수배자는 그 3명 중 하나 (방금 수배자 그림과 다르게)
    private void newRound() {
        List<Integer> pictures = new ArrayList<>();
        for (int i = 1; i <= PICTURES; i++) {
            pictures.add(i);
        }
        Collections.shuffle(pictures, random);
        men = new int[MEN];
        for (int i = 0; i < MEN; i++) {
            men[i] = pictures.get(i);
        }
        List<Integer> choices = new ArrayList<>();      // 수배자가 될 수 있는 자리
        for (int i = 0; i < MEN; i++) {
            if (men[i] != wantedPicture) {
                choices.add(i);
            }
        }
        wantedSpot = choices.get(random.nextInt(choices.size()));
        wantedPicture = men[wantedSpot];
        for (int i = 0; i < MEN; i++) {
            changeTile(spots.get(i)[0], spots.get(i)[1], (char) ('0' + men[i]));
        }
    }

    // (x, y)가 몇 번째 남자 자리인지 (아니면 -1)
    private int spotAt(int x, int y) {
        return indexOf(spots, x, y);
    }

    // (x, y)가 몇 번째 제단인지 (아니면 -1)
    private int altarAt(int x, int y) {
        return indexOf(altars, x, y);
    }

    private static int indexOf(List<int[]> list, int x, int y) {
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i)[0] == x && list.get(i)[1] == y) {
                return i;
            }
        }
        return -1;
    }
}
