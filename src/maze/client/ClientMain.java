package maze.client;

import java.awt.EventQueue;

import maze.common.Protocol;

public class ClientMain {

    // 서버 접속 정보
    private static final String SERVER_IP = "127.0.0.1";
    private static final int SERVER_PORT = Protocol.PORT;

    // 프로그램 시작
    public static void main(String[] args) {

        EventQueue.invokeLater(new Runnable() {

            public void run() {

                // 서버 자동 접속 및 클라이언트 화면 실행
                new ClientView(
                    SERVER_IP,
                    String.valueOf(SERVER_PORT)
                );
            }
        });
    }
}
