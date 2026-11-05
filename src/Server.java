import java.awt.EventQueue;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.Locale;

import javax.swing.JFrame;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.border.EmptyBorder;

public class Server extends JFrame {

    private static final long serialVersionUID = 1L;

    private static final int PORT = 30000;

    private JPanel contentPane;
    private JTextArea textArea;

    private ServerSocket serverSocket;

    // 접속한 플레이어 2명
    private UserService player1;
    private UserService player2;

    // 각 플레이어의 역할
    private String player1Role = "NONE";
    private String player2Role = "NONE";

    // 게임 시작 여부
    private boolean gameStarted = false;


    // 프로그램 시작
    public static void main(String[] args) {

        EventQueue.invokeLater(new Runnable() {
            public void run() {
                try {
                    Server frame = new Server();
                    frame.setVisible(true);

                } catch (Exception e) {
                    e.printStackTrace();
                }
            }
        });
    }


    // 서버 GUI 생성
    public Server() {

        setTitle("Maze Game Server");
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setBounds(100, 100, 338, 300);

        contentPane = new JPanel();
        contentPane.setBorder(new EmptyBorder(5, 5, 5, 5));
        setContentPane(contentPane);
        contentPane.setLayout(null);

        JScrollPane scrollPane = new JScrollPane();
        scrollPane.setBounds(12, 10, 300, 244);
        contentPane.add(scrollPane);

        textArea = new JTextArea();
        textArea.setEditable(false);
        scrollPane.setViewportView(textArea);

        // 서버 자동 실행
        startServer();
    }


    // 서버 자동 실행
    private void startServer() {

        try {

            serverSocket = new ServerSocket(PORT);

            AppendText("서버가 실행되었습니다.");
            AppendText("Port Number : " + PORT);

            AcceptServer acceptServer = new AcceptServer();
            acceptServer.start();

        } catch (IOException e) {

            AppendText("서버 실행 오류");
            e.printStackTrace();
        }
    }


    // 두 명의 플레이어 접속 대기 스레드
    class AcceptServer extends Thread {

        public void run() {

            try {

                // 첫 번째 플레이어 접속
                AppendText("Player 1 접속 대기...");

                Socket player1Socket = serverSocket.accept();

                player1 = new UserService(player1Socket, "Player1");

                AppendText("Player 1 접속 완료!");

                // 두 번째 플레이어 접속
                AppendText("Player 2 접속 대기...");

                Socket player2Socket = serverSocket.accept();

                player2 = new UserService(player2Socket, "Player2");

                AppendText("Player 2 접속 완료!");

                // 두 플레이어의 상대방 지정
                player1.setPeer(player2);
                player2.setPeer(player1);

                // 각 클라이언트에게 자신의 번호 전달
                player1.WriteOne("PLAYER:1");
                player2.WriteOne("PLAYER:2");

                // 최초 역할 상태를 먼저 전달
                broadcastRoleState();

                // 두 플레이어의 통신 스레드 실행
                player1.start();
                player2.start();

                AppendText("두 플레이어 모두 접속했습니다.");

                // 추가 접속 방지
                serverSocket.close();

            } catch (IOException e) {

                AppendText("AcceptServer 오류 발생");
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


    // 서버 화면에 문자열 출력
    public void AppendText(String str) {

        EventQueue.invokeLater(new Runnable() {
            public void run() {

                textArea.append(str + "\n");
                textArea.setCaretPosition(textArea.getText().length());
            }
        });
    }


    // 역할 선택 처리
    // synchronized : 두 플레이어의 동시 선택을 순서대로 처리
    private synchronized void handleRoleSelection(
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

            requester.WriteOne("ROLE_REJECTED:GAME_STARTED");
            return;
        }

        // 올바른 역할인지 검사
        if (!role.equals("RUNNER") && !role.equals("OBSERVER")) {

            requester.WriteOne("ROLE_REJECTED:INVALID_ROLE");
            return;
        }

        // 이미 역할을 선택한 플레이어인지 검사
        if (!myRole.equals("NONE")) {

            requester.WriteOne("ROLE_REJECTED:ALREADY_SELECTED");
            return;
        }

        // 상대방이 이미 선택한 역할인지 검사
        if (role.equals(otherRole)) {

            AppendText(requester.playerName
                    + " 역할 선택 거부: " + role);

            requester.WriteOne("ROLE_REJECTED:" + role);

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

        AppendText(requester.playerName + " 역할 선택: " + role);

        // 두 클라이언트 모두에게 현재 역할 상태 전달
        broadcastRoleState();

        // 두 플레이어 모두 직접 선택했는지 확인
        if (!player1Role.equals("NONE")
                && !player2Role.equals("NONE")) {

            gameStarted = true;

            AppendText("두 플레이어 역할 선택 완료!");
            AppendText("Player1 : " + player1Role);
            AppendText("Player2 : " + player2Role);

            // 두 클라이언트에 게임 시작 전달
            player1.WriteOne("GAME_START");
            player2.WriteOne("GAME_START");
        }
    }


    // 두 플레이어에게 현재 역할 상태 전달
    private synchronized void broadcastRoleState() {

        String msg = "ROLE_STATE:"
                + player1Role + ":"
                + player2Role;

        if (player1 != null) {
            player1.WriteOne(msg);
        }

        if (player2 != null) {
            player2.WriteOne(msg);
        }
    }


    // 플레이어 한 명의 통신을 담당하는 스레드
    class UserService extends Thread {

        private DataInputStream dis;
        private DataOutputStream dos;

        private Socket clientSocket;

        private UserService peer;  // 상대 플레이어
        private String playerName; // 플레이어 이름


        public UserService(Socket clientSocket, String playerName)
                throws IOException {

            this.clientSocket = clientSocket;
            this.playerName = playerName;

            // 입력 스트림 생성
            dis = new DataInputStream(clientSocket.getInputStream());

            // 출력 스트림 생성
            dos = new DataOutputStream(clientSocket.getOutputStream());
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

                AppendText(playerName + " 메시지 전송 오류");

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

                    AppendText(playerName + " : " + msg);

                    // 역할 선택 요청인지 확인
                    if (msg.startsWith("ROLE_SELECT:")) {

                        String role = msg.substring(12)
                                .trim()
                                .toUpperCase(Locale.ROOT);

                        // 서버에서 역할 선택 검사
                        handleRoleSelection(this, role);

                    } else {

                        // 역할 선택 이외의 메시지는 상대방에게 전달
                        if (peer != null) {

                            peer.WriteOne(msg);
                        }
                    }

                } catch (IOException e) {

                    AppendText(playerName + " 연결 종료");

                    // 상대 플레이어에게 연결 종료 알림
                    if (peer != null) {

                        peer.WriteOne("OPPONENT_DISCONNECTED");
                    }

                    break;
                }
            }

            // 연결 종료 시 소켓 정리
            closeConnection();
        }
    }
}