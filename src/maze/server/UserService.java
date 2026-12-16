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
        // 이미 나간 플레이어에게는 보내지 않음 (오류 로그가 계속 찍히는 것 방지)
        if (clientSocket.isClosed()) {
            return;
        }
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
            server.AppendText(playerName + " 소켓 닫기 오류: " + e.getMessage());
        }
    }

    // 클라이언트 메시지 수신
    public void run() {
        try {
            while (true) {
                // 연결이 끊어지면 readUTF()가 IOException을 던져 반복이 끝난다
                String msg = dis.readUTF();
                try {
                    handleMessage(msg);
                } catch (RuntimeException e) {
                    // 메시지 하나를 처리하다 난 오류 때문에 이 플레이어의 통신 전체가
                    // 멈추지 않도록, 그 메시지만 버리고 다음 메시지를 계속 받는다
                    server.AppendText(playerName + " 메시지 처리 오류: " + msg + " (" + e + ")");
                    e.printStackTrace();
                }
            }
        } catch (IOException e) {
            server.AppendText(playerName + " 연결 종료");
        } finally {
            // 어떤 이유로 반복이 끝나도 항상 게임을 멈추고 상대에게 알린 뒤 소켓 정리
            room.handlePlayerLeft(this);
            closeConnection();
        }
    }

    // 받은 메시지 하나 처리
    private void handleMessage(String msg) {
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
        // 러너 조사 요청 (기믹에게 넘김)
        else if (msg.equals(Protocol.INSPECT)) {
            room.handleInspect(this);
        }
        // 러너가 기믹에 입력한 답 (기믹에게 넘김)
        else if (msg.startsWith(Protocol.ANSWER)) {
            String text = msg.substring(Protocol.ANSWER.length());
            room.handleAnswer(this, text);
        }
        // 관찰자 해킹 결과 (ASSIST:OK / ASSIST:FAIL)
        else if (msg.startsWith(Protocol.ASSIST)) {
            room.handleAssist(this, msg.substring(Protocol.ASSIST.length()).trim());
        }
        // 관찰자 벽 방: 칸 클릭
        else if (msg.startsWith(Protocol.GUARD_CLICK)) {
            String[] xy = msg.substring(Protocol.GUARD_CLICK.length()).split(":");
            if (xy.length == 2) {
                room.handleGuardClick(this, Integer.parseInt(xy[0].trim()), Integer.parseInt(xy[1].trim()));
            }
        }
        // 파이어볼 방: 관찰자 기계 작동 · 번호 입력
        else if (msg.equals(Protocol.TOGGLE)) {
            room.handleToggle(this);
        }
        else if (msg.startsWith(Protocol.CODE)) {
            room.handleCode(this, msg.substring(Protocol.CODE.length()).trim());
        }
        // 관찰자가 기믹에 직접 입력 (카드 짝 맞추기 등)
        else if (msg.startsWith(Protocol.OBS)) {
            room.handleObserver(this, msg.substring(Protocol.OBS.length()));
        }
        // 열쇠 · 기계 · 하트
        else if (msg.equals(Protocol.USE)) {
            room.handleUse(this);
        }
        // 스위치 발판 위에서 불 켜기 요청
        else if (msg.equals(Protocol.LIGHT_ON)) {
            room.handleLightOn(this);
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
            // 모르는 메시지는 버리고 서버 창에만 남긴다
            // (예전에는 상대에게 그대로 전달했는데, 그러면 분기를 하나 빠뜨린 메시지가
            //  관찰자에게 새도 오류가 나지 않아 알아채기 어렵다. 지금 클라이언트가 보내는
            //  CHAT · ROLE_SELECT · MOVE · INSPECT · ANSWER는 모두 위에서 처리한다)
            server.AppendText(playerName + " 알 수 없는 메시지 무시: " + msg);
        }
    }
}
