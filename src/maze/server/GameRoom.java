package maze.server;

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


    public GameRoom(Server server) {

        this.server = server;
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

            server.AppendText(requester.getPlayerName()
                    + " 역할 선택 거부: " + role);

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
        }
    }


    // 두 플레이어에게 현재 역할 상태 전달
    public synchronized void broadcastRoleState() {

        String msg = Protocol.ROLE_STATE
                + player1Role + ":"
                + player2Role;

        if (player1 != null) {
            player1.WriteOne(msg);
        }

        if (player2 != null) {
            player2.WriteOne(msg);
        }
    }
}
