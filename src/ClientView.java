
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.EventQueue;
import java.awt.Image;
import java.awt.KeyboardFocusManager;
import java.awt.KeyEventDispatcher;
import java.awt.event.KeyEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;

import java.net.Socket;
import java.net.URL;

import javax.swing.ImageIcon;
import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JLayeredPane;
import javax.swing.JOptionPane;
import javax.swing.Timer;


public class ClientView extends JFrame {

    private static final long serialVersionUID = 1L;

    // 이미지 크기
    private static final int WIDTH = 767;
    private static final int HEIGHT = 511;

    // 화면 구분
    private static final int TITLE_SCREEN = 0;
    private static final int ROLE_SCREEN = 1;
    private static final int READY_SCREEN = 2;
    private static final int GAME_SCREEN = 3;

    private int currentScreen = TITLE_SCREEN;

    // 이미지 파일 경로
    private static final String LOGIN_IMAGE =
            "/images/Login.png";

    private static final String ROLE_DEFAULT_IMAGE =
            "/images/ChooseRole.png";

    private static final String OBSERVER_IMAGE =
            "/images/ChooseObserver.png";

    private static final String RUNNER_IMAGE =
            "/images/ChooseRunner.png";

    private static final String ALL_CHOSEN_IMAGE =
            "/images/ChooseAll.png";


    // 화면 구성 요소
    private JLayeredPane layeredPane;
    private JLabel backgroundLabel;

    private JButton observerButton;
    private JButton runnerButton;


    // 소켓 통신
    private Socket socket;

    private DataInputStream dis;
    private DataOutputStream dos;

    private volatile boolean connected = false;
    private volatile boolean closing = false;


    // 플레이어 정보
    private int playerNumber = 0;

    // 두 플레이어의 역할
    private String player1Role = "NONE";
    private String player2Role = "NONE";

    // 역할 선택 요청 대기 여부
    private boolean selectionPending = false;

    // 게임 시작 여부
    private boolean gameStarted = false;


    // 아무 키나 입력받기 위한 객체
    private KeyEventDispatcher keyDispatcher;


    // 생성자
    public ClientView(String ip_addr, String port_no) {

        setTitle("Guide And Runner");
        setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);
        setResizable(false);

        // 화면을 겹쳐서 배치하는 패널 생성
        layeredPane = new JLayeredPane();

        layeredPane.setPreferredSize(
                new Dimension(WIDTH, HEIGHT)
        );

        layeredPane.setLayout(null);

        setContentPane(layeredPane);


        // 배경 이미지 표시용 JLabel
        backgroundLabel = new JLabel();

        backgroundLabel.setBounds(
                0, 0, WIDTH, HEIGHT
        );

        layeredPane.add(
                backgroundLabel,
                Integer.valueOf(0)
        );


        // 실제 클릭 가능한 투명 버튼 생성
        createRoleButtons();


        // 최초 로그인 화면
        setBackgroundImage(LOGIN_IMAGE);


        pack();
        setLocationRelativeTo(null);
        setVisible(true);


        // 창을 닫으면 소켓 연결 종료
        addWindowListener(new WindowAdapter() {

            @Override
            public void windowClosing(WindowEvent e) {

                closing = true;
                closeConnection();
            }

            @Override
            public void windowClosed(WindowEvent e) {

                removeKeyDispatcher();
            }
        });


        // 서버 자동 접속
        if (connectToServer(ip_addr, port_no)) {

            installKeyDispatcher();

        } else {

            dispose();
        }
    }


    // 배경 이미지 변경
    private void setBackgroundImage(String fileName) {

        URL imageURL = getClass().getResource(fileName);

        if (imageURL == null) {

            JOptionPane.showMessageDialog(
                    this,
                    "이미지를 찾을 수 없습니다.\n" + fileName
            );

            return;
        }

        ImageIcon icon = new ImageIcon(imageURL);

        // 이미지 크기가 다르면 화면 크기에 맞게 조정
        if (icon.getIconWidth() != WIDTH
                || icon.getIconHeight() != HEIGHT) {

            Image scaledImage = icon.getImage().getScaledInstance(
                    WIDTH,
                    HEIGHT,
                    Image.SCALE_SMOOTH
            );

            icon = new ImageIcon(scaledImage);
        }

        backgroundLabel.setIcon(icon);
    }


    // 역할 선택용 투명 버튼 생성
    private void createRoleButtons() {

        observerButton = new JButton();

        // Observer 이미지 영역
        observerButton.setBounds(122, 260, 253, 147);

        observerButton.addActionListener(e -> {
            requestRole("OBSERVER");
        });


        runnerButton = new JButton();

        // Runner 이미지 영역
        runnerButton.setBounds(398, 260, 250, 147);

        runnerButton.addActionListener(e -> {
            requestRole("RUNNER");
        });


        // 버튼을 투명하게 설정
        setTransparent(observerButton);
        setTransparent(runnerButton);


        // 최초에는 버튼 숨김
        observerButton.setVisible(false);
        runnerButton.setVisible(false);


        // 배경보다 위쪽 레이어에 버튼 배치
        layeredPane.add(
                observerButton,
                Integer.valueOf(100)
        );

        layeredPane.add(
                runnerButton,
                Integer.valueOf(100)
        );
    }


    // 버튼의 배경과 테두리 제거
    private void setTransparent(JButton button) {

        button.setOpaque(false);
        button.setContentAreaFilled(false);
        button.setBorderPainted(false);
        button.setFocusPainted(false);
        button.setFocusable(false);

        button.setCursor(
                new Cursor(Cursor.HAND_CURSOR)
        );
    }


    // 버튼 커서 변경
    private void updateButtonCursor() {

        observerButton.setCursor(
                new Cursor(
                    observerButton.isEnabled()
                    ? Cursor.HAND_CURSOR
                    : Cursor.DEFAULT_CURSOR
                )
        );

        runnerButton.setCursor(
                new Cursor(
                    runnerButton.isEnabled()
                    ? Cursor.HAND_CURSOR
                    : Cursor.DEFAULT_CURSOR
                )
        );
    }


    // 아무 키나 입력받기
    private void installKeyDispatcher() {

        keyDispatcher = new KeyEventDispatcher() {

            @Override
            public boolean dispatchKeyEvent(KeyEvent e) {

                // 타이틀 화면에서 키를 누른 경우
                if (currentScreen == TITLE_SCREEN
                        && e.getID() == KeyEvent.KEY_PRESSED
                        && ClientView.this.isActive()) {

                    showRoleSelectionScreen();

                    return true;
                }

                return false;
            }
        };


        KeyboardFocusManager
                .getCurrentKeyboardFocusManager()
                .addKeyEventDispatcher(keyDispatcher);
    }


    // 키 입력 감지 해제
    private void removeKeyDispatcher() {

        if (keyDispatcher != null) {

            KeyboardFocusManager
                    .getCurrentKeyboardFocusManager()
                    .removeKeyEventDispatcher(keyDispatcher);
        }
    }


    // 역할 선택 화면 표시
    private void showRoleSelectionScreen() {

        currentScreen = ROLE_SCREEN;

        observerButton.setVisible(true);
        runnerButton.setVisible(true);

        // 기본 역할 선택 이미지
        setBackgroundImage(ROLE_DEFAULT_IMAGE);

        // 서버에서 받은 역할 상태 반영
        updateRoleScreen();
    }


    // 서버 연결
    private boolean connectToServer(
            String ip_addr, String port_no) {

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
            ListenNetwork listener = new ListenNetwork();

            listener.start();

            return true;

        } catch (NumberFormatException | IOException e) {

            JOptionPane.showMessageDialog(
                    this,
                    "서버에 연결할 수 없습니다.\n서버가 실행 중인지 확인하세요."
            );

            e.printStackTrace();

            return false;
        }
    }


    // 서버 메시지 수신 스레드
    class ListenNetwork extends Thread {

        public void run() {

            while (true) {

                try {

                    String msg = dis.readUTF();

                    // 화면 변경은 Swing 이벤트 스레드에서 처리
                    EventQueue.invokeLater(new Runnable() {

                        public void run() {

                            handleServerMessage(msg);
                        }
                    });

                } catch (IOException e) {

                    if (!closing) {

                        EventQueue.invokeLater(new Runnable() {

                            public void run() {

                                JOptionPane.showMessageDialog(
                                        ClientView.this,
                                        "서버 연결이 종료되었습니다."
                                );

                                closeConnection();
                            }
                        });
                    }

                    break;
                }
            }
        }
    }


    // 서버에서 받은 메시지 처리
    private void handleServerMessage(String msg) {

        // 플레이어 번호 수신
        if (msg.startsWith("PLAYER:")) {

            playerNumber = Integer.parseInt(
                    msg.substring(7)
            );

            System.out.println(
                    "내 번호: Player" + playerNumber
            );
        }


        // 두 플레이어의 역할 상태 수신
        else if (msg.startsWith("ROLE_STATE:")) {

            String[] data = msg.split(":");

            if (data.length == 3) {

                // 서버가 알려준 실제 역할 저장
                player1Role = data[1];
                player2Role = data[2];

                // 내가 역할을 선택했다면 요청 대기 해제
                if (!getMyRole().equals("NONE")) {

                    selectionPending = false;
                }

                System.out.println(
                        "Player1: " + player1Role
                );

                System.out.println(
                        "Player2: " + player2Role
                );

                // 양쪽 화면 갱신
                updateRoleScreen();
            }
        }


        // 역할 선택 거부
        else if (msg.startsWith("ROLE_REJECTED:")) {

            selectionPending = false;

            System.out.println(
                    "역할 선택 거부: " + msg
            );

            // 최신 서버 상태에 맞춰 화면 갱신
            updateRoleScreen();
        }


        // 게임 시작
        else if (msg.equals("GAME_START")) {

            startGame();
        }


        // 상대방 연결 종료
        else if (msg.equals("OPPONENT_DISCONNECTED")) {

            observerButton.setEnabled(false);
            runnerButton.setEnabled(false);

            JOptionPane.showMessageDialog(
                    this,
                    "상대 플레이어와 연결이 끊어졌습니다."
            );
        }


        // 기타 메시지
        else {

            System.out.println("서버 메시지: " + msg);
        }
    }


    // 내 역할 확인
    private String getMyRole() {

        if (playerNumber == 1) {

            return player1Role;
        }

        if (playerNumber == 2) {

            return player2Role;
        }

        return "NONE";
    }


    // 상대방 역할 확인
    private String getOpponentRole() {

        if (playerNumber == 1) {

            return player2Role;
        }

        if (playerNumber == 2) {

            return player1Role;
        }

        return "NONE";
    }


    // 현재 역할 상태에 따라 이미지와 버튼 변경
    private void updateRoleScreen() {

        if (currentScreen != ROLE_SCREEN) {

            return;
        }


        String myRole = getMyRole();
        String opponentRole = getOpponentRole();


        // --------------------------------
        // 1. 이미지 변경
        // --------------------------------

        // 두 플레이어 모두 역할 선택 완료
        if (!player1Role.equals("NONE")
                && !player2Role.equals("NONE")) {

            setBackgroundImage(ALL_CHOSEN_IMAGE);
        }

        // 누군가 Runner를 선택한 경우
        else if (player1Role.equals("RUNNER")
                || player2Role.equals("RUNNER")) {

            setBackgroundImage(RUNNER_IMAGE);
        }

        // 누군가 Observer를 선택한 경우
        else if (player1Role.equals("OBSERVER")
                || player2Role.equals("OBSERVER")) {

            setBackgroundImage(OBSERVER_IMAGE);
        }

        // 아무도 선택하지 않은 경우
        else {

            setBackgroundImage(ROLE_DEFAULT_IMAGE);
        }


        // --------------------------------
        // 2. 실제 버튼 클릭 가능 여부
        // --------------------------------

        // 두 명 모두 선택했다면
        if (!player1Role.equals("NONE")
                && !player2Role.equals("NONE")) {

            observerButton.setEnabled(false);
            runnerButton.setEnabled(false);

            updateButtonCursor();

            return;
        }


        // 내가 이미 역할을 선택한 경우
        if (!myRole.equals("NONE")) {

            observerButton.setEnabled(false);
            runnerButton.setEnabled(false);

            updateButtonCursor();

            return;
        }


        // 서버 응답 대기 중
        if (selectionPending) {

            observerButton.setEnabled(false);
            runnerButton.setEnabled(false);

            updateButtonCursor();

            return;
        }


        // 상대방이 Runner를 선택한 경우
        // 나는 Observer만 선택 가능
        if (opponentRole.equals("RUNNER")) {

            observerButton.setEnabled(true);
            runnerButton.setEnabled(false);
        }


        // 상대방이 Observer를 선택한 경우
        // 나는 Runner만 선택 가능
        else if (opponentRole.equals("OBSERVER")) {

            observerButton.setEnabled(false);
            runnerButton.setEnabled(true);
        }


        // 아무도 선택하지 않은 경우
        else {

            observerButton.setEnabled(true);
            runnerButton.setEnabled(true);
        }

        updateButtonCursor();
    }


    // 역할 선택 요청
    private void requestRole(String role) {

        if (!connected || gameStarted) {

            return;
        }

        // 역할 선택 화면이 아닐 경우
        if (currentScreen != ROLE_SCREEN) {

            return;
        }

        // 이미 요청을 보낸 경우
        if (selectionPending) {

            return;
        }

        // 내가 이미 역할을 선택했다면 추가 선택 불가
        if (!getMyRole().equals("NONE")) {

            return;
        }

        // 상대방이 이미 선택한 역할이라면 요청 불가
        if (role.equals(getOpponentRole())) {

            return;
        }


        // 서버 응답 대기 상태
        selectionPending = true;

        // 응답을 받을 때까지 버튼 잠금
        observerButton.setEnabled(false);
        runnerButton.setEnabled(false);

        updateButtonCursor();


        // 서버에 역할 선택 요청
        sendMessage("ROLE_SELECT:" + role);
    }


    // 서버로 메시지 전송
    private synchronized void sendMessage(String msg) {

        try {

            if (dos != null && connected) {

                dos.writeUTF(msg);
                dos.flush();
            }

        } catch (IOException e) {

            System.out.println("메시지 전송 오류");

            closeConnection();
        }
    }


    // 두 플레이어의 역할 선택 완료
    private void startGame() {

        if (gameStarted) {

            return;
        }

        // 두 역할이 실제로 모두 선택됐는지 확인
        if (player1Role.equals("NONE")
                || player2Role.equals("NONE")) {

            return;
        }

        gameStarted = true;

        currentScreen = READY_SCREEN;

        // 두 명의 선택 완료 이미지 표시
        setBackgroundImage(ALL_CHOSEN_IMAGE);

        observerButton.setEnabled(false);
        runnerButton.setEnabled(false);


        // 1초 후 게임 화면으로 전환
        Timer timer = new Timer(
                1000,
                e -> showGameScreen()
        );

        timer.setRepeats(false);

        timer.start();
    }


    // 실제 게임 화면 전환
    private void showGameScreen() {

        currentScreen = GAME_SCREEN;

        observerButton.setVisible(false);
        runnerButton.setVisible(false);

        System.out.println("게임 시작!");
        System.out.println("내 번호: Player" + playerNumber);
        System.out.println("내 역할: " + getMyRole());

        // 추후 여기서 GameFrame 또는 GamePanel 실행
    }


    // 연결 종료 및 자원 정리
    private void closeConnection() {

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
}
