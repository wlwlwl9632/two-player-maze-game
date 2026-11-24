package maze.client;

import java.awt.EventQueue;

import javax.swing.JOptionPane;

import maze.common.Protocol;

public class ClientMain {
    // 서버 접속 정보
    // 같은 컴퓨터에서 테스트할 때의 기본 주소
    private static final String DEFAULT_IP = "127.0.0.1";
    private static final int SERVER_PORT = Protocol.PORT;
    // 프로그램 시작
    public static void main(String[] args) {
        EventQueue.invokeLater(new Runnable() {
            public void run() {
                start(DEFAULT_IP);
            }
        });
    }

    // 서버 IP를 입력받고 접속 화면 실행
    // 접속에 실패하면 ClientView가 방금 입력한 IP를 넘겨 다시 호출한다
    static void start(String lastIp) {
        String ip = (String) JOptionPane.showInputDialog(
                null,
                "서버 IP를 입력하세요.\n(같은 컴퓨터에서 실행하면 127.0.0.1)",
                "서버 접속",
                JOptionPane.QUESTION_MESSAGE,
                null,
                null,
                lastIp);
        // 취소 또는 창 닫기 → 프로그램 종료
        if (ip == null) {
            return;
        }
        // 앞뒤 공백 제거, 비워 두면 기본 주소
        ip = ip.trim();
        if (ip.isEmpty()) {
            ip = DEFAULT_IP;
        }
        new ClientView(ip, String.valueOf(SERVER_PORT));
    }
}
