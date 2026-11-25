package maze.server;

import maze.common.MazeMap;

// 1단계 확인용 기믹 (gimmick=test)
// 방에 들어올 때마다 서버 창에 몇 번째로 들어왔는지 찍는다
// → 같은 방에 다시 들어오면 숫자가 이어지는지(객체가 방마다 하나인지) 확인할 수 있다
// 진짜 기믹을 만들면 지워도 된다
public class TestGimmick extends Gimmick {

    private int enterCount = 0;

    public TestGimmick(GameRoom room, MazeMap map) {
        super(room, map);
    }

    @Override
    public void onEnter() {
        enterCount++;
        room.log("테스트 기믹 입장 (" + enterCount + "번째): " + map.getName());
    }

    // 2단계 확인: 이 방에서 Ctrl을 누르면 서버가 알고 있는 러너 위치 · 방향과 그 칸의 글자를 찍는다
    @Override
    public void onInspect(int x, int y, String dir) {
        room.log("테스트 기믹 조사: (" + x + "," + y + ") " + dir
                + " 칸='" + map.getTile(x, y) + "'");
    }
}
