package maze.server;

import java.io.IOException;
import java.net.ServerSocket;
import java.net.Socket;

import maze.common.Protocol;

// 두 명의 플레이어 접속 대기 스레드
public class AcceptServer extends Thread {

    private Server server;
    private ServerSocket serverSocket;
    private GameRoom room;


    public AcceptServer(Server server, ServerSocket serverSocket,
            GameRoom room) {

        this.server = server;
        this.serverSocket = serverSocket;
        this.room = room;
    }


    public void run() {

        UserService player1 = null;
        UserService player2 = null;

        try {

            // 첫 번째 플레이어 접속
            server.AppendText("Player 1 접속 대기...");

            Socket player1Socket = serverSocket.accept();

            player1 = new UserService(
                    player1Socket, "Player1", server, room);

            server.AppendText("Player 1 접속 완료!");

            // 두 번째 플레이어 접속
            server.AppendText("Player 2 접속 대기...");

            Socket player2Socket = serverSocket.accept();

            player2 = new UserService(
                    player2Socket, "Player2", server, room);

            server.AppendText("Player 2 접속 완료!");

            // 게임 방에 두 플레이어 등록
            room.setPlayers(player1, player2);

            // 두 플레이어의 상대방 지정
            player1.setPeer(player2);
            player2.setPeer(player1);

            // 각 클라이언트에게 자신의 번호 전달
            player1.WriteOne(Protocol.PLAYER + 1);
            player2.WriteOne(Protocol.PLAYER + 2);

            // 최초 역할 상태를 먼저 전달
            room.broadcastRoleState();

            // 두 플레이어의 통신 스레드 실행
            player1.start();
            player2.start();

            server.AppendText("두 플레이어 모두 접속했습니다.");

            // 추가 접속 방지
            serverSocket.close();

        } catch (IOException e) {

            server.AppendText("AcceptServer 오류 발생");
            e.printStackTrace();

            if (player1 != null) {
                player1.closeConnection();
            }

            if (player2 != null) {
                player2.closeConnection();
            }
        }
    }
}
