package maze.server;

import maze.common.MazeMap;
import maze.common.Protocol;

// 방 하나에 붙는 기믹(퍼즐)의 공통 틀
// - 맵 파일에 gimmick=이름 줄이 있는 방에만 붙는다
// - 방마다 객체를 하나씩 만들어 게임이 끝날 때까지 들고 있는다 (나갔다 들어와도 상태 유지)
// - 기믹마다 필요한 메서드만 덮어쓴다. 나머지는 아무 일도 하지 않는 기본 동작
//
// 판정은 서버가 하므로 이 클래스는 서버(maze.server)에만 있다
public abstract class Gimmick {

    protected final GameRoom room;  // 메시지 보내기 · 체력 처리 등은 GameRoom을 통해서
    protected final MazeMap map;    // 이 기믹이 붙은 방
    private boolean cleared = false; // 풀었는지 (GameRoom.clearGimmick()에서 true)

    protected Gimmick(GameRoom room, MazeMap map) {
        this.room = room;
        this.map = map;
    }

    // 이미 푼 기믹인지 (풀고 나간 방에 다시 들어왔을 때 등에 쓴다)
    public boolean isCleared() {
        return cleared;
    }

    // GameRoom.clearGimmick()만 부른다 (같은 패키지)
    void setCleared() {
        cleared = true;
    }

    // ---- 관찰자 도움 (해킹) ----
    private boolean assistUsed = false;  // 이 기믹에 도움을 썼는지 (성공 · 실패 상관없이 1번)

    // 관찰자 도움을 받을 수 있는 기믹인지. 러너 혼자 푸는 기믹(B)만 true로 덮어쓴다
    public boolean canAssist() {
        return false;
    }

    // 도움을 썼는지. reset()(실패 후 재도전)에서도 지우지 않는다 → 기믹당 1번
    // 게임 오버 뒤에는 GameRoom이 기믹 객체를 새로 만들므로 다시 1번 생긴다
    public boolean isAssistUsed() {
        return assistUsed;
    }

    // GameRoom.handleAssist()만 부른다
    void setAssistUsed() {
        assistUsed = true;
    }

    // ---- 기믹에서 쓰는 도구 (자기 자신을 함께 넘겨서, 지금 방의 기믹일 때만 처리됨) ----

    // 러너에게만 단서 보내기. 이름에는 ':'를 쓰지 않는다
    protected void sendClue(String name, String text) {
        room.sendClue(this, name, text);
    }

    // 기믹 전용 메시지를 러너에게만 / 둘 다에게 (Protocol에 상수를 만들어 쓴다. 예: PREVIEW)
    protected void sendToRunner(String msg) {
        room.sendToRunner(this, msg);
    }

    protected void broadcast(String msg) {
        room.broadcastFrom(this, msg);
    }

    // 이 방의 닫힌 문(D)을 모두 바닥으로 (기믹을 풀었을 때 흔히 쓰는 보상)
    protected void openAllDoors() {
        for (int y = 0; y < map.getHeight(); y++) {
            for (int x = 0; x < map.getWidth(); x++) {
                if (map.getTile(x, y) == MazeMap.DOOR) {
                    changeTile(x, y, MazeMap.FLOOR);
                }
            }
        }
    }

    // 이 기믹을 풀었음 (두 번 불러도 알림은 한 번)
    protected void clear() {
        room.clearGimmick(this);
    }

    // 이 기믹에 실패함 → 목숨 -1, 살아 있으면 이어서 reset()이 불린다
    protected void fail() {
        room.failGimmick(this);
    }

    // 이 방의 (x, y) 칸을 c로 바꿈 → 두 화면에 TILE (예: 문 열기 changeTile(x, y, '.'))
    // 바닥 계열 글자(. D X E 등)끼리만. 게임 오버 후에는 서버가 모두 원래대로 되돌린다
    protected void changeTile(int x, int y, char c) {
        room.changeTile(this, x, y, c);
    }

    // 러너를 이 방에 들어온 칸으로 돌려보냄 (reset()에서 쓰면 "처음부터 다시")
    protected void returnToEntrance() {
        room.returnToEntrance(this);
    }

    // 러너가 이 방에 들어온 직후 (ROOM · EXPLORED · POS를 보낸 뒤에 불린다)
    public void onEnter() {
    }

    // 러너가 이 방을 떠날 때 (다른 방으로 이동 · 게임 오버 · 출구 도착 · 상대 퇴장)
    // 타이머를 쓰는 기믹은 여기서 멈춘다 (onEnter에서 시작 → onLeave에서 멈춤이 짝)
    // 이 메서드가 불릴 때는 이미 "지금 방 기믹"이 아니라서 sendClue · clear · fail은 무시된다
    public void onLeave() {
    }

    // 러너가 (nx, ny)로 움직이려 할 때 (벽 · 장애물 · 방 밖 판정보다 먼저). tile은 그 칸의 글자
    // 방 밖 좌표일 수도 있다 (그때 tile은 벽 '#') → 풀기 전에는 방을 못 나가게 하는 데 쓸 수 있다
    // true를 돌려주면 "기믹이 이 이동을 처리했음" → GameRoom은 원래 이동 판정을 하지 않는다
    // (예: 5초 공개 중에는 true로 이동 막기, 가시 칸이면 fail() 부르고 true)
    public boolean onMove(int nx, int ny, char tile) {
        return false;
    }

    // 러너가 (x, y)에서 dir 방향을 보고 조사(Ctrl)했을 때 (INSPECT)
    public void onInspect(int x, int y, String dir) {
    }

    // 러너가 답을 입력했을 때 (ANSWER. 앞뒤 공백을 지운, 비어 있지 않은 글)
    public void onAnswer(String text) {
    }

    // 실패해서 목숨이 줄었지만 아직 살아 있을 때 (fail() 뒤에 GameRoom이 부른다)
    // 다시 도전할 수 있게 처음 상태로: 정답 새로 뽑기, 러너를 입구로(returnToEntrance) 등
    // 게임 오버가 되면 불리지 않는다 (그때는 게임 전체가 처음부터)
    public void reset() {
    }

    // 관찰자가 해킹에 성공했을 때 (ASSIST:OK). 기믹마다 효과를 적용하고 sendAssistEffect로 알린다
    // "썼음" 표시와 ASSIST_END는 GameRoom이 먼저 해 둔다. 실패(ASSIST:FAIL)면 불리지 않는다
    public void onAssist() {
    }

    // 도움 효과 안내를 두 화면에 (예: "방 전체를 2초 더 봅니다")
    protected void sendAssistEffect(String text) {
        broadcast(Protocol.ASSIST_EFFECT + text);
    }

    // ---------------- 이름으로 기믹 만들기 ----------------

    // 맵 파일의 gimmick= 이름에 맞는 기믹 객체. 모르는 이름이면 null
    // 새 기믹을 추가할 때는 클래스를 하나 만들고 여기에 case 한 줄만 추가한다
    public static Gimmick create(String name, GameRoom room, MazeMap map) {
        switch (name) {
            case "test":
                return new TestGimmick(room, map);
            case "spike_memory":
                return new SpikeMemoryGimmick(room, map);
            default:
                return null;
        }
    }
}
