package maze.server;

import maze.common.MazeMap;
import maze.common.Protocol;

// 5초 기억 가시방 (gimmick=spike_memory) — 러너 혼자 푸는 기믹
//
// 1. 방에 들어오면 5초 동안 방 전체를 보여 준다 (PREVIEW). 이 동안은 움직일 수 없다
// 2. 5초가 지나면 러너 화면이 아주 어두워진다. 가시(X) 위치를 기억해서 피해야 한다
// 3. 가시에 부딪히면 실패 → 목숨 -1 → 입구로 돌아가 5초 공개부터 다시
// 4. 레버(L) 칸에 서서 Ctrl로 조사하면 성공 → 닫힌 문(D)이 열린다
//
// 맵 파일에 X · L · D만 배치하면 같은 기믹을 여러 방에 쓸 수 있다
// 타이머 없이 "보여 주기가 끝나는 시각"만 기억한다 → onLeave에서 멈출 것이 없다
public class SpikeMemoryGimmick extends Gimmick {

    private static final int PREVIEW_SECONDS = 5;
    private static final int ASSIST_SIGHT = 1;     // 해킹 도움: 어두운 방 시야를 한 칸 넓힘

    // 이 시각 전까지는 이동을 막는다 (5초 공개 중)
    private long previewUntil = 0;
    // 해킹 도움을 받았는지 (받았으면 이 방에 다시 들어와도 넓은 시야를 다시 보낸다)
    private boolean assisted = false;

    public SpikeMemoryGimmick(GameRoom room, MazeMap map) {
        super(room, map);
    }

    @Override
    public void onEnter() {
        // 이미 푼 방에 다시 들어오면 그냥 일반 방
        if (isCleared()) {
            return;
        }
        startPreview();
        // 도움을 받은 방이면 넓은 시야도 다시 (러너 화면은 방을 옮길 때 시야를 원래대로 되돌림)
        if (assisted) {
            sendToRunner(Protocol.SIGHT + ASSIST_SIGHT);
        }
    }

    // 5초 공개 시작: 서버는 이동을 막고, 러너 화면은 방 전체를 보여 준 뒤 어두워진다
    private void startPreview() {
        previewUntil = System.currentTimeMillis() + PREVIEW_SECONDS * 1000L;
        sendToRunner(Protocol.PREVIEW + PREVIEW_SECONDS);
    }

    // 관찰자 도움을 받을 수 있는 기믹 (러너 혼자 푸는 B)
    @Override
    public boolean canAssist() {
        return true;
    }

    // 해킹 성공: 어두운 방에서 보이는 범위가 한 칸 넓어진다 (이 방에 있는 동안 계속)
    // 실패 후 재도전(reset)해도 그대로 유지된다
    @Override
    public void onAssist() {
        assisted = true;
        sendToRunner(Protocol.SIGHT + ASSIST_SIGHT);
        sendAssistEffect("러너의 시야가 한 칸 넓어집니다");
    }

    @Override
    public boolean onMove(int nx, int ny, char tile) {
        if (isCleared()) {
            return false;   // 푼 뒤에는 가시도 그냥 장애물 (원래 이동 판정대로)
        }
        // 5초 공개 중에는 움직일 수 없음
        if (System.currentTimeMillis() < previewUntil) {
            return true;
        }
        // 가시에 부딪힘 → 실패 (목숨 -1, 살아 있으면 reset()으로 처음부터)
        // 장애물 판정(무적 시간)보다 먼저 가로챈다: 이 방에서는 부딪힐 때마다 입구로 돌아가므로 연달아 깎이지 않는다
        if (tile == MazeMap.OBSTACLE) {
            // 장애물 판정을 가로챘으므로 러너 화면의 부딪힘 효과(흔들림 · 붉은 번쩍임)도 직접 보낸다
            // (안 보내면 아무 반응 없이 입구로 순간이동해서 왜 실패했는지 알기 어렵다)
            sendToRunner(Protocol.BUMP + Protocol.OBSTACLE);
            fail();
            return true;
        }
        return false;
    }

    @Override
    public void onInspect(int x, int y, String dir) {
        if (isCleared()) {
            return;
        }
        // 레버 칸에 서서 조사해야 한다 (5초 공개 중에는 어차피 못 움직이므로 따로 막지 않음)
        if (map.getTile(x, y) == MazeMap.LEVER) {
            clear();
            openAllDoors();
            sendClue("레버", "철컥! 어디선가 문이 열리는 소리가 났다.");
        }
    }

    // 실패 후 살아 있으면: 입구로 돌아가 5초 공개부터 다시
    @Override
    public void reset() {
        returnToEntrance();
        startPreview();
    }
}
