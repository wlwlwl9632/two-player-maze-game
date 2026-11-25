package maze.server;

import maze.common.MazeMap;

// 확인용 기믹 (gimmick=test). 진짜 기믹을 만들면 지워도 된다
// 1단계 : 방에 들어올 때마다 몇 번째인지 서버 창에 찍는다 (방마다 객체가 하나인지)
// 2단계 : 조사하면 서버가 아는 러너 위치 · 방향을 찍는다
// 3단계 : 조사하면 러너에게만 단서(CLUE)를 보내고, 답이 "열쇠"면 성공 · 아니면 실패
// 4단계 : 실패하면 목숨 -1, 살아 있으면 입구로 돌아감
// 점검   : 풀기 전에는 아래쪽으로 방을 못 나감(onMove), 떠날 때 로그(onLeave)
// 5단계 : 풀면 이 방의 닫힌 문(D)을 모두 바닥으로 (TILE)
public class TestGimmick extends Gimmick {

    private static final String ANSWER = "열쇠";

    private int enterCount = 0;

    public TestGimmick(GameRoom room, MazeMap map) {
        super(room, map);
    }

    @Override
    public void onEnter() {
        enterCount++;
        room.log("테스트 기믹 입장 (" + enterCount + "번째): " + map.getName()
                + (isCleared() ? " [이미 풂]" : ""));
    }

    @Override
    public void onInspect(int x, int y, String dir) {
        room.log("테스트 기믹 조사: (" + x + "," + y + ") " + dir
                + " 칸='" + map.getTile(x, y) + "'");
        // 단서 내용에 ':'가 있어도 잘리지 않는지 함께 확인
        sendClue("테스트 석판", "정답은 '" + ANSWER + "' (조사 위치 " + x + ":" + y + ")");
    }

    @Override
    public void onAnswer(String text) {
        room.log("테스트 기믹 답: " + text);
        // 이미 푼 뒤에 다시 답해도 clear() · fail()이 알아서 무시한다
        if (text.equals(ANSWER)) {
            clear();
            openDoors();
        } else {
            fail();
        }
    }

    // 점검 확인: 풀기 전에는 아래쪽(방 밖)으로 못 나감. 위쪽으로는 나갈 수 있다
    @Override
    public boolean onMove(int nx, int ny, char tile) {
        if (!isCleared() && ny >= map.getHeight()) {
            room.log("테스트 기믹: 풀기 전에는 아래로 못 나감");
            return true;
        }
        return false;
    }

    // 5단계 확인: 풀면 이 방의 닫힌 문(D)을 모두 바닥으로
    private void openDoors() {
        for (int y = 0; y < map.getHeight(); y++) {
            for (int x = 0; x < map.getWidth(); x++) {
                if (map.getTile(x, y) == MazeMap.DOOR) {
                    changeTile(x, y, MazeMap.FLOOR);
                }
            }
        }
    }

    @Override
    public void onLeave() {
        room.log("테스트 기믹 떠남: " + map.getName());
    }

    // 4단계 확인: 실패 후 살아 있으면 불림 → 러너를 입구로
    @Override
    public void reset() {
        room.log("테스트 기믹 다시 도전 → 입구로");
        returnToEntrance();
    }
}
