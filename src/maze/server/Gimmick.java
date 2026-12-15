package maze.server;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.TimerTask;

import maze.common.DataFile;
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

    // 서버 창에 기록 (이것만은 지금 방 기믹이 아니어도 남는다). 예: 데이터 파일을 못 읽음
    protected void log(String text) {
        room.log("[기믹 " + map.getGimmickName() + "] " + text);
    }

    // 데이터 파일(src/data/*.txt)의 줄 목록. 못 읽으면 서버 창에 이유를 남기고 null
    // → 기믹 생성자에서 한 번 읽어 두고, null이면 그 기믹은 동작하지 않게 한다 (서버는 계속 돎)
    protected List<String> loadData(String resourcePath) {
        try {
            return DataFile.loadLines(resourcePath);
        } catch (IOException e) {
            log("데이터 파일 읽기 실패: " + e.getMessage());
            return null;
        }
    }

    // 러너에게만 단서 보내기. 이름에는 ':'를 쓰지 않는다
    protected void sendClue(String name, String text) {
        room.sendClue(this, name, text);
    }

    // 기믹 전용 메시지를 러너에게만 / 둘 다에게 (Protocol에 상수를 만들어 쓴다. 예: PREVIEW)
    protected void sendToRunner(String msg) {
        room.sendToRunner(this, msg);
    }

    // 관찰자에게만 (러너가 알면 안 되는 것. 예: 현상수배 포스터 WANTED)
    protected void sendToObserver(String msg) {
        room.sendToObserver(this, msg);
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

    // 러너가 지금 서 있는 칸 (서버가 아는 위치. 예: 시간이 다 됐을 때 발밑 색 판정)
    protected int getRunnerX() {
        return room.getRunnerX();
    }

    protected int getRunnerY() {
        return room.getRunnerY();
    }

    // 러너를 이 방에 들어온 칸으로 돌려보냄 (reset()에서 쓰면 "처음부터 다시")
    protected void returnToEntrance() {
        room.returnToEntrance(this);
    }

    // ---- 제한 시간 타이머 (부품 ②) ----
    // 사용법: onEnter(또는 장치를 조사했을 때)에서 startTimer(20) → 시간이 다 되면 onTimeUp()이 불린다
    //         답을 받으면 isTimeLeft()로 시간 안인지 확인, 도움(해킹)은 addTime(5)
    // 방을 나감 · 게임 오버 · 성공 · 실패 때는 GameRoom이 저절로 멈추고 TIMER:0을 보낸다
    // → 재도전 때 다시 시간을 재려면 reset()에서 startTimer를 다시 부른다

    private static final long TICK_MS = 200;   // 남은 시간 확인 간격 (보내는 건 초가 바뀔 때만)

    private TimerTask timerTask;               // 돌고 있는 제한 시간 (없으면 null)
    private long timerEndTime;                 // 끝나는 시각 (ms). 남은 초가 아니라 시각을 기억 → 판정이 정확
    private int lastSentSeconds = -1;          // 마지막으로 보낸 남은 초 (같으면 다시 안 보냄)
    private final List<TimerTask> laterTasks = new ArrayList<>();   // runLater로 예약한 일

    // 제한 시간 시작 (이미 돌고 있으면 처음부터 다시). 두 화면에 TIMER:초
    protected void startTimer(int seconds) {
        if (timerTask != null) {
            timerTask.cancel();     // 예전 것을 꼭 멈춘다 (안 그러면 둘이 같이 돌아 시간이 두 번씩 줄어든 것처럼 보임)
        }
        timerEndTime = System.currentTimeMillis() + seconds * 1000L;
        lastSentSeconds = -1;
        timerTask = room.scheduleFor(this, this::tickTimer, TICK_MS, TICK_MS);
        sendRemaining();
    }

    // 제한 시간 늘리기 (해킹 도움 등). 돌고 있을 때만
    protected void addTime(int seconds) {
        if (timerTask == null) {
            return;
        }
        timerEndTime += seconds * 1000L;
        sendRemaining();
    }

    // 제한 시간 멈춤 + 두 화면 표시 지우기 (TIMER:0)
    protected void stopTimer() {
        if (timerTask == null) {
            return;
        }
        timerTask.cancel();
        timerTask = null;
        lastSentSeconds = -1;
        broadcast(Protocol.TIMER + 0);
    }

    // 아직 시간이 남았는지 (답이 시간 안에 왔는지 판정할 때)
    // 끝나는 시각과 비교하므로, 0.2초 간격 확인 사이에 늦게 온 답도 정확히 걸러진다
    protected boolean isTimeLeft() {
        return timerTask != null && System.currentTimeMillis() < timerEndTime;
    }

    // 남은 초 (올림. 0.3초 남았으면 1). 타이머가 없으면 0
    protected int getRemainingSeconds() {
        if (timerTask == null) {
            return 0;
        }
        long left = timerEndTime - System.currentTimeMillis();
        return left <= 0 ? 0 : (int) ((left + 999) / 1000);
    }

    // ms 뒤에 job을 한 번 (예: 라운드 사이 쉬는 시간). 방을 나가거나 성공 · 실패하면 취소된다
    protected void runLater(long ms, Runnable job) {
        laterTasks.add(room.scheduleFor(this, job, ms, 0));
    }

    // 시간이 다 됐을 때 (TIMER:0을 보낸 뒤 불린다). 보통 fail()
    public void onTimeUp() {
    }

    // TICK_MS마다 (GameRoom 락 안, 지금 방 기믹일 때만)
    private void tickTimer() {
        if (timerTask == null) {
            return;     // 멈춘 직후 이미 줄을 서 있던 실행
        }
        if (System.currentTimeMillis() >= timerEndTime) {
            stopTimer();
            onTimeUp();
        } else {
            sendRemaining();
        }
    }

    // 남은 초가 바뀌었으면 두 화면에 TIMER:초
    private void sendRemaining() {
        int sec = getRemainingSeconds();
        if (sec != lastSentSeconds) {
            lastSentSeconds = sec;
            broadcast(Protocol.TIMER + sec);
        }
    }

    // GameRoom만 부른다 (방을 나감 · 성공 · 실패). 제한 시간이 돌고 있었으면 true → GameRoom이 TIMER:0을 보냄
    boolean cancelTimers() {
        for (TimerTask t : laterTasks) {
            t.cancel();
        }
        laterTasks.clear();
        if (timerTask == null) {
            return false;
        }
        timerTask.cancel();
        timerTask = null;
        lastSentSeconds = -1;
        return true;
    }

    // ---- 러너 미니게임 창 (부품 ③) ----
    // openMiniGame(Protocol.MG_DICTATION, 문장) → 러너 화면에 창 → 답은 onAnswer로 옴
    // 판정한 뒤에는 꼭 무언가를 보낸다 (updateMiniGame · closeMiniGame · clear · fail): 러너 창은 답을 보낸 뒤 잠겨 있다
    // 방을 나감 · 성공 · 실패 때는 GameRoom이 저절로 닫는다 → 재도전 때 다시 열려면 reset()에서 openMiniGame

    private boolean miniGameOpen = false;

    // 창 열기 (이미 열려 있으면 새 내용으로). kind는 Protocol.MG_… , 내용 구분은 '|' (선택형)
    protected void openMiniGame(String kind, String content) {
        miniGameOpen = true;
        sendToRunner(Protocol.MINIGAME + kind + ":" + content);
    }

    // 창은 그대로 두고 내용만 바꿈 (다음 문제). 입력칸이 비워지고 다시 입력할 수 있게 됨
    protected void updateMiniGame(String content) {
        if (miniGameOpen) {
            sendToRunner(Protocol.MINIGAME_UPDATE + content);
        }
    }

    protected void closeMiniGame() {
        if (miniGameOpen) {
            miniGameOpen = false;
            sendToRunner(Protocol.MINIGAME_CLOSE);
        }
    }

    protected boolean isMiniGameOpen() {
        return miniGameOpen;
    }

    // GameRoom만 부른다 (방을 나감 · 성공 · 실패). 열려 있었으면 true → GameRoom이 MINIGAME_CLOSE를 보냄
    boolean endMiniGame() {
        boolean was = miniGameOpen;
        miniGameOpen = false;
        return was;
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

    // 관찰자가 기믹에 직접 입력했을 때 (OBS:내용, 부품 ⑥. 앞뒤 공백을 지운, 비어 있지 않은 글)
    // 관찰자 화면이 보낸 값이라도 서버에서 다시 확인한다 (숫자인지, 범위 안인지, 지금 받을 차례인지)
    public void onObserver(String text) {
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

    // 도움 효과 안내를 두 화면에 (예: "러너의 시야가 한 칸 넓어집니다")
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
            case "dictation":
                return new DictationGimmick(room, map);
            case "math":
                return new MathGimmick(room, map);
            case "stopwatch":
                return new StopwatchGimmick(room, map);
            case "roulette":
                return new RouletteGimmick(room, map);
            case "color_floor":
                return new ColorFloorGimmick(room, map);
            case "note_calc":
                return new NoteCalcGimmick(room, map);
            case "card_match":
                return new CardMatchGimmick(room, map);
            case "liar_doll":
                return new LiarDollGimmick(room, map);
            case "hidden_lever":
                return new HiddenLeverGimmick(room, map);
            case "wanted_man":
                return new WantedManGimmick(room, map);
            case "shop":
                return new ShopGimmick(room, map);
            case "bomb":
                return new BombGimmick(room, map);
            default:
                return null;
        }
    }
}
