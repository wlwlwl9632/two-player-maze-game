package maze.server;

import java.awt.EventQueue;
import java.io.IOException;
import java.net.ServerSocket;

import javax.swing.JFrame;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.border.EmptyBorder;

import maze.common.Protocol;

// 서버 화면 및 서버 실행
public class Server extends JFrame {

    private static final long serialVersionUID = 1L;

    private JPanel contentPane;
    private JTextArea textArea;

    private ServerSocket serverSocket;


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

            serverSocket = new ServerSocket(Protocol.PORT);

            AppendText("서버가 실행되었습니다.");
            AppendText("Port Number : " + Protocol.PORT);

            // 두 플레이어의 역할 및 게임 상태 관리
            GameRoom room = new GameRoom(this);

            AcceptServer acceptServer =
                    new AcceptServer(this, serverSocket, room);
            acceptServer.start();

        } catch (IOException e) {

            AppendText("서버 실행 오류");
            e.printStackTrace();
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
}
