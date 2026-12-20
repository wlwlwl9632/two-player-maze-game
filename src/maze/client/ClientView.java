package maze.client;

import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Image;
import java.awt.KeyboardFocusManager;
import java.awt.KeyEventDispatcher;
import java.awt.event.KeyEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;

import java.io.IOException;
import java.net.URL;

import javax.swing.ImageIcon;
import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JLayeredPane;
import javax.swing.JOptionPane;
import javax.swing.SwingUtilities;
import javax.swing.Timer;

import maze.common.MazeMap;
import maze.common.Protocol;
import maze.common.World;

// 클라이언트 화면 및 역할 선택 처리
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
    private static final String LOGIN_IMAGE = "/images/Login.png";
    private static final String ROLE_DEFAULT_IMAGE = "/images/ChooseRole.png";
    private static final String OBSERVER_IMAGE = "/images/ChooseObserver.png";
    private static final String RUNNER_IMAGE = "/images/ChooseRunner.png";
    private static final String ALL_CHOSEN_IMAGE = "/images/ChooseAll.png";
    // 화면 구성 요소
    private JLayeredPane layeredPane;
    private JLabel backgroundLabel;
    private JButton observerButton;
    private JButton runnerButton;
    // 채팅 화면 (게임 화면에서 표시)
    private ChatPanel chatPanel;
    // 채팅창 위치 (임시: 게임 화면 아래쪽)
    private static final int CHAT_HEIGHT = 170;
    // 서버 통신
    private NetworkClient network;
    // 플레이어 정보
    private int playerNumber = 0;
    // 두 플레이어의 역할
    private String player1Role = Protocol.NONE;
    private String player2Role = Protocol.NONE;
    // 역할 선택 요청 대기 여부
    private boolean selectionPending = false;
    // 게임 시작 여부
    private boolean gameStarted = false;
    // 아무 키나 입력받기 위한 객체
    private KeyEventDispatcher keyDispatcher;
    // 러너 게임 화면 (러너일 때만, 게임 화면으로 넘어간 뒤 생성)
    private RunnerGameScreen runnerScreen;
    // 관찰자가 기계 방(gimmick=guard)에 있는 동안 보는 화면 (러너와 같은 미로 화면). 평소에는 null
    private RunnerGameScreen observerRoomView;
    private java.awt.Rectangle chatBounds;      // 관찰자 책상 화면에서의 채팅 위치 (되돌아갈 때 사용)
    // 관찰자 게임 화면 (관찰자일 때만, 게임 화면으로 넘어간 뒤 생성)
    private ObserverGameScreen observerScreen;
    // 전체 지도 (방 배치). 처음 필요할 때 읽는다
    private World world;
    // 러너가 있는 방의 전체 지도 좌표 (ROOM. 게임 화면이 만들어지기 전에 와도 보관)
    private int roomX = -1;
    private int roomY = -1;
    // 게임 화면이 만들어지기 전에 도착한 위치 · 체력을 보관
    private int runnerX = -1;
    private int runnerY = -1;
    private String runnerDir = Protocol.UP;
    private int runnerHp = Protocol.MAX_HP;
    // 현상수배 포스터의 수배자 번호 (관찰자 화면이 생기기 전에 와도 저장해 둠, 0 = 없음)
    private int wantedNumber = 0;
    // 생성자
    public ClientView(String ip_addr, String port_no) {
        setTitle("Guide And Runner");
        setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);
        setResizable(false);
        network = new NetworkClient(this);
        // 화면을 겹쳐서 배치하는 패널 생성
        layeredPane = new JLayeredPane();
        layeredPane.setPreferredSize(new Dimension(WIDTH, HEIGHT));
        layeredPane.setLayout(null);
        setContentPane(layeredPane);
        // 배경 이미지 표시용 JLabel
        backgroundLabel = new JLabel();
        backgroundLabel.setBounds(0, 0, WIDTH, HEIGHT);
        layeredPane.add(backgroundLabel, Integer.valueOf(0));
        // 실제 클릭 가능한 투명 버튼 생성
        createRoleButtons();
        // 채팅창 생성 (게임 화면 전까지 숨김)
        chatPanel = new ChatPanel(network);
        chatPanel.setBounds(0, HEIGHT - CHAT_HEIGHT, WIDTH, CHAT_HEIGHT);
        chatPanel.setVisible(false);
        layeredPane.add(chatPanel, Integer.valueOf(200));
        // 최초 로그인 화면
        setBackgroundImage(LOGIN_IMAGE);
        pack();
        setLocationRelativeTo(null);
        setVisible(true);
        // 창을 닫으면 소켓 연결 종료
        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                network.close();
            }
            @Override
            public void windowClosed(WindowEvent e) {
                removeKeyDispatcher();
                if (runnerScreen != null) {
                    runnerScreen.stop();
                }
            }
            // 다른 창을 누르면 방향키를 뗀 것으로 처리
            @Override
            public void windowDeactivated(WindowEvent e) {
                if (runnerScreen != null) {
                    runnerScreen.releaseKeys();
                }
            }
        });
        // 입력받은 IP로 서버 접속
        if (network.connect(ip_addr, port_no)) {
            installKeyDispatcher();
        } else {
            JOptionPane.showMessageDialog(this,"서버에 연결할 수 없습니다. (" + ip_addr + ")\n"
                    + "서버가 실행 중인지, IP가 맞는지 확인하세요.");
            dispose();
            // 방금 입력한 IP를 넣은 채로 다시 묻기
            // (생성자 안에서 바로 부르지 않고, 이 창 정리가 끝난 뒤에 실행)
            SwingUtilities.invokeLater(() -> ClientMain.start(ip_addr));
        }
    }
    // 배경 이미지 변경
    private void setBackgroundImage(String fileName) {
        URL imageURL = getClass().getResource(fileName);
        if (imageURL == null) {
            JOptionPane.showMessageDialog(this,"이미지를 찾을 수 없습니다.\n" + fileName);
            return;
        }
        ImageIcon icon = new ImageIcon(imageURL);
        // 이미지 크기가 다르면 화면 크기에 맞게 조정
        if (icon.getIconWidth() != WIDTH|| icon.getIconHeight() != HEIGHT) {
            Image scaledImage = icon.getImage().getScaledInstance(WIDTH, HEIGHT, Image.SCALE_SMOOTH);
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
            requestRole(Protocol.OBSERVER);
        });
        runnerButton = new JButton();
        // Runner 이미지 영역
        runnerButton.setBounds(398, 260, 250, 147);
        runnerButton.addActionListener(e -> {
            requestRole(Protocol.RUNNER);
        });
        // 버튼을 투명하게 설정
        setTransparent(observerButton);
        setTransparent(runnerButton);
        // 최초에는 버튼 숨김
        observerButton.setVisible(false);
        runnerButton.setVisible(false);
        // 배경보다 위쪽 레이어에 버튼 배치
        layeredPane.add(observerButton, Integer.valueOf(100));
        layeredPane.add(runnerButton, Integer.valueOf(100));
    }
    // 버튼의 배경과 테두리 제거
    private void setTransparent(JButton button) {
        button.setOpaque(false);
        button.setContentAreaFilled(false);
        button.setBorderPainted(false);
        button.setFocusPainted(false);
        button.setFocusable(false);
        button.setCursor(new Cursor(Cursor.HAND_CURSOR));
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
                // 러너 게임 화면: 방향키는 채팅 입력 중이어도 이동으로 처리
                // 관찰자가 기계 방 미로 화면을 보는 중이면 그 화면이 왼쪽 Ctrl을 받는다
                if (currentScreen == GAME_SCREEN && view() != null
                        && ClientView.this.isActive()) {
                    return view().handleKey(e);
                }
                return false;
            }
        };
        KeyboardFocusManager.getCurrentKeyboardFocusManager().addKeyEventDispatcher(keyDispatcher);
    }
    // 키 입력 감지 해제
    private void removeKeyDispatcher() {
        if (keyDispatcher != null) {
            KeyboardFocusManager.getCurrentKeyboardFocusManager().removeKeyEventDispatcher(keyDispatcher);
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
    // 서버 연결이 끊어진 경우 (ListenNetwork에서 호출)
    void onServerDisconnected() {
        JOptionPane.showMessageDialog(this,"서버 연결이 종료되었습니다.");
        chatPanel.appendSystem("서버 연결이 종료되었습니다.");
        chatPanel.setInputEnabled(false);
        network.close();
    }

    // 서버에서 받은 메시지 처리 (ListenNetwork에서 호출)
    void handleServerMessage(String msg) {
        // 플레이어 번호 수신
        if (msg.startsWith(Protocol.PLAYER)) {
            playerNumber = Integer.parseInt(msg.substring(Protocol.PLAYER.length()));
        }
        // 두 플레이어의 역할 상태 수신
        else if (msg.startsWith(Protocol.ROLE_STATE)) {
            String[] data = msg.split(":");
            if (data.length == 3) {
                // 서버가 알려준 실제 역할 저장
                player1Role = data[1];
                player2Role = data[2];
                // 내가 역할을 선택했다면 요청 대기 해제
                if (!getMyRole().equals(Protocol.NONE)) {
                    selectionPending = false;
                }
                // 양쪽 화면 갱신
                updateRoleScreen();
            }
        }

        // 역할 선택 거부
        else if (msg.startsWith(Protocol.ROLE_REJECTED)) {
            selectionPending = false;

            // 최신 서버 상태에 맞춰 화면 갱신
            updateRoleScreen();
        }

        // 게임 시작
        else if (msg.equals(Protocol.GAME_START)) {
            startGame();
        }

        // 채팅 수신 (CHAT:보낸사람역할:내용)
        else if (msg.startsWith(Protocol.CHAT)) {
            // 내용에 ':' 가 있어도 잘리지 않도록 최대 3조각으로 분리
            String[] data = msg.split(":", 3);
            if (data.length == 3) {
                String senderRole = data[1];
                String text = data[2];
                // 서버가 붙여 준 역할이 내 역할과 같으면 내가 보낸 메시지
                chatPanel.appendChat(senderRole, senderRole.equals(getMyRole()), text);
            }
        }

        // 러너가 다른 방으로 옮김 (ROOM:열:행). 뒤이어 POS가 온다
        else if (msg.startsWith(Protocol.VIEW_DONE)) {
            roomViewDone = msg.endsWith("1");
        }
        else if (msg.startsWith(Protocol.ROOM)) {
            String[] data = msg.split(":");
            if (data.length == 3) {
                roomX = Integer.parseInt(data[1]);
                roomY = Integer.parseInt(data[2]);
                if (runnerScreen != null) {
                    MazeMap room = currentRoom();
                    if (room != null) {
                        runnerScreen.onRoom(room);
                    }
                }
                // 관찰자 핸드폰은 방 단위 지도라 방 좌표만 있으면 된다
                if (observerScreen != null) {
                    observerScreen.onRoom(roomX, roomY);
                }
                // 카드판은 그 방에서만 (카드 방이면 서버가 ROOM 뒤에 CARD를 다시 보냄)
                cardState = "";
                if (observerScreen != null) {
                    observerScreen.onCard("");
                }
                shopState = "";     // 가게 물건도 그 방에서만 (가게 방이면 서버가 다시 SHOP을 보냄)
                // 관찰자: 기계 방이면 러너와 같은 미로 화면으로 (나오면 책상으로)
                updateObserverRoomView(currentRoom());
            }
        }

        // 지금 방에 불이 켜짐 (스위치 발판). 켜는 순간, 그리고 켜 둔 방에 다시 들어올 때 온다
        // 열쇠 · 문 (KEY:얻었는지:방금인지, GATE:열렸는지:방금인지)
        else if (msg.startsWith(Protocol.KEY) || msg.startsWith(Protocol.GATE)) {
            String[] data = msg.split(":");
            if (data.length == 3 && view() != null) {
                boolean on = data[1].equals("1");
                boolean justNow = data[2].equals("1");
                if (msg.startsWith(Protocol.KEY)) {
                    view().onKey(on, justNow);
                } else {
                    view().onGate(on, justNow);
                }
            }
        }

        // 회복 하트
        else if (msg.startsWith(Protocol.HEART)) {
            if (view() != null) {
                view().onHeart(msg.substring(Protocol.HEART.length()));
            }
        }

        // 파이어볼 방: 기계 블록 상태, 번호 기계 결과
        else if (msg.startsWith(Protocol.TOGGLES)) {
            if (view() != null) {
                view().onToggles(msg.substring(Protocol.TOGGLES.length()));
            }
        }
        else if (msg.startsWith(Protocol.CODE_RESULT)) {
            if (view() != null) {
                view().onCodeResult(msg.substring(Protocol.CODE_RESULT.length()));
            }
        }

        // 관찰자 벽 (기계 방)
        else if (msg.startsWith(Protocol.GUARD)) {
            if (view() != null) {
                view().onGuard(msg.substring(Protocol.GUARD.length()));
            }
        }

        // 화살 함정 방: 방패 블록 · 화살 상태 (러너 화면, 기계 방의 관찰자 화면)
        else if (msg.startsWith(Protocol.SHIELDS)) {
            if (view() != null) {
                view().onShields(msg.substring(Protocol.SHIELDS.length()));
            }
        }
        else if (msg.startsWith(Protocol.ARROWS)) {
            if (view() != null) {
                view().onArrows(msg.substring(Protocol.ARROWS.length()));
            }
        }

        else if (msg.startsWith(Protocol.LIT)) {
            boolean justPressed = msg.substring(Protocol.LIT.length()).equals("1");
            if (view() != null) {
                view().onLit(justPressed);
            }
        }

        // 러너 위치 (POS:x:y:방향)
        else if (msg.startsWith(Protocol.POS)) {
            String[] data = msg.split(":");
            if (data.length == 4) {
                runnerX = Integer.parseInt(data[1]);
                runnerY = Integer.parseInt(data[2]);
                runnerDir = data[3];
                if (view() != null) {
                    view().onPos(runnerX, runnerY, runnerDir);
                }
            }
        }

        // 칸 단위 탐색 기록 (EXPLORED:x:y, 관찰자만 받음)
        // 핸드폰 지도가 방 단위로 바뀌어 지금은 쓰지 않는다 (서버는 그대로 보냄)
        else if (msg.startsWith(Protocol.EXPLORED)) {
        }

        // 러너 체력 (HP:n)
        else if (msg.startsWith(Protocol.HP)) {
            runnerHp = Integer.parseInt(msg.substring(Protocol.HP.length()));
            if (view() != null) {
                view().onHp(runnerHp);
            }
            if (observerScreen != null) {
                observerScreen.onHp(runnerHp);
            }
        }

        // 벽 · 장애물에 부딪힘 (러너만 받음)
        else if (msg.startsWith(Protocol.BUMP)) {
            if (view() != null) {
                view().onBump(msg.substring(Protocol.BUMP.length()));
            }
        }

        // 핸드폰 지도 방 표시 (MAP_MARK:열:행:종류, 관찰자만 받음). 게임 화면 전이면 기억해 두었다가 반영
        else if (msg.startsWith(Protocol.MAP_MARK)) {
            String[] d = msg.substring(Protocol.MAP_MARK.length()).split(":");
            if (d.length == 3) {
                try {
                    int mx = Integer.parseInt(d[0]);
                    int my = Integer.parseInt(d[1]);
                    if (observerScreen != null) {
                        observerScreen.onMapMark(mx, my, d[2]);
                    } else if (Protocol.MARK_RELIC.equals(d[2])) {
                        pendingMarks.add(new int[] { mx, my });
                    }
                } catch (NumberFormatException e) {
                    // 잘못된 메시지는 무시
                }
            }
        }

        // 게임 오버 → 잠시 뒤 RESPAWN (시작 방에서 다시. 가 본 방 · 푼 기믹은 그대로)
        else if (msg.equals(Protocol.GAME_OVER)) {
            chatPanel.appendSystem("체력이 모두 떨어졌습니다. 잠시 후 러너가 처음 시작 자리로 돌아갑니다.");
            if (view() != null) {
                view().onGameOver();
            }
        }
        else if (msg.startsWith(Protocol.RESPAWN)) {
            chatPanel.appendSystem("시작 방에서 다시 시작합니다. 가 본 방과 푼 기믹은 그대로입니다.");
            // 죽은 방(못 푼 기믹)의 칸만 원래대로 (서버도 같은 때 되돌림). 다시 들어가면 그 기믹은 처음부터
            String[] room = msg.substring(Protocol.RESPAWN.length()).split(":");
            World w = getWorld();
            if (w != null && room.length == 2) {
                try {
                    MazeMap dead = w.getRoom(Integer.parseInt(room[0]), Integer.parseInt(room[1]));
                    if (dead != null) {
                        dead.restoreTiles();
                    }
                } catch (NumberFormatException e) {
                    // 잘못된 메시지는 무시
                }
            }
            if (view() != null) {
                view().onRespawn();
            }
        }
        else if (msg.equals(Protocol.GAME_RESET)) {
            chatPanel.appendSystem("처음부터 다시 시작합니다.");
            RunnerGameScreen.resetGuides();
            // 기믹이 바꾼 칸(열린 문 등)을 모든 방에서 원래대로 (서버도 같은 때 되돌림)
            World w = getWorld();
            if (w != null) {
                w.restoreAllTiles();
            }
            if (view() != null) {
                view().onReset();
            }
            // 관찰자 지도의 가 본 방을 지움 (뒤이어 시작 방 ROOM이 온다) · 포스터도 비움
            wantedNumber = 0;
            if (observerScreen != null) {
                observerScreen.onReset();
            }
        }

        // 출구 도착
        else if (msg.equals(Protocol.CLEAR)) {
            chatPanel.appendSystem("출구에 도착했습니다! 탈출 성공!");
            if (view() != null) {
                view().onClear();
            }
        }

        // 기믹 제한 시간 (TIMER:초, 둘 다 받음. 0이면 표시를 지움)
        // 지금은 미로 화면(러너 · 관찰자 미로 모드)에만 보인다. 관찰자 책상 화면 표시는 해킹(⑦)이 합쳐진 뒤에
        else if (msg.startsWith(Protocol.TIMER)) {
            if (view() != null) {
                view().onTimer(Integer.parseInt(msg.substring(Protocol.TIMER.length())));
            }
        }

        // 카드 짝 맞추기 (둘 다 받음): CARD:차례:카드10장:남은기회
        // 관찰자 화면은 GAME_START 1초 뒤에 만들어지므로 마지막 상태를 cardState에 두었다가 넣어 준다
        else if (msg.startsWith(Protocol.CARD)) {
            cardState = msg.substring(Protocol.CARD.length());
            String[] data = cardState.split(":");
            if (runnerScreen != null && data.length == 3) {
                runnerScreen.onCards(data[1]);
            }
            if (observerScreen != null) {
                observerScreen.onCard(cardState);
            }
        }

        // 물건 줍기 가게 (러너만 받음, 12번): SHOP:물건,물건,,…  (빈칸 = 이미 담음)
        // 러너 화면도 GAME_START 1초 뒤에 만들어지므로 shopState에 두었다가 넣어 준다
        else if (msg.startsWith(Protocol.SHOP)) {
            shopState = msg.substring(Protocol.SHOP.length());
            if (runnerScreen != null) {
                runnerScreen.onShop(shopState);
            }
        }

        // 색 바닥 (러너만 받음, 5번 동물 색 바닥). "COLORS:"만 오면 지움
        else if (msg.startsWith(Protocol.COLORS)) {
            if (runnerScreen != null) {
                runnerScreen.onColors(msg.substring(Protocol.COLORS.length()));
            }
        }

        // 러너 미니게임 창 (러너만 받음)
        else if (msg.startsWith(Protocol.MINIGAME_UPDATE)) {
            if (runnerScreen != null) {
                runnerScreen.onMiniGameUpdate(msg.substring(Protocol.MINIGAME_UPDATE.length()));
            }
        }
        else if (msg.equals(Protocol.MINIGAME_CLOSE)) {
            if (runnerScreen != null) {
                runnerScreen.onMiniGameClose();
            }
        }
        else if (msg.startsWith(Protocol.MINIGAME)) {
            // MINIGAME:종류:내용 → 최대 3조각 (내용의 ':'는 그대로)
            String[] data = msg.split(":", 3);
            if (data.length == 3 && runnerScreen != null) {
                runnerScreen.onMiniGame(data[1], data[2]);
            }
        }

        // 기믹 단서 (CLUE:이름:내용, 러너만 받음)
        // 지금은 상호작용 칸에 보여 준다 (나중에 대화상자가 생기면 그쪽으로)
        else if (msg.startsWith(Protocol.CLUE)) {
            // 내용에 ':'가 있어도 잘리지 않도록 최대 3조각
            String[] data = msg.split(":", 3);
            if (data.length == 3 && runnerScreen != null) {
                runnerScreen.addInteraction("[조사]", data[1], data[2], false);
            }
        }

        // 현상수배 포스터 (WANTED:번호, 관찰자만 받음. 0 = 수배자 없음)
        else if (msg.startsWith(Protocol.WANTED)) {
            String[] data = msg.split(":");
            if (data.length == 2) {
                wantedNumber = Integer.parseInt(data[1]);
                if (observerScreen != null) {
                    observerScreen.onWanted(wantedNumber);
                }
            }
        }

        // 러너의 소지품 (ITEMS:a,b,…, 둘 다 받음). 화면이 생기기 전에 온 것은 itemsState에 두었다가 넣어 준다
        else if (msg.startsWith(Protocol.ITEMS)) {
            itemsState = msg.substring(Protocol.ITEMS.length());
            if (view() != null) {
                view().onItems(itemsState, true);
            }
            // 두루마리는 관찰자 책상에 놓인다 (러너에게는 그림이 안 보임)
            if (observerScreen != null) {
                observerScreen.onItems(itemsState);
            }
        }

        // 지금 방 포탈이 켜졌는지 (PORTAL:0|1)
        else if (msg.startsWith(Protocol.HOLD)) {
            if (view() != null) {
                view().onHold(Integer.parseInt(msg.substring(Protocol.HOLD.length())));
            }
        }
        else if (msg.startsWith(Protocol.LASER)) {
            if (view() != null) {
                view().onLaser(msg.substring(Protocol.LASER.length()));
            }
        }
        else if (msg.startsWith(Protocol.PORTAL)) {
            if (view() != null) {
                view().onPortal(msg.endsWith("1"));
            }
        }

        // 지금 방의 칸이 바뀜 (TILE:x:y:글자, 둘 다 받음). 예: 기믹을 풀어 문이 열림
        // 이 클라이언트의 방 객체(World 캐시)를 바꾼다. 러너 화면은 매 프레임 칸을 읽어 그리므로 바로 보인다
        else if (msg.startsWith(Protocol.TILE)) {
            String[] data = msg.split(":");
            if (data.length == 4 && data[3].length() == 1) {
                MazeMap room = currentRoom();
                if (room != null) {
                    room.setTile(Integer.parseInt(data[1]), Integer.parseInt(data[2]), data[3].charAt(0));
                }
            }
        }

        // 지금 방의 기믹 성공 · 실패 (둘 다 받음)
        else if (msg.equals(Protocol.GIMMICK_CLEAR)) {
            chatPanel.appendSystem("기믹을 풀었습니다!");
            if (runnerScreen != null) {
                runnerScreen.onGimmickClear();
            }
        }

        // 기억 가시방: n초 동안 방 전체 공개 (PREVIEW:n, 러너만 받음)
        else if (msg.startsWith(Protocol.PREVIEW)) {
            if (runnerScreen != null) {
                runnerScreen.onPreview(Integer.parseInt(msg.substring(Protocol.PREVIEW.length())));
            }
        }
        else if (msg.equals(Protocol.GIMMICK_FAIL)) {
            chatPanel.appendSystem("기믹에 실패했습니다.");
        }
        // 해킹 도움: 어두운 방 시야 넓히기 (SIGHT:칸, 러너만 받음)
        else if (msg.startsWith(Protocol.SIGHT)) {
            if (runnerScreen != null) {
                runnerScreen.onSight(Integer.parseInt(msg.substring(Protocol.SIGHT.length())));
            }
        }

        // 관찰자 도움 (해킹). READY · END는 관찰자만 받음, EFFECT는 둘 다
        else if (msg.startsWith(Protocol.ASSIST_READY)) {
            if (observerScreen != null) {
                observerScreen.onAssistReady();
            } else {
                pendingAssist = true;   // 게임 화면이 생기기 전에 받음 → 화면을 만들 때 반영
            }
        }
        else if (msg.equals(Protocol.ASSIST_END)) {
            pendingAssist = false;
            if (observerScreen != null) {
                observerScreen.onAssistEnd();
            }
        }
        else if (msg.startsWith(Protocol.ASSIST_EFFECT)) {
            chatPanel.appendSystem("해킹 성공! " + msg.substring(Protocol.ASSIST_EFFECT.length()));
        }

        // 상대방 연결 종료
        else if (msg.equals(Protocol.OPPONENT_DISCONNECTED)) {
            observerButton.setEnabled(false);
            runnerButton.setEnabled(false);

            // 상대가 없으므로 채팅 입력 막기
            chatPanel.appendSystem("상대 플레이어와 연결이 끊어졌습니다.");
            chatPanel.setInputEnabled(false);
            JOptionPane.showMessageDialog(this, "상대 플레이어와 연결이 끊어졌습니다.");
        }

        // 처리하지 않는 메시지 (프로토콜이 어긋났을 때 알아보도록 콘솔에 남김)
        else {
            System.err.println("처리하지 않는 서버 메시지: " + msg);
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
        return Protocol.NONE;
    }

    // 상대방 역할 확인
    private String getOpponentRole() {
        if (playerNumber == 1) {
            return player2Role;
        }
        if (playerNumber == 2) {
            return player1Role;
        }
        return Protocol.NONE;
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
        if (!player1Role.equals(Protocol.NONE)
                && !player2Role.equals(Protocol.NONE)) {
            setBackgroundImage(ALL_CHOSEN_IMAGE);
        }

        // 누군가 Runner를 선택한 경우
        else if (player1Role.equals(Protocol.RUNNER)
                || player2Role.equals(Protocol.RUNNER)) {
            setBackgroundImage(RUNNER_IMAGE);
        }

        // 누군가 Observer를 선택한 경우
        else if (player1Role.equals(Protocol.OBSERVER)
                || player2Role.equals(Protocol.OBSERVER)) {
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
        if (!player1Role.equals(Protocol.NONE)
                && !player2Role.equals(Protocol.NONE)) {
            observerButton.setEnabled(false);
            runnerButton.setEnabled(false);
            updateButtonCursor();
            return;
        }

        // 내가 이미 역할을 선택한 경우
        if (!myRole.equals(Protocol.NONE)) {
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
        if (opponentRole.equals(Protocol.RUNNER)) {
            observerButton.setEnabled(true);
            runnerButton.setEnabled(false);
        }

        // 상대방이 Observer를 선택한 경우
        // 나는 Runner만 선택 가능
        else if (opponentRole.equals(Protocol.OBSERVER)) {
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
        if (!network.isConnected() || gameStarted) {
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
        if (!getMyRole().equals(Protocol.NONE)) {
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
        network.send(Protocol.ROLE_SELECT + role);
    }

    // 두 플레이어의 역할 선택 완료
    private void startGame() {
        if (gameStarted) {
            return;
        }

        // 두 역할이 실제로 모두 선택됐는지 확인
        if (player1Role.equals(Protocol.NONE)
                || player2Role.equals(Protocol.NONE)) {
            return;
        }
        gameStarted = true;
        currentScreen = READY_SCREEN;

        // 두 명의 선택 완료 이미지 표시
        setBackgroundImage(ALL_CHOSEN_IMAGE);
        observerButton.setEnabled(false);
        runnerButton.setEnabled(false);

        // 기다리는 1초 동안 게임 화면 이미지를 미리 읽어 둠 (화면 전환 때 멈추지 않게)
        if (getMyRole().equals(Protocol.RUNNER)) {
            Thread preload = new Thread(() -> {
                RunnerSprites.get();
                Theme.loadImage("/images/hp.png");
                MazeMap start = currentRoom();
                if (start != null) {
                    RoomImages.get(start);
                }
            }, "image-preload");
            preload.setDaemon(true);
            preload.start();
        }

        // 1초 후 게임 화면으로 전환
        Timer timer = new Timer(1000, e -> showGameScreen());
        timer.setRepeats(false);
        timer.start();
    }

    // 실제 게임 화면 전환
    private void showGameScreen() {
        currentScreen = GAME_SCREEN;
        observerButton.setVisible(false);
        runnerButton.setVisible(false);

        // 역할에 맞는 게임 화면으로 교체
        if (getMyRole().equals(Protocol.RUNNER)) {
            showRunnerScreen();
        } else if (getMyRole().equals(Protocol.OBSERVER)) {
            showObserverScreen();
        }

        chatPanel.setVisible(true);
        chatPanel.appendSystem("게임이 시작되었습니다. 내 역할: "
                + (getMyRole().equals(Protocol.RUNNER) ? "러너" : "관찰자"));
        if (getMyRole().equals(Protocol.RUNNER) && runnerScreen != null) {
            // 방향키와 Ctrl은 채팅 입력 중에도 동작한다
            chatPanel.appendSystem("방향키: 이동  ·  Ctrl: 조사 / 상호작용");
        }
        if (getMyRole().equals(Protocol.OBSERVER) && observerScreen != null) {
            chatPanel.appendSystem("책상 위 물건을 클릭해 보세요. 핸드폰: 러너 위치  ·  해석의 책: 힌트 풀기");
        }
        chatPanel.focusInput();
    }

    // 미로 화면: 러너는 러너 화면, 관찰자는 기계 방에 있을 때만 같은 미로 화면 (없으면 null)
    private RunnerGameScreen view() {
        return (runnerScreen != null) ? runnerScreen : observerRoomView;
    }

    // 관찰자: 러너가 기계 방(gimmick=guard)에 들어가면 러너와 같은 미로 화면으로 바꾸고, 나오면 책상으로 되돌림
    private boolean roomViewDone = false;   // VIEW_DONE: 지금 방은 이미 풀어서 관찰자 미로 화면이 필요 없음
    private boolean pendingAssist = false;  // 관찰자 게임 화면 전에 받은 ASSIST_READY

    private void updateObserverRoomView(MazeMap room) {
        if (observerScreen == null || room == null) {
            return;
        }
        // 관찰자도 러너와 같은 화면을 보는 방: 기계 방(guard), 파이어볼 방(fireball)
        String gimmick = room.getProp("gimmick", "");
        boolean guardRoom = (gimmick.equals("guard") || gimmick.equals("fireball")
                || room.getIntProp("safe_path", 0) == 1     // 길 찾기 방: 관찰자 화면에만 숨은 길이 보임
                || room.getIntProp("paint", 0) == 1)        // 바닥 글씨 방: 관찰자 화면에만 정답 글씨가 보임
                && !roomViewDone;                            // 이미 푼 방은 다시 들어와도 책상 화면 그대로
        if (guardRoom && observerRoomView == null) {
            chatBounds = chatPanel.getBounds();
            observerScreen.remove(chatPanel);
            observerRoomView = new RunnerGameScreen(network, room, chatPanel, true);
            setContentPane(observerRoomView);
            revalidate();
            repaint();
            observerRoomView.onHp(runnerHp);
            observerRoomView.onItems(itemsState, false);
            chatPanel.appendSystem(room.getIntProp("paint", 0) == 1
                    ? "러너가 바닥 글씨 방에 들어왔습니다. 흰 점선 칸에 칠하도록 채팅으로 알려 주세요. 다 칠하면 기계를 확인하게 하세요."
                    : room.getIntProp("safe_path", 0) == 1
                    ? "러너가 길 찾기 방에 들어왔습니다. 빛나는 칸이 안전한 길입니다. 채팅으로 길을 알려 주세요."
                    : gimmick.equals("fireball")
                    ? "러너가 기계 방에 들어왔습니다. 왼쪽 Ctrl로 기계를 작동시키면 블록이 바뀝니다."
                    : "러너가 기계 방에 들어왔습니다. 칸을 클릭해 벽을 세우거나 지우세요. (최대 3개, 서로 붙여서)");
        } else if (guardRoom) {
            // 기계 방끼리 바로 이어지는 경우: 화면 종류가 달라질 수 있으니 새로 만든다
            observerRoomView.stop();
            observerRoomView.remove(chatPanel);
            observerRoomView = new RunnerGameScreen(network, room, chatPanel, true);
            setContentPane(observerRoomView);
            revalidate();
            repaint();
            observerRoomView.onHp(runnerHp);
            observerRoomView.onItems(itemsState, false);
        } else if (observerRoomView != null) {
            observerRoomView.stop();
            observerRoomView.remove(chatPanel);
            observerRoomView = null;
            if (chatBounds != null) {
                chatPanel.setBounds(chatBounds);
            }
            observerScreen.add(chatPanel);
            setContentPane(observerScreen);
            revalidate();
            repaint();
        }
    }

    // 카드 짝 맞추기의 마지막 카드판 상태 ("차례:카드10장:남은기회", 카드 방이 아니면 "")
    private String cardState = "";

    // 물건 줍기 가게의 마지막 물건 목록 ("물건,물건,,…", 가게 방이 아니면 "")
    private String shopState = "";
    private String itemsState = "";

    // 전체 지도 (처음 부를 때 읽음). 화면 스레드와 이미지 미리 읽기 스레드가 함께 부르므로 synchronized
    // 관찰자 게임 화면이 만들어지기 전에 받은 유물 방 표시 ({열, 행})
    private final java.util.List<int[]> pendingMarks = new java.util.ArrayList<>();

    private synchronized World getWorld() {
        if (world == null) {
            try {
                world = World.load();
            } catch (IOException e) {
                e.printStackTrace();
                return null;
            }
        }
        return world;
    }

    // 러너가 지금 있는 방 (ROOM을 아직 못 받았으면 시작 방). 읽을 수 없으면 null
    private MazeMap currentRoom() {
        World w = getWorld();
        if (w == null) {
            return null;
        }
        MazeMap room = (roomX >= 0) ? w.getRoom(roomX, roomY) : null;
        return (room != null) ? room : w.getStartRoom();
    }

    // 창 크기를 게임 화면(784x620)에 맞춘다
    // pack()만으로는 가끔 로그인 화면 크기(767x511) 그대로 남아 아래 채팅 · 단서와 오른쪽 체력이 잘렸다
    // → pack 뒤에 화면 크기 + 창 테두리로 한 번 더 맞추고, 창이 다 그려진 뒤에도 다시 맞춘다
    private void fitToScreen() {
        pack();
        setLocationRelativeTo(null);
        Runnable fit = () -> {
            java.awt.Insets in = getInsets();
            Dimension want = getContentPane().getPreferredSize();
            int w = want.width + in.left + in.right;
            int h = want.height + in.top + in.bottom;
            if (getWidth() != w || getHeight() != h) {
                setSize(w, h);
                validate();
            }
        };
        fit.run();
        SwingUtilities.invokeLater(fit);
    }

    // 관찰자 게임 화면 (지도 + 러너 체력 + 해석의 책 + 채팅)
    private void showObserverScreen() {
        // 채팅창을 역할 선택 화면에서 떼어 게임 화면으로 옮김
        layeredPane.remove(chatPanel);
        observerScreen = new ObserverGameScreen(chatPanel, network);
        setContentPane(observerScreen);
        fitToScreen();

        // 핸드폰 지도: 갈림길 방 자리는 처음부터 보임 (가는 길은 안 보임)
        observerScreen.markSpecialRooms(getWorld());
        // 게임 화면이 만들어지기 전에 받은 방 · 체력 · 방 표시 반영
        if (roomX >= 0) {
            observerScreen.onRoom(roomX, roomY);
        }
        for (int[] m : pendingMarks) {
            observerScreen.onMapMark(m[0], m[1], Protocol.MARK_RELIC);
        }
        pendingMarks.clear();
        if (pendingAssist) {
            observerScreen.onAssistReady();
            pendingAssist = false;
        }
        observerScreen.onHp(runnerHp);
        observerScreen.onWanted(wantedNumber);
        observerScreen.onItems(itemsState);
        // 게임이 기계 방에서 시작하면 (테스트용 시작 방) 바로 미로 화면으로
        if (roomX >= 0) {
            updateObserverRoomView(currentRoom());
            if (observerRoomView != null && runnerX >= 0) {
                observerRoomView.onPos(runnerX, runnerY, runnerDir);
            }
        }
        // 카드판: 고른 카드를 보낼 길 + 화면이 만들어지기 전에 받은 카드 상태
        observerScreen.setNetwork(network);
        observerScreen.onCard(cardState);
    }

    // 러너 게임 화면 (미로 + 체력 + 목표 + 단서 + 채팅 + 상호작용)
    private void showRunnerScreen() {
        // 러너가 있는 방 (아직 ROOM을 못 받았으면 시작 방)
        MazeMap map = currentRoom();
        if (map == null) {
            JOptionPane.showMessageDialog(this, "맵을 불러올 수 없습니다.");
            return;
        }

        // 채팅창을 역할 선택 화면에서 떼어 게임 화면으로 옮김
        layeredPane.remove(chatPanel);
        runnerScreen = new RunnerGameScreen(network, map, chatPanel);
        setContentPane(runnerScreen);
        fitToScreen();

        // 게임 화면이 만들어지기 전에 받은 위치 · 체력 반영
        if (runnerX >= 0) {
            runnerScreen.onPos(runnerX, runnerY, runnerDir);
        }
        runnerScreen.onHp(runnerHp);
        // 화면이 만들어지기 전에 받은 카드 (게임이 카드 방에서 시작할 때)
        String[] card = cardState.split(":");
        if (card.length == 3) {
            runnerScreen.onCards(card[1]);
        }
        // 화면이 만들어지기 전에 받은 가게 물건 (게임이 가게 방에서 시작할 때)
        runnerScreen.onShop(shopState);
        runnerScreen.onItems(itemsState, false);
    }
}
