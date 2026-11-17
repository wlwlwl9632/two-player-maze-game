package maze.server;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.Socket;
import java.util.Locale;

import maze.common.Protocol;

// 플레이어 한 명의 통신을 담당하는 스레드
public class UserService extends Thread {

    private DataInputStream dis;
    private DataOutputStream dos;

    private Socket clientSocket;

    private UserService peer;  // 상대 플레이어
    private String playerName; // 플레이어 이름

    private Server server;
    private GameRoom room;

    public UserService(Socket clientSocket, String playerName,
            Server server, GameRoom room) throws IOException {
        this.clientSocket = clientSocket;
        this.playerName = playerName;
        this.server = server;
        this.room = room;

        // 입력 스트림 생성
        dis = new DataInputStream(clientSocket.getInputStream());

        // 출력 스트림 생성
        dos = new DataOutputStream(clientSocket.getOutputStream());
    }

    // 플레이어 이름
    public String getPlayerName() {
        return playerName;
    }

    // 상대 플레이어 지정
    public void setPeer(UserService peer) {
        this.peer = peer;
    }

    // 클라이언트에게 메시지 전송
    public synchronized void WriteOne(String msg) {
        try {
            dos.writeUTF(msg);
            dos.flush();
        } catch (IOException e) {
            server.AppendText(playerName + " 메시지 전송 오류");
            closeConnection();
        }
    }

    // 연결 종료 및 소켓 정리
    public synchronized void closeConnection() {
        try {
            if (!clientSocket.isClosed()) {
                clientSocket.close();
            }
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    // 클라이언트 메시지 수신
    public void run() {
        while (true) {
            try {
                String msg = dis.readUTF();

                // 이동 요청은 키를 누르는 동안 계속 들어오므로 서버 화면에 찍지 않음
                if (!msg.startsWith(Protocol.MOVE)) {
                    server.AppendText(playerName + " : " + msg);
                }

                // 러너 이동 요청
                if (msg.startsWith(Protocol.MOVE)) {
                    String dir = msg.substring(Protocol.MOVE.length())
                            .trim()
                            .toUpperCase(Locale.ROOT);
                    room.handleMove(this, dir);
                }
                // 역할 선택 요청인지 확인
                else if (msg.startsWith(Protocol.ROLE_SELECT)) {
                    String role = msg.substring(Protocol.ROLE_SELECT.length())
                            .trim()
                            .toUpperCase(Locale.ROOT);

                    // 서버에서 역할 선택 검사
                    room.handleRoleSelection(this, role);
                } else if (msg.startsWith(Protocol.CHAT)) {
                    // "CHAT:" 뒤의 내용만 꺼내기
                    String text = msg.substring(Protocol.CHAT.length());

                    // 역할을 붙여 두 플레이어에게 전달하는 일은 GameRoom이 담당
                    room.handleChat(this, text);
                } else {
                    // 역할 선택 이외의 메시지는 상대방에게 전달
                    if (peer != null) {
                        peer.WriteOne(msg);
                    }
                }
            } catch (IOException e) {
                server.AppendText(playerName + " 연결 종료");

                // 상대 플레이어에게 연결 종료 알림
                if (peer != null) {
                    peer.WriteOne(Protocol.OPPONENT_DISCONNECTED);
                }
                break;
            }
        }

        // 연결 종료 시 소켓 정리
        closeConnection();
    }
}
