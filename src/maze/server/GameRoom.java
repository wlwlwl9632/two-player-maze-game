package maze.server;

import java.io.IOException;
import java.util.Timer;
import java.util.TimerTask;

import maze.common.MazeMap;
import maze.common.Protocol;

// 두 플레이어의 역할 선택 및 게임 상태 관리
public class GameRoom {

    private Server server;

    // 접속한 플레이어 2명
    private UserService player1;
    private UserService player2;

    // 각 플레이어의 역할
    private String player1Role = Protocol.NONE;
    private String player2Role = Protocol.NONE;

    // 게임 시작 여부
    private boolean gameStarted = false;

    // ---- 미로 상태 (판정은 서버가 한다) ----
    private MazeMap map;
    private int runnerX;
    private int runnerY;
    private String runnerDir = Protocol.DOWN;
    private int hp = Protocol.MAX_HP;
    // 관찰자 지도에 밝혀진 칸 (explored[y][x], MazeMap의 tiles와 같은 순서)
    private boolean[][] explored;
    // 이동을 받는 중인지 (게임 오버 · 탈출 · 상대 퇴장 후에는 false)
    private boolean playing = false;
    // 한 명이라도 나갔는지 (나간 뒤에는 게임을 다시 시작하지 않는다)
    private boolean playerLeft = false;
    // 마지막으로 장애물에 부딪혀 체력이 줄어든 시각 (무적 시간 계산용)
    private long lastHitTime = 0;
    // 게임 오버 후 다시 시작 예약용
    private final Timer resetTimer = new Timer("reset-timer", true);

    public GameRoom(Server server) {
        this.server = server;
        try {
            map = MazeMap.load(Protocol.FIRST_MAP);
            server.AppendText("맵 불러옴: " + Protocol.FIRST_MAP
                    + " (" + map.getWidth() + "x" + map.getHeight() + ")");
        } catch (IOException e) {
            server.AppendText("맵 불러오기 실패: " + e.getMessage());
            e.printStackTrace();
        }
    }

    // 접속한 두 플레이어 등록
    public synchronized void setPlayers(
            UserService player1, UserService player2) {
        this.player1 = player1;
        this.player2 = player2;
    }

    // 역할 선택 처리
    // synchronized : 두 플레이어의 동시 선택을 순서대로 처리
    public synchronized void handleRoleSelection(
            UserService requester, String role) {
        String myRole;
        String otherRole;

        // 요청한 플레이어가 누구인지 확인
        if (requester == player1) {
            myRole = player1Role;
            otherRole = player2Role;
        } else if (requester == player2) {
            myRole = player2Role;
            otherRole = player1Role;
        } else {
            return;
        }

        // 상대가 이미 나간 경우 (혼자서는 시작할 수 없음)
        if (playerLeft) {
            requester.WriteOne(Protocol.ROLE_REJECTED + "OPPONENT_LEFT");
            return;
        }

        // 이미 게임이 시작된 경우
        if (gameStarted) {
            requester.WriteOne(Protocol.ROLE_REJECTED + "GAME_STARTED");
            return;
        }

        // 올바른 역할인지 검사
        if (!role.equals(Protocol.RUNNER)
                && !role.equals(Protocol.OBSERVER)) {
            requester.WriteOne(Protocol.ROLE_REJECTED + "INVALID_ROLE");
            return;
        }

        // 이미 역할을 선택한 플레이어인지 검사
        if (!myRole.equals(Protocol.NONE)) {
            requester.WriteOne(Protocol.ROLE_REJECTED + "ALREADY_SELECTED");
            return;
        }

        // 상대방이 이미 선택한 역할인지 검사
        if (role.equals(otherRole)) {
            server.AppendText(requester.getPlayerName() + " 역할 선택 거부: " + role);
            requester.WriteOne(Protocol.ROLE_REJECTED + role);

            // 현재 역할 상태 다시 전달
            broadcastRoleState();
            return;
        }

        // 요청한 플레이어의 역할만 저장
        if (requester == player1) {
            player1Role = role;
        } else {
            player2Role = role;
        }
        server.AppendText(requester.getPlayerName() + " 역할 선택: " + role);

        // 두 클라이언트 모두에게 현재 역할 상태 전달
        broadcastRoleState();

        // 두 플레이어 모두 직접 선택했는지 확인
        if (!player1Role.equals(Protocol.NONE)
                && !player2Role.equals(Protocol.NONE)) {
            gameStarted = true;
            server.AppendText("두 플레이어 역할 선택 완료!");
            server.AppendText("Player1 : " + player1Role);
            server.AppendText("Player2 : " + player2Role);

            // 두 클라이언트에 게임 시작 전달
            player1.WriteOne(Protocol.GAME_START);
            player2.WriteOne(Protocol.GAME_START);

            // 러너를 시작 위치에 두고 위치 · 체력 전달
            resetMaze();
        }
    }

    // ---------------- 미로 이동 ----------------

    // 러너를 시작 위치로, 체력을 가득 채워 두 플레이어에게 알림
    private synchronized void resetMaze() {
        if (map == null || playerLeft) {
            return;
        }
        runnerX = map.getStartX();
        runnerY = map.getStartY();
        runnerDir = Protocol.UP;
        hp = Protocol.MAX_HP;
        lastHitTime = 0;
        playing = true;
        // 탐색 기록을 새로 만들고 시작 위치 주변부터 밝힘 (POS보다 먼저)
        explored = new boolean[map.getHeight()][map.getWidth()];
        revealAround(runnerX, runnerY);
        broadcast(Protocol.POS + runnerX + ":" + runnerY + ":" + runnerDir);
        broadcast(Protocol.HP + hp);
    }

    // 러너 이동 요청 처리
    // synchronized : 이동 순서와 두 화면에 보내는 위치 순서를 같게 유지
    public synchronized void handleMove(UserService requester, String dir) {
        if (!playing || map == null) {
            return;
        }
        // 러너만 움직일 수 있다
        if (!getRole(requester).equals(Protocol.RUNNER)) {
            return;
        }

        int nx = runnerX;
        int ny = runnerY;
        switch (dir) {
            case Protocol.UP:    ny--; break;
            case Protocol.DOWN:  ny++; break;
            case Protocol.LEFT:  nx--; break;
            case Protocol.RIGHT: nx++; break;
            default:
                return; // 알 수 없는 방향
        }

        char tile = map.getTile(nx, ny);

        // 벽: 제자리에서 방향만 바꿈
        if (tile == MazeMap.WALL) {
            turn(dir);
            requester.WriteOne(Protocol.BUMP + Protocol.WALL);
            return;
        }

        // 장애물: 제자리, 체력 -1
        if (tile == MazeMap.OBSTACLE) {
            turn(dir);
            // 방금 부딪혔으면 무적 시간 동안은 체력을 깎지 않는다
            // (키를 누르고 있으면 MOVE가 계속 와서 순식간에 체력이 0이 되는 것 방지)
            long now = System.currentTimeMillis();
            if (now - lastHitTime < Protocol.HIT_COOLDOWN_MS) {
                return;
            }
            lastHitTime = now;
            requester.WriteOne(Protocol.BUMP + Protocol.OBSTACLE);
            hp--;
            broadcast(Protocol.HP + hp);
            server.AppendText("러너가 장애물에 부딪힘. 남은 체력: " + hp);
            if (hp <= 0) {
                gameOver();
            }
            return;
        }

        // 이동 성공
        runnerX = nx;
        runnerY = ny;
        runnerDir = dir;
        // 새 위치 주변을 관찰자 지도에 밝힘 (좌표를 바꾼 뒤, POS보다 먼저)
        revealAround(runnerX, runnerY);
        broadcast(Protocol.POS + runnerX + ":" + runnerY + ":" + runnerDir);

        // 출구 도착
        if (tile == MazeMap.EXIT) {
            playing = false;
            server.AppendText("러너가 출구에 도착했습니다!");
            broadcast(Protocol.CLEAR);
        }
    }

    // 제자리에서 바라보는 방향만 바꿔 알림
    private void turn(String dir) {
        if (!dir.equals(runnerDir)) {
            runnerDir = dir;
            broadcast(Protocol.POS + runnerX + ":" + runnerY + ":" + runnerDir);
        }
    }

    // 플레이어 한 명의 연결이 끊어짐 (UserService의 수신 스레드가 끝날 때 호출)
    // 게임을 멈추고 남은 플레이어에게 알린다
    public synchronized void handlePlayerLeft(UserService leaver) {
        if (playerLeft) {
            return;     // 이미 처리함
        }
        playerLeft = true;
        playing = false;    // 남은 러너가 보내는 MOVE는 이제 무시됨
        server.AppendText(leaver.getPlayerName() + " 연결 종료 → 게임을 멈춥니다.");

        UserService other = (leaver == player1) ? player2 : player1;
        if (other != null) {
            other.WriteOne(Protocol.OPPONENT_DISCONNECTED);
        }
    }

    // 체력 0: 게임 오버를 알리고 잠시 뒤 처음부터 다시 시작
    private void gameOver() {
        playing = false;
        server.AppendText("게임 오버! 잠시 후 다시 시작합니다.");
        broadcast(Protocol.GAME_OVER);
        resetTimer.schedule(new TimerTask() {
            @Override
            public void run() {
                synchronized (GameRoom.this) {
                    // 기다리는 3초 사이에 누가 나갔으면 다시 시작하지 않음
                    if (playerLeft) {
                        return;
                    }
                    broadcast(Protocol.GAME_RESET);
                    resetMaze();
                }
            }
        }, Protocol.RESET_DELAY_MS);
    }

    // (cx, cy) 주변 1칸(3x3) 중 아직 밝히지 않은 칸을 기록하고 관찰자에게 알림
    // 이미 synchronized 메서드(resetMaze, handleMove) 안에서만 호출된다
    private void revealAround(int cx, int cy) {
        UserService observer = getObserver();
        for (int dy = -1; dy <= 1; dy++) {
            for (int dx = -1; dx <= 1; dx++) {
                int x = cx + dx;
                int y = cy + dy;
                // 맵 밖은 건너뜀 (배열 범위를 직접 확인)
                if (x < 0 || y < 0 || x >= map.getWidth() || y >= map.getHeight()) {
                    continue;
                }
                // 이미 밝힌 칸은 다시 보내지 않음
                if (explored[y][x]) {
                    continue;
                }
                explored[y][x] = true;
                if (observer != null) {
                    observer.WriteOne(Protocol.EXPLORED + x + ":" + y);
                }
            }
        }
    }

    // 관찰자 역할의 플레이어 (없으면 null)
    private UserService getObserver() {
        if (Protocol.OBSERVER.equals(player1Role)) {
            return player1;
        }
        if (Protocol.OBSERVER.equals(player2Role)) {
            return player2;
        }
        return null;
    }

    // 플레이어의 역할
    private String getRole(UserService user) {
        if (user == player1) {
            return player1Role;
        }
        if (user == player2) {
            return player2Role;
        }
        return Protocol.NONE;
    }

    // 두 플레이어 모두에게 전송
    private void broadcast(String msg) {
        if (player1 != null) {
            player1.WriteOne(msg);
        }
        if (player2 != null) {
            player2.WriteOne(msg);
        }
    }

    // 채팅 처리
    // 클라이언트는 내용만 보내고, 보낸 사람의 역할은 서버가 확인해서 붙인다
    // synchronized : 두 플레이어가 동시에 채팅해도 두 화면의 채팅 순서를 같게 유지
    public synchronized void handleChat(UserService sender, String text) {
        // 앞뒤 공백 제거, 빈 메시지는 무시
        text = text.trim();
        if (text.isEmpty()) {
            return;
        }

        // 너무 긴 메시지는 최대 길이까지만 사용
        if (text.length() > Protocol.MAX_CHAT_LENGTH) {
            text = text.substring(0, Protocol.MAX_CHAT_LENGTH);
        }

        // 보낸 플레이어의 역할 확인
        String senderRole;
        if (sender == player1) {
            senderRole = player1Role;
        } else if (sender == player2) {
            senderRole = player2Role;
        } else {
            return;
        }

        // 역할을 고르기 전에는 채팅 불가
        if (senderRole.equals(Protocol.NONE)) {
            server.AppendText(sender.getPlayerName() + " 채팅 무시: 역할 선택 전");
            return;
        }

        // CHAT:역할:내용 형식으로 두 플레이어 모두에게 전달
        String msg = Protocol.CHAT + senderRole + ":" + text;
        player1.WriteOne(msg);
        player2.WriteOne(msg);
    }

    // 두 플레이어에게 현재 역할 상태 전달
    public synchronized void broadcastRoleState() {
        String msg = Protocol.ROLE_STATE + player1Role + ":" + player2Role;
        if (player1 != null) {
            player1.WriteOne(msg);
        }
        if (player2 != null) {
            player2.WriteOne(msg);
        }
    }
}
