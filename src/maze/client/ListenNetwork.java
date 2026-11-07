package maze.client;

import java.awt.EventQueue;
import java.io.DataInputStream;
import java.io.IOException;

// 서버 메시지 수신 스레드
public class ListenNetwork extends Thread {

    private DataInputStream dis;
    private NetworkClient network;
    private ClientView view;


    public ListenNetwork(DataInputStream dis, NetworkClient network,
            ClientView view) {

        this.dis = dis;
        this.network = network;
        this.view = view;
    }


    public void run() {

        while (true) {

            try {

                String msg = dis.readUTF();

                // 화면 변경은 Swing 이벤트 스레드에서 처리
                EventQueue.invokeLater(new Runnable() {

                    public void run() {

                        view.handleServerMessage(msg);
                    }
                });

            } catch (IOException e) {

                // 직접 종료한 경우가 아니라면 연결 끊김 알림
                if (!network.isClosing()) {

                    EventQueue.invokeLater(new Runnable() {

                        public void run() {

                            view.onServerDisconnected();
                        }
                    });
                }

                break;
            }
        }
    }
}
