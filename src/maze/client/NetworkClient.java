package maze.client;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.Socket;

// 서버와의 소켓 연결 및 메시지 전송 담당
public class NetworkClient {

    private Socket socket;

    private DataInputStream dis;
    private DataOutputStream dos;

    private volatile boolean connected = false;
    private volatile boolean closing = false;

    private ClientView view;


    public NetworkClient(ClientView view) {

        this.view = view;
    }


    // 서버 연결
    public boolean connect(String ip_addr, String port_no) {

        try {

            // 서버와 소켓 연결
            socket = new Socket(
                    ip_addr,
                    Integer.parseInt(port_no)
            );

            // 입력 스트림
            dis = new DataInputStream(
                    socket.getInputStream()
            );

            // 출력 스트림
            dos = new DataOutputStream(
                    socket.getOutputStream()
            );

            connected = true;

            System.out.println("서버 연결 성공!");


            // 서버 메시지 수신 스레드
            ListenNetwork listener = new ListenNetwork(dis, this, view);

            listener.start();

            return true;

        } catch (NumberFormatException | IOException e) {

            e.printStackTrace();

            return false;
        }
    }


    // 서버로 메시지 전송
    public synchronized void send(String msg) {

        try {

            if (dos != null && connected) {

                dos.writeUTF(msg);
                dos.flush();
            }

        } catch (IOException e) {

            System.out.println("메시지 전송 오류");

            close();
        }
    }


    // 연결 종료 및 자원 정리
    public void close() {

        closing = true;
        connected = false;

        try {

            // Socket을 닫으면 연결된 스트림도 함께 종료됨
            if (socket != null && !socket.isClosed()) {

                socket.close();
            }

        } catch (IOException e) {

            e.printStackTrace();
        }
    }


    public boolean isConnected() {

        return connected;
    }


    public boolean isClosing() {

        return closing;
    }
}
