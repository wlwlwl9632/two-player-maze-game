package maze.server;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.Timer;
import java.util.TimerTask;

import maze.common.MazeMap;
import maze.common.Protocol;
import maze.common.World;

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
    private World world;            // 전체 지도 (방 배치)
    private MazeMap map;            // 러너가 지금 있는 방
    private int roomX;              // 지금 방의 전체 지도 좌표 (열)
    private int roomY;              // 지금 방의 전체 지도 좌표 (행)
    private int runnerX;
    private int runnerY;
    private String runnerDir = Protocol.DOWN;
    private int hp = Protocol.MAX_HP;
    // 관찰자 지도에 밝혀진 칸 (explored[y][x], MazeMap의 tiles와 같은 순서). 지금 방 것
    private boolean[][] explored;
    // 방마다의 탐색 기록 ("열,행" → explored). 갔던 방에 다시 들어가면 밝혀 둔 칸이 그대로 보인다
    private final Map<String, boolean[][]> exploredByRoom = new HashMap<>();
    // 스위치 발판으로 불을 켠 방 ("열,행"). 한 번 켜면 다시 시작할 때까지 계속 켜져 있다
    private final Set<String> litRooms = new HashSet<>();
    // 열쇠를 얻은 방 · 문(G)을 연 방 ("열,행"). 다시 시작할 때까지 유지
    private final Set<String> keysTaken = new HashSet<>();
    private final Set<String> gatesOpen = new HashSet<>();
    // 회복 하트: 방 → 떨어진 칸 {x, y}. 주우면 heartsTaken에 들어간다 (다시 시작할 때까지 유지)
    private final Map<String, int[]> heartsDropped = new HashMap<>();
    private final Set<String> heartsTaken = new HashSet<>();
    // 번호를 맞혀 함정을 멈춘 방 ("열,행")
    private final Set<String> solvedRooms = new HashSet<>();
    private long lastToggle = 0;        // 관찰자가 마지막으로 기계 블록을 바꾼 시각
    private static final long TOGGLE_COOLDOWN_MS = 300;
    // 이동을 받는 중인지 (게임 오버 · 탈출 · 상대 퇴장 후에는 false)
    private boolean playing = false;
    // 한 명이라도 나갔는지 (나간 뒤에는 게임을 다시 시작하지 않는다)
    private boolean playerLeft = false;
    // 마지막으로 장애물에 부딪혀 체력이 줄어든 시각 (무적 시간 계산용)
    private long lastHitTime = 0;
    // 게임 오버 후 다시 시작 예약용
    private final Timer resetTimer = new Timer("reset-timer", true);
    // 화살 함정 (지금 방에 있으면. 없으면 null)
    private ArrowTrap trap;
    private static final long TRAP_TICK_MS = 30;
    private final Timer trapTimer = new Timer("trap-timer", true);
    // 기믹 타이머 (제한 시간 · 라운드 · "몇 초 뒤에 하기"). 모든 기믹이 같이 쓴다 (scheduleFor)
    private final Timer gimmickTimer = new Timer("gimmick-timer", true);
    private long lastWalkTime = 0;      // 러너가 마지막으로 칸을 옮긴 시각 (함정이 걷는 방향을 노릴 때 사용)
    private long lastGuardClick = 0;    // 관찰자가 마지막으로 벽을 세우거나 지운 시각 (너무 빠른 조작 막기)
    private static final long GUARD_COOLDOWN_MS = 250;

    // ---- 기믹 ----
    // 방마다의 기믹 ("열,행" → 기믹). 처음 들어갈 때 만들고, 게임을 다시 시작하면 비운다
    private final Map<String, Gimmick> gimmicks = new HashMap<>();
    // 관찰자 핸드폰에 표시한 방 ("열,행,종류"). 다시 시작(respawn)해도 그대로, 처음부터(resetMaze)면 지움
    private final java.util.Set<String> mapMarks = new java.util.LinkedHashSet<>();
    // 게임 오버 때 러너가 있던 방 중 아직 못 푼 기믹 방 ("열,행", 없으면 null) → respawn이 그 기믹만 처음 상태로
    private String retryRoom = null;
    // 지금 방의 기믹 (기믹이 없는 방이면 null)
    private Gimmick gimmick;
    // 러너가 지금 방에 들어온 칸과 방향 (기믹 실패 후 입구로 돌려보낼 때)
    private int entryX;
    private int entryY;
    private String entryDir = Protocol.UP;

    public GameRoom(Server server) {
        this.server = server;
        try {
            world = World.load();
            map = world.getStartRoom();
            server.AppendText("전체 지도 불러옴. 시작 방 (" + world.getStartRoomX() + ","
                    + world.getStartRoomY() + "): " + map.getName()
                    + " (" + map.getWidth() + "x" + map.getHeight() + ")");
        } catch (IOException e) {
            server.AppendText("맵 불러오기 실패: " + e.getMessage());
            e.printStackTrace();
        }
        // 함정 방 진행 (러너가 함정 방에 있고 게임 중일 때만 실제로 움직인다)
        trapTimer.scheduleAtFixedRate(new TimerTask() {
            @Override
            public void run() {
                synchronized (GameRoom.this) {
                    tickTrap();
                }
            }
        }, TRAP_TICK_MS, TRAP_TICK_MS);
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
        if (world == null || playerLeft) {
            return;
        }
        retryRoom = null;
        mapMarks.clear();
        moveToStart(true);
        hp = Protocol.MAX_HP;
        lastHitTime = 0;
        playing = true;
        // 탐색 기록을 모두 지우고 시작 방부터 (ROOM → EXPLORED → POS 순서)
        exploredByRoom.clear();
        litRooms.clear();
        keysTaken.clear();
        gatesOpen.clear();
        solvedRooms.clear();
        heartsDropped.clear();
        heartsTaken.clear();
        explored = exploredFor(roomX, roomY);
        // 기믹도 처음 상태로 (지난 판에 풀어 둔 기믹이 남지 않게)
        gimmicks.clear();
        // 기믹이 바꾼 칸(열린 문 등)도 모든 방에서 원래대로 (World가 방을 캐시해서 그대로 남아 있음)
        world.restoreAllTiles();
        broadcast(Protocol.ROOM + roomX + ":" + roomY);
        sendRoomObjects();
        startTrap();
        revealAround(runnerX, runnerY);
        broadcast(Protocol.POS + runnerX + ":" + runnerY + ":" + runnerDir);
        broadcast(Protocol.HP + hp);
        enterGimmick();
    }

    // 목숨을 다 쓴 뒤 다시 시작: **러너만 시작 방 시작 칸으로** 옮기고 체력을 채운다
    // 가 본 방 · 밝힌 칸 · 푼 기믹 · 열쇠 · 열린 문 · 하트 · (나중에) 유물은 모두 그대로
    // 단 죽은 방의 기믹(아직 못 푼 것)만 처음 상태로: 기믹 객체를 버리고 그 방 칸도 원래대로
    // → 그 방에 다시 들어가면 처음 온 것처럼 새로 시작 (클라이언트도 RESPAWN:열:행을 받고 그 방 칸을 되돌림)
    private synchronized void respawn() {
        if (world == null || playerLeft) {
            return;
        }
        String restored = "";
        if (retryRoom != null) {
            String[] p = retryRoom.split(",");
            int rx = Integer.parseInt(p[0]);
            int ry = Integer.parseInt(p[1]);
            gimmicks.remove(retryRoom);
            MazeMap dead = world.getRoom(rx, ry);
            if (dead != null) {
                dead.restoreTiles();
            }
            restored = rx + ":" + ry;
            retryRoom = null;
        }
        broadcast(Protocol.RESPAWN + restored);
        moveToStart(false);     // 시험용 시작 방(-Dmaze.start)이 있어도 진짜 시작 방으로
        hp = Protocol.MAX_HP;
        lastHitTime = 0;
        playing = true;
        explored = exploredFor(roomX, roomY);
        server.AppendText("러너가 시작 방 (" + roomX + "," + roomY + ")에서 다시 시작 (가 본 방 · 푼 기믹은 그대로)");

        // 방을 옮길 때와 같은 순서: ROOM → 불 → 방 물건 → 함정 → 바뀐 칸 → 밝힌 칸 → POS → HP → 기믹
        broadcast(Protocol.ROOM + roomX + ":" + roomY);
        if (litRooms.contains(roomX + "," + roomY)) {
            broadcast(Protocol.LIT + "0");
        }
        sendRoomObjects();
        startTrap();
        resendTiles();
        resendExplored();
        revealAround(runnerX, runnerY);
        broadcast(Protocol.POS + runnerX + ":" + runnerY + ":" + runnerDir);
        broadcast(Protocol.HP + hp);
        enterGimmick();
    }

    // 관찰자 핸드폰 지도에 방 하나를 표시 (가는 길은 안 보이고 그 방 자리만)
    // 예) NPC와 이야기하면 유물 방마다: markRoom(9, 5, Protocol.MARK_RELIC)
    // 같은 표시는 한 번만 보낸다. 목숨을 다 써서 다시 시작해도 표시는 남는다
    synchronized void markRoom(int x, int y, String kind) {
        if (!mapMarks.add(x + "," + y + "," + kind)) {
            return;
        }
        UserService observer = getObserver();
        if (observer != null) {
            observer.WriteOne(Protocol.MAP_MARK + x + ":" + y + ":" + kind);
        }
        server.AppendText("관찰자 핸드폰에 표시: 방 (" + x + "," + y + ") " + kind);
    }

    // 러너를 시작 방 시작 칸으로 (방 · 위치 · 방향만 바꿈. 보내는 것은 부른 쪽에서)
    // useTestRoom: 게임을 처음 시작할 때만 시험용 시작 방(-Dmaze.start)을 쓴다
    private void moveToStart(boolean useTestRoom) {
        roomX = world.getStartRoomX();
        roomY = world.getStartRoomY();
        map = world.getStartRoom();
        runnerX = map.getStartX();
        runnerY = map.getStartY();
        // 테스트용: 서버를 java -Dmaze.start=열,행 ... 으로 켜면 그 방에서 시작 (평소에는 쓰지 않음)
        int[] test = useTestRoom ? testStartRoom() : null;
        if (test != null) {
            roomX = test[0];
            roomY = test[1];
            map = world.getRoom(roomX, roomY);
            int[] entry = entryCell(map);
            runnerX = entry[0];
            runnerY = entry[1];
            server.AppendText("[테스트] 방 (" + roomX + "," + roomY + ")에서 시작");
        }
        runnerDir = Protocol.UP;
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

        // 지금 방의 기믹이 이 이동을 먼저 볼 기회 (예: 5초 공개 중 이동 막기, 가시를 밟으면 실패,
        // 풀기 전에는 방 밖으로 못 나가게). true면 기믹이 처리했으니 아래 판정은 하지 않는다
        // 방 밖 좌표도 넘긴다 (그 칸은 getTile이 벽 '#'으로 돌려줌) → 방을 나가는 이동도 막을 수 있다
        if (gimmick != null && gimmick.onMove(nx, ny, map.getTile(nx, ny))) {
            return;
        }

        // 방 밖으로 나가는 이동: 이웃 방이 있으면 그 방으로 들어감
        if (nx < 0 || ny < 0 || nx >= map.getWidth() || ny >= map.getHeight()) {
            // 안 열린 문 칸에 서 있으면 그쪽으로 나갈 수 없다 (gate_oneway 방은 들어올 수는 있다)
            boolean lockedHere = map.getTile(runnerX, runnerY) == MazeMap.GATE
                    && !gatesOpen.contains(roomX + "," + roomY);
            if (!lockedHere && enterNeighborRoom(dir, nx, ny)) {
                return;
            }
            // 이웃 방이 없으면 벽처럼 막힘 (아래 벽 처리로)
        }

        char tile = map.getTile(nx, ny);

        // 벽 · 닫힌 문, 지금 벽으로 올라와 있는 방패 블록, 아직 안 열린 잠긴 통로: 제자리에서 방향만 바꿈
        if (tile == MazeMap.WALL || tile == MazeMap.DOOR
                || (trap != null && trap.isRaised(nx, ny))
                || (tile == MazeMap.GATE && !gatesOpen.contains(roomX + "," + roomY))) {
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
            damage("장애물에 부딪힘");
            return;
        }

        // 이동 성공
        lastWalkTime = System.currentTimeMillis();
        runnerX = nx;
        runnerY = ny;
        runnerDir = dir;
        // 새 위치 주변을 관찰자 지도에 밝힘 (좌표를 바꾼 뒤, POS보다 먼저)
        revealAround(runnerX, runnerY);
        broadcast(Protocol.POS + runnerX + ":" + runnerY + ":" + runnerDir);

        // 날아가는 화살이 있는 칸으로 걸어 들어감
        if (trap != null && trap.takeArrowAt(runnerX, runnerY)) {
            broadcast(Protocol.ARROWS + trap.arrowState());
            hurtRunner(Protocol.ARROW, "화살에 맞음");
            return;
        }

        // 출구 도착
        if (tile == MazeMap.EXIT) {
            leaveGimmick();
            playing = false;
            server.AppendText("러너가 출구에 도착했습니다!");
            broadcast(Protocol.CLEAR);
        }
    }

    // 열쇠 · 기계: 러너가 그 칸 위에서 Ctrl을 눌렀을 때 (서버가 다시 확인)
    public synchronized void handleUse(UserService requester) {
        if (!playing || map == null || !getRole(requester).equals(Protocol.RUNNER)) {
            return;
        }
        String here = roomX + "," + roomY;
        int[] heart = heartsDropped.get(here);
        if (heart != null && !heartsTaken.contains(here) && heart[0] == runnerX && heart[1] == runnerY) {
            if (hp < Protocol.MAX_HP) {
                heartsTaken.add(here);
                hp++;
                server.AppendText("러너가 하트를 주움. 체력: " + hp);
                broadcast(Protocol.HEART + "TAKEN");
                broadcast(Protocol.HP + hp);
            }
            return;
        }
        char tile = map.getTile(runnerX, runnerY);
        if (tile == MazeMap.KEY && keysTaken.add(here)) {
            server.AppendText("러너가 방 (" + here + ")의 열쇠를 얻음");
            broadcast(Protocol.KEY + "1:1");
        } else if (tile == MazeMap.MACHINE && keysTaken.contains(here) && gatesOpen.add(here)) {
            server.AppendText("러너가 기계를 작동: 방 (" + here + ")의 문이 열림");
            // trap_stop_on_open=1 인 방: 기계를 켜면 함정(화살)도 멈춘다. 다시 들어와도 멈춘 상태
            if (map.getIntProp("trap_stop_on_open", 0) == 1) {
                solvedRooms.add(here);
                if (trap != null) {
                    trap.stop();
                }
                broadcast(Protocol.ARROWS);
                server.AppendText("방 (" + here + ")의 함정이 멈춤");
            }
            broadcast(Protocol.GATE + "1:1");
            dropHeart();
        }
    }

    // 기믹 방을 풀었을 때: 작동시킨 기계(러너가 서 있는 칸) 앞 바닥 칸에 회복 하트를 떨어뜨린다
    // 아래 · 오른쪽 · 왼쪽 · 위 순서로 처음 만나는 바닥(.) 칸. 방 파일에 heart=x,y 가 있으면 그 칸
    private void dropHeart() {
        String here = roomX + "," + roomY;
        if (map.getProp("gimmick", "").isEmpty() || heartsDropped.containsKey(here)) {
            return;
        }
        int[] cell = null;
        String fixed = map.getProp("heart", "");
        if (fixed.contains(",")) {
            try {
                cell = new int[] { Integer.parseInt(fixed.split(",")[0].trim()),
                        Integer.parseInt(fixed.split(",")[1].trim()) };
            } catch (NumberFormatException e) {
                cell = null;
            }
        }
        int[][] around = { { 0, 1 }, { 1, 0 }, { -1, 0 }, { 0, -1 } };
        for (int i = 0; cell == null && i < around.length; i++) {
            int x = runnerX + around[i][0];
            int y = runnerY + around[i][1];
            if (map.getTile(x, y) == MazeMap.FLOOR) {
                cell = new int[] { x, y };
            }
        }
        if (cell == null) {
            return;
        }
        heartsDropped.put(here, cell);
        server.AppendText("방 (" + here + ")에 회복 하트가 떨어짐: " + cell[0] + "," + cell[1]);
        broadcast(Protocol.HEART + cell[0] + ":" + cell[1]);
    }

    // 방에 들어올 때: 그 방의 열쇠 · 문 상태를 알려 준다 (ROOM 뒤, POS 앞)
    private void sendRoomObjects() {
        String here = roomX + "," + roomY;
        boolean hasKey = false;
        boolean hasGate = false;
        for (int y = 0; y < map.getHeight(); y++) {
            for (int x = 0; x < map.getWidth(); x++) {
                char t = map.getTile(x, y);
                hasKey |= (t == MazeMap.KEY);
                hasGate |= (t == MazeMap.GATE);
            }
        }
        if (hasKey) {
            broadcast(Protocol.KEY + (keysTaken.contains(here) ? "1" : "0") + ":0");
        }
        if (hasGate) {
            broadcast(Protocol.GATE + (gatesOpen.contains(here) ? "1" : "0") + ":0");
        }
        int[] heart = heartsDropped.get(here);
        if (heart != null && !heartsTaken.contains(here)) {
            broadcast(Protocol.HEART + heart[0] + ":" + heart[1]);
        }
    }

    // 불 켜기: 러너가 스위치 발판 위에서 Ctrl을 눌렀을 때
    // 서버가 다시 확인한다 (러너인지, 지금 칸이 정말 스위치 발판인지)
    public synchronized void handleLightOn(UserService requester) {
        if (!playing || map == null || !getRole(requester).equals(Protocol.RUNNER)) {
            return;
        }
        if (map.getTile(runnerX, runnerY) != MazeMap.SWITCH) {
            return;
        }
        if (litRooms.add(roomX + "," + roomY)) {
            server.AppendText("방 (" + roomX + "," + roomY + ")에 불이 켜짐");
            broadcast(Protocol.LIT + "1");
        }
    }

    // 방 가장자리에서 맵 밖으로 나가려 할 때, 그 방향의 이웃 방으로 옮긴다
    // (nx, ny) : 지금 방 기준으로 나가려는 칸 (맵 밖 좌표)
    // 옮겼으면 true, 이웃 방이 없거나 도착 칸이 막혀 있으면 false
    private boolean enterNeighborRoom(String dir, int nx, int ny) {
        int nextRoomX = roomX;
        int nextRoomY = roomY;
        switch (dir) {
            case Protocol.UP:    nextRoomY--; break;
            case Protocol.DOWN:  nextRoomY++; break;
            case Protocol.LEFT:  nextRoomX--; break;
            case Protocol.RIGHT: nextRoomX++; break;
            default: return false;
        }
        MazeMap next = world.getRoom(nextRoomX, nextRoomY);
        if (next == null) {
            return false;   // 벽이거나 아직 만들지 않은 방
        }

        // 도착 칸: 이웃 방의 반대편 가장자리에 있는 통로 칸
        // 두 방의 크기가 달라 통로 위치가 다를 수 있으므로 좌표가 아니라 '몇 번째 통로 칸인지'로 맞춘다
        // 예) 세로 방(8x14) 오른쪽 6 · 7번 줄 통로 → 가로 방(14x8) 왼쪽 3 · 4번 줄 통로
        //     나간 칸이 첫 번째 통로 칸이면 도착도 첫 번째, 두 번째면 두 번째
        String opposite = oppositeOf(dir);
        List<int[]> from = edgeCells(map, dir);
        List<int[]> to = edgeCells(next, opposite);
        if (to.isEmpty()) {
            return false;   // 이웃 방의 그쪽 가장자리에 통로가 없음
        }
        int index = 0;
        for (int i = 0; i < from.size(); i++) {
            if (from.get(i)[0] == runnerX && from.get(i)[1] == runnerY) {
                index = i;
            }
        }
        int[] arrive = to.get(Math.min(index, to.size() - 1));
        // 이웃 방 쪽 입구가 아직 안 열린 문이면 들어갈 수 없다 (반대편에서도 막힘)
        // 단 gate_oneway=1 인 방은 들어올 수는 있고, 들어오면 문을 열 때까지 못 나간다
        if (next.getTile(arrive[0], arrive[1]) == MazeMap.GATE
                && !gatesOpen.contains(nextRoomX + "," + nextRoomY)
                && next.getIntProp("gate_oneway", 0) == 0) {
            return false;
        }
        int ax = arrive[0];
        int ay = arrive[1];

        // 지금 방의 기믹에게 "러너가 나간다"를 알림 (타이머 멈추기 등). 방을 바꾸기 직전에
        leaveGimmick();

        // 지금 방의 탐색 기록은 exploredByRoom에 남아 있으므로 그대로 두고 방을 바꾼다
        roomX = nextRoomX;
        roomY = nextRoomY;
        map = next;
        runnerX = ax;
        runnerY = ay;
        runnerDir = dir;
        explored = exploredFor(roomX, roomY);
        server.AppendText("러너가 방 (" + roomX + "," + roomY + ")로 이동: " + map.getName());

        // ROOM → 이 방에서 바뀐 칸(TILE) → (관찰자에게) 이미 밝혀 둔 칸 → 새로 밝혀진 칸 → POS
        broadcast(Protocol.ROOM + roomX + ":" + roomY);
        // 불을 켜 둔 방이면 바로 밝게
        if (litRooms.contains(roomX + "," + roomY)) {
            broadcast(Protocol.LIT + "0");
        }
        sendRoomObjects();
        // 함정 방이면 처음부터 다시 (방을 나가면 함정은 멈추고 화살도 사라진다)
        startTrap();
        resendTiles();
        resendExplored();
        revealAround(runnerX, runnerY);
        broadcast(Protocol.POS + runnerX + ":" + runnerY + ":" + runnerDir);
        // 방 화면이 다 바뀐 뒤에 기믹 시작 (기믹 메시지가 이전 방 화면에 가지 않게)
        enterGimmick();
        return true;
    }

    // 테스트용 시작 방 (-Dmaze.start=열,행). 없거나 잘못되었으면 null
    private int[] testStartRoom() {
        String v = System.getProperty("maze.start");
        if (v == null) {
            return null;
        }
        try {
            String[] p = v.split(",");
            int rx = Integer.parseInt(p[0].trim());
            int ry = Integer.parseInt(p[1].trim());
            return (world.getRoom(rx, ry) != null) ? new int[] { rx, ry } : null;
        } catch (RuntimeException e) {
            return null;
        }
    }

    // 시작 위치(S)가 없는 방에서 시작할 때 설 칸: 왼쪽 · 위 · 오른쪽 · 아래 순서로 첫 통로에서 한 칸 안쪽
    // (잠긴 통로 G보다 열린 통로 P를 먼저 고른다)
    private static int[] entryCell(MazeMap m) {
        if (m.hasStart()) {
            return new int[] { m.getStartX(), m.getStartY() };
        }
        String[] sides = { Protocol.LEFT, Protocol.UP, Protocol.RIGHT, Protocol.DOWN };
        int[][] inward = { { 1, 0 }, { 0, 1 }, { -1, 0 }, { 0, -1 } };
        for (int pass = 0; pass < 2; pass++)
        for (int i = 0; i < sides.length; i++) {
            List<int[]> cells = edgeCells(m, sides[i]);
            if (pass == 0) {
                cells.removeIf(c -> m.getTile(c[0], c[1]) == MazeMap.GATE);
            }
            if (!cells.isEmpty()) {
                int[] c = cells.get(0);
                int ix = c[0] + inward[i][0];
                int iy = c[1] + inward[i][1];
                return m.isWalkable(ix, iy) ? new int[] { ix, iy } : c;
            }
        }
        return new int[] { 1, 1 };
    }

    // ---------------- 기믹 ----------------

    // 지금 방(roomX, roomY)의 기믹을 꺼내 onEnter()를 부른다
    // 처음 들어가는 방이면 맵 파일의 gimmick= 이름으로 새로 만든다
    // resetMaze, enterNeighborRoom (둘 다 synchronized) 안에서만 불린다
    private void enterGimmick() {
        // 들어온 칸을 입구로 기억 (기믹이 없는 방이어도 기억해 둔다)
        entryX = runnerX;
        entryY = runnerY;
        entryDir = runnerDir;

        String name = map.getGimmickName();
        // 화살 · 관찰자 벽 · 파이어볼 방은 ArrowTrap이 따로 처리한다 (startTrap). 여기서는 기믹 객체를 만들지 않음
        if (name != null && ArrowTrap.handles(name)) {
            name = null;
        }
        if (name == null) {
            gimmick = null;     // 기믹이 없는 방
            return;
        }
        String key = roomX + "," + roomY;
        gimmick = gimmicks.get(key);
        if (gimmick == null) {
            gimmick = Gimmick.create(name, this, map);
            if (gimmick == null) {
                server.AppendText("알 수 없는 기믹 이름: " + name + " (" + map.getName() + ")");
                return;
            }
            gimmicks.put(key, gimmick);
        }
        gimmick.onEnter();
        offerAssist();
    }

    // ---- 관찰자 도움 (해킹) ----

    // ASSIST_READY를 보낸 기믹 (도움을 기다리는 중. 없으면 null)
    // 관찰자의 ASSIST는 이 기믹이 지금 방 기믹일 때만 받는다
    private Gimmick assistOffered;

    // 지금 방 기믹이 도움을 받을 수 있으면 관찰자 핸드폰을 빛나게 한다 (ASSIST_READY:HACK)
    // B 기믹이고, 아직 안 풀었고, 아직 안 썼을 때만
    private void offerAssist() {
        if (gimmick == null || !gimmick.canAssist() || gimmick.isCleared() || gimmick.isAssistUsed()) {
            return;
        }
        assistOffered = gimmick;
        UserService observer = getObserver();
        if (observer != null) {
            observer.WriteOne(Protocol.ASSIST_READY + Protocol.HACK);
        }
    }

    // 도움 기다리기 끝 (방을 나감 · 게임 오버 · 기믹을 풂 · 도움을 씀) → 관찰자 핸드폰 불 끄기
    private void endAssist() {
        if (assistOffered == null) {
            return;
        }
        assistOffered = null;
        UserService observer = getObserver();
        if (observer != null) {
            observer.WriteOne(Protocol.ASSIST_END);
        }
    }

    // 관찰자가 보낸 해킹 결과 (ASSIST:OK / ASSIST:FAIL)
    // 성공이든 실패든 이 기믹의 도움은 끝 (기믹당 1번). 성공이면 기믹이 효과를 적용한다
    public synchronized void handleAssist(UserService requester, String result) {
        if (!playing || map == null) {
            return;
        }
        if (!getRole(requester).equals(Protocol.OBSERVER)) {
            return;     // 러너는 해킹할 수 없다
        }
        // 도움을 기다리는 기믹이 지금 방 기믹이어야 한다 (방을 옮긴 뒤 늦게 온 결과는 무시)
        if (gimmick == null || gimmick != assistOffered || gimmick.isAssistUsed()) {
            return;
        }
        Gimmick target = gimmick;
        target.setAssistUsed();
        endAssist();
        boolean ok = result.equals(Protocol.ASSIST_OK);
        server.AppendText("관찰자 해킹 " + (ok ? "성공" : "실패") + ": " + map.getName());
        if (ok) {
            target.onAssist();
        }
    }

    // 러너가 지금 방의 기믹을 떠남: 방을 나갈 때 · 게임 오버 · 출구 도착 · 상대 퇴장
    // 기믹의 onLeave()를 부른 뒤 "지금 방 기믹"을 비운다
    // → 비운 뒤에는 isActive()가 false라서, 늦게 도착한 타이머가 sendClue · clear · fail을 불러도 무시된다
    // synchronized 메서드 안에서만 불린다
    private void leaveGimmick() {
        endAssist();    // 방을 나가면 해킹도 끝 (관찰자 핸드폰 불 끄기 · 열려 있던 해킹 창 닫기)
        if (gimmick == null) {
            return;
        }
        Gimmick leaving = gimmick;
        gimmick = null;
        stopGimmickParts(leaving);      // 기믹마다 onLeave에 적지 않아도 타이머 · 미니게임 창은 멈춘다
        leaving.onLeave();
    }

    // 러너의 조사(INSPECT) 처리: 지금 방의 기믹에게 러너 위치 · 방향을 넘긴다
    // synchronized : 이동(handleMove)과 같은 락 → 조사하는 순간의 위치가 이동 도중에 바뀌지 않는다
    public synchronized void handleInspect(UserService requester) {
        if (!playing || map == null) {
            return;     // 게임 오버 · 탈출 · 상대 퇴장 중에는 무시
        }
        // 러너만 조사할 수 있다
        if (!getRole(requester).equals(Protocol.RUNNER)) {
            return;
        }
        if (gimmick == null) {
            return;     // 기믹이 없는 방
        }
        gimmick.onInspect(runnerX, runnerY, runnerDir);
    }

    // 러너가 입력한 답(ANSWER) 처리: 지금 방의 기믹에게 넘긴다
    public synchronized void handleAnswer(UserService requester, String text) {
        if (!playing || map == null) {
            return;
        }
        if (!getRole(requester).equals(Protocol.RUNNER)) {
            return;     // 관찰자가 답을 대신 넣을 수는 없다
        }
        if (gimmick == null) {
            return;
        }
        // 채팅처럼 정리: 앞뒤 공백 제거, 빈 답은 무시, 너무 길면 자름
        // strip()은 trim()과 달리 한글 입력기의 전각 공백(U+3000)도 지운다
        text = text.strip();
        if (text.isEmpty()) {
            return;
        }
        if (text.length() > Protocol.MAX_ANSWER_LENGTH) {
            text = text.substring(0, Protocol.MAX_ANSWER_LENGTH);
        }
        gimmick.onAnswer(text);
    }

    // 관찰자가 기믹에 직접 입력(OBS) (부품 ⑥): 지금 방의 기믹에게 넘긴다. 러너는 보낼 수 없다
    public synchronized void handleObserver(UserService requester, String text) {
        if (!playing || map == null) {
            return;
        }
        if (!getRole(requester).equals(Protocol.OBSERVER)) {
            return;
        }
        if (gimmick == null) {
            return;
        }
        text = text.strip();
        if (text.isEmpty()) {
            return;
        }
        if (text.length() > Protocol.MAX_OBS_LENGTH) {
            text = text.substring(0, Protocol.MAX_OBS_LENGTH);
        }
        gimmick.onObserver(text);
    }

    // ---- 기믹이 부르는 메서드 (같은 패키지에서만, Gimmick의 sendClue · clear · fail을 통해) ----
    // from : 부른 기믹. 러너가 지금 있는 방의 기믹일 때만 처리한다
    //   → 나중에 타이머(라운드 · 제한 시간)를 쓰는 기믹이, 러너가 방을 나간 뒤나
    //     게임 오버 뒤에 늦게 불러도 엉뚱한 방 · 엉뚱한 판에 알림이 가지 않게
    // 타이머 스레드에서 불려도 안전하도록 synchronized (같은 스레드면 다시 잡아도 된다)

    // 지금 방의 기믹이고 게임 중인지
    private boolean isActive(Gimmick from) {
        return playing && from != null && from == gimmick;
    }

    // 러너에게만 단서 보내기 (관찰자에게 가면 안 되는 내용)
    synchronized void sendClue(Gimmick from, String name, String text) {
        if (!isActive(from)) {
            return;
        }
        UserService runner = getRunner();
        if (runner != null) {
            // 이름의 ':'는 받는 쪽이 이름 · 내용을 나누는 기준이라 바꿔 둔다 (내용의 ':'는 그대로 됨)
            runner.WriteOne(Protocol.CLUE + name.replace(':', ' ') + ":" + text);
        }
    }

    // 기믹 전용 메시지 보내기 (예: PREVIEW). 공통 메시지로 안 되는 것만 쓴다
    synchronized void sendToRunner(Gimmick from, String msg) {
        if (!isActive(from)) {
            return;
        }
        UserService runner = getRunner();
        if (runner != null) {
            runner.WriteOne(msg);
        }
    }

    // 기믹 전용 메시지를 관찰자에게만 (예: 11번 WANTED — 러너가 받으면 안 되는 정답 그림)
    synchronized void sendToObserver(Gimmick from, String msg) {
        if (!isActive(from)) {
            return;
        }
        UserService observer = getObserver();
        if (observer != null) {
            observer.WriteOne(msg);
        }
    }

    synchronized void broadcastFrom(Gimmick from, String msg) {
        if (!isActive(from)) {
            return;
        }
        broadcast(msg);
    }

    // 지금 방의 기믹을 풀었음 (한 번만 알림)
    synchronized void clearGimmick(Gimmick from) {
        if (!isActive(from) || from.isCleared()) {
            return;
        }
        from.setCleared();
        stopGimmickParts(from);         // 풀었으면 제한 시간 · 미니게임 창도 끝
        server.AppendText("기믹 성공: " + map.getName());
        broadcast(Protocol.GIMMICK_CLEAR);
        endAssist();    // 이미 풀었으니 도움도 필요 없음
    }

    // 지금 방의 기믹에 실패함 (이미 푼 기믹은 실패하지 않음)
    // 규칙: 어느 기믹이든 실패하면 목숨 -1, 살아 있으면 같은 방에서 다시 도전
    // 보내는 순서: GIMMICK_FAIL → HP → (체력 0이면 GAME_OVER / 아니면 기믹 reset()이 보내는 것)
    synchronized void failGimmick(Gimmick from) {
        if (!isActive(from) || from.isCleared()) {
            return;
        }
        server.AppendText("기믹 실패: " + map.getName());
        broadcast(Protocol.GIMMICK_FAIL);
        stopGimmickParts(from);         // 실패하면 타이머 · 창도 멈춤 → 재도전 때 다시 쓰려면 reset()에서 startTimer · openMiniGame
        // 게임 오버가 됐으면 여기서 끝 (reset을 부르면 게임 오버 화면 중에 기믹 메시지가 나간다)
        if (!damage("기믹 실패")) {
            return;
        }
        // 다시 도전할 수 있게 기믹을 처음 상태로 (정답 새로 뽑기, 러너를 입구로 등은 기믹마다)
        from.reset();
    }

    // 지금 방의 칸 하나를 바꾸고 두 플레이어에게 알림 (문 열기, 가시 솟기 등)
    // 바닥 계열 글자(. D X E 등)끼리만 바꾼다 (벽 · 통로는 러너 배경 그림이 안 바뀜, MazeMap 주석 참고)
    synchronized void changeTile(Gimmick from, int x, int y, char c) {
        if (!isActive(from)) {
            return;
        }
        if (x < 0 || y < 0 || x >= map.getWidth() || y >= map.getHeight()) {
            return;
        }
        char now = map.getTile(x, y);
        if (now == c) {
            return;     // 이미 그 글자면 보낼 필요 없음
        }
        // 벽 · 통로는 러너 배경 그림이 안 바뀌므로 바꾸지 않는다 (판정과 그림이 어긋남)
        // ':'는 메시지를 나누는 글자라 칸 글자로 쓸 수 없다
        // → 기믹을 잘못 짰을 때 조용히 어긋나지 않고 서버 창에서 바로 알 수 있게 거부 + 기록
        if (now == MazeMap.WALL || now == MazeMap.PASSAGE
                || c == MazeMap.WALL || c == MazeMap.PASSAGE || c == ':') {
            server.AppendText("칸 바꾸기 거부 (" + x + "," + y + ") '" + now + "' → '" + c
                    + "': 벽 · 통로는 바꿀 수 없음 (" + map.getName() + ")");
            return;
        }
        map.setTile(x, y, c);
        broadcast(Protocol.TILE + x + ":" + y + ":" + c);
    }

    // 다시 들어온 방: 클라이언트도 바뀐 칸을 들고 있지만, 늦게 접속하거나 어긋났을 때를 위해
    // 원래와 다른 칸을 모두 다시 보낸다 (같은 글자를 또 받아도 결과는 같다)
    private void resendTiles() {
        for (int y = 0; y < map.getHeight(); y++) {
            for (int x = 0; x < map.getWidth(); x++) {
                char now = map.getTile(x, y);
                if (now != map.getOriginalTile(x, y)) {
                    broadcast(Protocol.TILE + x + ":" + y + ":" + now);
                }
            }
        }
    }

    // 러너를 이 방에 들어온 칸(입구)으로 돌려보냄 (가시방처럼 처음부터 다시 하는 기믹용)
    synchronized void returnToEntrance(Gimmick from) {
        if (!isActive(from)) {
            return;
        }
        runnerX = entryX;
        runnerY = entryY;
        runnerDir = entryDir;
        // 한 칸보다 멀리 옮기므로 러너 화면은 걷지 않고 바로 옮겨 놓는다 (RunnerMapView.setRunner)
        revealAround(runnerX, runnerY);
        broadcast(Protocol.POS + runnerX + ":" + runnerY + ":" + runnerDir);
    }

    // ---- 기믹 타이머 (부품 ②) ----

    // 기믹이 부탁한 일(job)을 delay ms 뒤에 한다. period > 0이면 그 뒤로 period ms마다 되풀이
    // 실행할 때 GameRoom 락을 잡고(메시지 처리 스레드와 동시에 기믹을 건드리지 않게),
    // 그 기믹이 아직 "지금 방 기믹"이고 게임 중일 때만 한다 (isActive)
    // → 방을 나간 뒤 · 게임 오버 뒤에 늦게 도착한 타이머는 아무것도 하지 않는다
    TimerTask scheduleFor(Gimmick from, Runnable job, long delay, long period) {
        TimerTask task = new TimerTask() {
            @Override
            public void run() {
                synchronized (GameRoom.this) {
                    if (!isActive(from)) {
                        return;
                    }
                    // java.util.Timer는 실행 중에 예외가 나면 Timer 스레드가 죽어서
                    // 그 뒤로 모든 기믹 타이머가 안 된다 (예약하면 IllegalStateException)
                    // → 기믹 하나의 버그가 다른 기믹까지 망가뜨리지 않게, 여기서 잡고 서버 창에만 남긴다
                    try {
                        job.run();
                    } catch (RuntimeException e) {
                        server.AppendText("기믹 타이머 오류 (" + map.getName() + "): " + e);
                        e.printStackTrace();
                    }
                }
            }
        };
        if (period > 0) {
            gimmickTimer.schedule(task, delay, period);
        } else {
            gimmickTimer.schedule(task, delay);
        }
        return task;
    }

    // 기믹의 타이머 · 예약 · 미니게임 창을 모두 멈춤
    // 제한 시간이 돌고 있었으면 두 화면의 표시를 지우고(TIMER:0), 미니게임 창이 열려 있었으면 러너 창을 닫는다
    // (기믹이 직접 stopTimer · closeMiniGame을 부르면 "지금 방 기믹"이 아닐 때 메시지가 무시되므로 GameRoom이 보낸다)
    private void stopGimmickParts(Gimmick g) {
        if (g.cancelTimers()) {
            broadcast(Protocol.TIMER + 0);
        }
        if (g.endMiniGame()) {
            UserService runner = getRunner();
            if (runner != null) {
                runner.WriteOne(Protocol.MINIGAME_CLOSE);
            }
        }
    }

    // 기믹이 서버 창에 기록을 남길 때 사용
    void log(String msg) {
        server.AppendText(msg);
    }

    // 러너가 지금 서 있는 칸 (기믹이 "발밑"을 판정할 때. 서버가 아는 위치가 기준)
    int getRunnerX() {
        return runnerX;
    }

    int getRunnerY() {
        return runnerY;
    }

    // 방 가장자리(side 쪽)의 걸을 수 있는 칸 목록. 위 · 아래는 왼쪽부터, 왼쪽 · 오른쪽은 위부터
    private static List<int[]> edgeCells(MazeMap m, String side) {
        List<int[]> cells = new ArrayList<>();
        int w = m.getWidth();
        int h = m.getHeight();
        if (side.equals(Protocol.UP) || side.equals(Protocol.DOWN)) {
            int y = side.equals(Protocol.UP) ? 0 : h - 1;
            for (int x = 0; x < w; x++) {
                if (m.isWalkable(x, y)) {
                    cells.add(new int[] { x, y });
                }
            }
        } else {
            int x = side.equals(Protocol.LEFT) ? 0 : w - 1;
            for (int y = 0; y < h; y++) {
                if (m.isWalkable(x, y)) {
                    cells.add(new int[] { x, y });
                }
            }
        }
        return cells;
    }

    private static String oppositeOf(String dir) {
        switch (dir) {
            case Protocol.UP:    return Protocol.DOWN;
            case Protocol.DOWN:  return Protocol.UP;
            case Protocol.LEFT:  return Protocol.RIGHT;
            default:             return Protocol.LEFT;
        }
    }

    // 방의 탐색 기록 (처음 들어가는 방이면 새로 만든다)
    private boolean[][] exploredFor(int rx, int ry) {
        String key = rx + "," + ry;
        boolean[][] e = exploredByRoom.get(key);
        if (e == null) {
            MazeMap room = world.getRoom(rx, ry);
            e = new boolean[room.getHeight()][room.getWidth()];
            exploredByRoom.put(key, e);
        }
        return e;
    }

    // 다시 들어온 방: 관찰자 지도는 방을 바꿀 때 지워지므로, 밝혀 둔 칸을 다시 보낸다
    private void resendExplored() {
        UserService observer = getObserver();
        if (observer == null) {
            return;
        }
        for (int y = 0; y < explored.length; y++) {
            for (int x = 0; x < explored[y].length; x++) {
                if (explored[y][x]) {
                    observer.WriteOne(Protocol.EXPLORED + x + ":" + y);
                }
            }
        }
    }

    // 체력 -1 (장애물 · 기믹 실패가 함께 쓴다)
    // 체력을 알리고, 0이 되면 게임 오버. 아직 살아 있으면 true
    // synchronized 메서드(handleMove, failGimmick) 안에서만 불린다
    private boolean damage(String reason) {
        hp--;
        broadcast(Protocol.HP + hp);
        server.AppendText("러너 체력 -1 (" + reason + "). 남은 체력: " + hp);
        if (hp <= 0) {
            gameOver();
            return false;
        }
        return true;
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
        leaveGimmick();     // 기믹 타이머 등 멈춤
        playing = false;    // 남은 러너가 보내는 MOVE는 이제 무시됨
        server.AppendText(leaver.getPlayerName() + " 연결 종료 → 게임을 멈춥니다.");

        UserService other = (leaver == player1) ? player2 : player1;
        if (other != null) {
            other.WriteOne(Protocol.OPPONENT_DISCONNECTED);
        }
    }

    // ---------------- 화살 함정 ----------------

    // 지금 방에 함정이 있으면 새로 시작하고 처음 상태를 보낸다 (ROOM 뒤, POS 앞에서 부름)
    private void startTrap() {
        trap = ArrowTrap.createFor(map, System.currentTimeMillis());
        if (trap != null) {
            boolean[] changed = new boolean[3];
            trap.tick(System.currentTimeMillis(), runnerX, runnerY, 0, 0, changed);
            broadcast(Protocol.SHIELDS + trap.shieldState());
            broadcast(Protocol.ARROWS + trap.arrowState());
            if (trap.hasGuard()) {
                broadcast(Protocol.GUARD + trap.guardState());
            }
            if (solvedRooms.contains(roomX + "," + roomY)) {
                trap.stop();    // 이미 푼 방: 파이어볼 없음
                broadcast(Protocol.ARROWS);
            }
            if (trap.hasToggles()) {
                broadcast(Protocol.TOGGLES + trap.toggleState());
            }
            server.AppendText("함정 방 시작: 방 (" + roomX + "," + roomY + ")");
        }
    }

    // trapTimer가 30ms마다 부름 (synchronized (GameRoom.this) 안)
    private void tickTrap() {
        if (trap == null || !playing) {
            return;
        }
        boolean[] changed = new boolean[3];
        long now = System.currentTimeMillis();
        // 0.4초 안에 좌우로 걸었으면 그 방향을 함정에 알려 준다 (앞질러 쏘기)
        int walkDx = 0;
        int walkDy = 0;
        if (now - lastWalkTime < 400) {
            walkDx = runnerDir.equals(Protocol.RIGHT) ? 1 : runnerDir.equals(Protocol.LEFT) ? -1 : 0;
            walkDy = runnerDir.equals(Protocol.DOWN) ? 1 : runnerDir.equals(Protocol.UP) ? -1 : 0;
        }
        trap.tick(now, runnerX, runnerY, walkDx, walkDy, changed);
        if (changed[0]) {
            broadcast(Protocol.SHIELDS + trap.shieldState());
        }
        if (changed[1]) {
            broadcast(Protocol.ARROWS + trap.arrowState());
        }
        if (changed[2]) {
            hurtRunner(Protocol.ARROW, "화살에 맞음");
        }
    }

    // 관찰자가 기계 화면에서 칸을 클릭함: 벽을 세우거나 지운다 (규칙은 ArrowTrap.toggleGuard)
    public synchronized void handleGuardClick(UserService requester, int x, int y) {
        if (!playing || trap == null || !trap.hasGuard()
                || !getRole(requester).equals(Protocol.OBSERVER)) {
            return;
        }
        long now = System.currentTimeMillis();
        if (now - lastGuardClick < GUARD_COOLDOWN_MS) {
            return;
        }
        if (trap.toggleGuard(x, y, runnerX, runnerY)) {
            lastGuardClick = now;
            broadcast(Protocol.GUARD + trap.guardState());
        }
    }

    // 관찰자가 왼쪽 Ctrl: 파이어볼 방의 기계 블록(H · J)을 모두 반대로
    public synchronized void handleToggle(UserService requester) {
        if (!playing || trap == null || !trap.hasToggles() || trap.isStopped()
                || !getRole(requester).equals(Protocol.OBSERVER)) {
            return;
        }
        long now = System.currentTimeMillis();
        if (now - lastToggle < TOGGLE_COOLDOWN_MS) {
            return;
        }
        lastToggle = now;
        trap.flipToggles();
        broadcast(Protocol.TOGGLES + trap.toggleState());
    }

    // 러너가 번호 기계(N) 위에서 번호를 입력함. 맞으면 함정이 멈추고 그 방의 철창이 모두 열린다
    public synchronized void handleCode(UserService requester, String code) {
        if (!playing || map == null || !getRole(requester).equals(Protocol.RUNNER)) {
            return;
        }
        String here = roomX + "," + roomY;
        if (map.getTile(runnerX, runnerY) != MazeMap.CODE_MACHINE || solvedRooms.contains(here)) {
            return;
        }
        String answer = map.getProp("code", "");
        if (!answer.isEmpty() && answer.equals(code)) {
            solvedRooms.add(here);
            gatesOpen.add(here);
            if (trap != null) {
                trap.stop();
            }
            server.AppendText("러너가 번호를 맞힘: 방 (" + here + ")의 함정이 멈추고 철창이 열림");
            broadcast(Protocol.ARROWS);
            if (trap != null && trap.hasToggles()) {
                broadcast(Protocol.TOGGLES + trap.toggleState());   // TOGGLES:X → 블록 모두 내려감
            }
            broadcast(Protocol.CODE_RESULT + "OK");
            broadcast(Protocol.GATE + "1:1");
            dropHeart();
        } else {
            server.AppendText("러너가 번호를 틀림: " + code);
            broadcast(Protocol.CODE_RESULT + "WRONG");
            hurtRunner(Protocol.WRONG, "번호를 틀림");
        }
    }

    // 러너가 다침 (화살). 장애물과 같은 무적 시간을 쓴다
    private void hurtRunner(String what, String log) {
        long now = System.currentTimeMillis();
        if (now - lastHitTime < Protocol.HIT_COOLDOWN_MS) {
            return;
        }
        lastHitTime = now;
        UserService runner = getRunner();
        if (runner != null) {
            runner.WriteOne(Protocol.BUMP + what);
        }
        damage(log);   // 체력 -1, 0이면 게임 오버 (기믹 실패와 같은 처리)
    }

    // 체력 0: 게임 오버를 알리고 잠시 뒤 시작 방에서 다시 (respawn: 러너 위치만 처음으로, 나머지는 그대로)
    private void gameOver() {
        // 죽은 방에 아직 못 푼 기믹이 있으면 기억 → respawn이 그 기믹만 처음 상태로
        retryRoom = (gimmick != null && !gimmick.isCleared()) ? roomX + "," + roomY : null;
        leaveGimmick();     // 기믹 타이머 등 멈춤
        playing = false;
        server.AppendText("게임 오버! 잠시 후 시작 방에서 다시 시작합니다.");
        broadcast(Protocol.GAME_OVER);
        resetTimer.schedule(new TimerTask() {
            @Override
            public void run() {
                synchronized (GameRoom.this) {
                    // 기다리는 3초 사이에 누가 나갔으면 다시 시작하지 않음
                    if (playerLeft) {
                        return;
                    }
                    respawn();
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

    // 러너 역할의 플레이어 (없으면 null)
    private UserService getRunner() {
        if (Protocol.RUNNER.equals(player1Role)) {
            return player1;
        }
        if (Protocol.RUNNER.equals(player2Role)) {
            return player2;
        }
        return null;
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

    // 러너 역할의 플레이어 (없으면 null)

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
