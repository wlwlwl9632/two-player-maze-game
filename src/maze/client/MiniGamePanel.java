package maze.client;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.util.function.Consumer;

import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.KeyStroke;
import javax.swing.SwingConstants;
import javax.swing.Timer;

import maze.common.Protocol;
import maze.common.Stopwatch;

// 러너 미니게임 창 (지형주, 공통 부품 ③). 러너 미로 화면 가운데에 겹쳐 뜬다
// 서버가 MINIGAME:종류:내용으로 열고, MINIGAME_UPDATE:내용으로 내용만 바꾸고, MINIGAME_CLOSE로 닫는다
// 러너의 답은 기존 ANSWER:내용으로 보낸다 (판정은 서버)
//
// 종류
//   입력형  DICTATION(받아쓰기) · MATH(곱셈) · NUMBER(숫자)  내용 = 문제 글      → ANSWER:입력한 글
//   선택형  CHOICE   내용 = 질문|선택1|선택2…                                    → ANSWER:번호 (1부터)
//   확인형  CONFIRM  내용 = 질문                                                 → ANSWER:YES / ANSWER:NO
//   타이밍형 STOPWATCH 내용 = 안내 글. 큰 숫자가 올라가고 Ctrl(왼쪽) · Space로 멈춤 → ANSWER:STOP
//          (화면 숫자는 보기용. 판정은 서버가 자기 시계 + 같은 공식 maze.common.Stopwatch로)
//          (MINIGAME_UPDATE:나누는 수 → 해킹 도움으로 9초 뒤 더 느려짐. 도는 중이면 지금 숫자에서 이어서)
//   타이밍형 ROULETTE  내용 = 1배 속도(ms). 칸 3개(RouletteReels), 키를 누를 때마다 왼쪽 칸부터 멈춤 → ANSWER:칸번호:그림
//          (멈춘 그림은 화면이 정함. 서버는 순서 · 7인지만 확인. MINIGAME_UPDATE:속도 → 안 멈춘 칸 속도 바꿈)
//   선택형  BOMB     내용 = 전구 모양|전구 색|자른 전선,…  폭탄 그림(BombView) + 전선 버튼 5개 → ANSWER:전선 색
//          (MINIGAME_UPDATE도 같은 모양 → 새 전구, 자른 전선 버튼은 막힘)
//
// 모달 창(JOptionPane)이 아니라 화면 안의 패널인 이유:
//   창이 떠 있어도 채팅을 칠 수 있어야 하고(관찰자에게 설명), 서버가 닫거나 다음 문제로 바꿀 수 있어야 해서
public class MiniGamePanel extends JPanel {

    private static final long serialVersionUID = 1L;

    public static final int WIDTH = 400;
    public static final int HEIGHT = 210;
    private static final int HEADER = 30;
    private static final int ARC = 12;

    private final Consumer<String> answerSender;  // 답 보내기 (RunnerGameScreen이 ANSWER:로 보냄)
    private final Runnable onClosed;              // 닫힌 뒤 (포커스를 채팅으로)

    private final JTextArea promptText = Theme.makeText("", Theme.TEXT, 15);
    private final JTextField input = new JTextField();
    private final ChatPanel.AccentButton submit = new ChatPanel.AccentButton("제출");
    private final JPanel inputRow = Theme.clear(new JPanel(new BorderLayout(8, 0)));
    private final JPanel buttonRow = Theme.clear(new JPanel(new FlowLayout(FlowLayout.CENTER, 8, 0)));
    private final JLabel hint = new JLabel(" ");

    // 타이밍형 (스톱워치): 큰 숫자 + 화면을 자주 다시 그리는 Swing 타이머
    // 시간은 "+0.01씩 더하기"가 아니라 매번 (지금 - 시작 시각)으로 계산 → 타이머가 늦게 불려도 밀리지 않음
    private final JLabel clock = new JLabel("0.00", SwingConstants.CENTER);
    private final Timer clockTimer = new Timer(15, e -> tick());   // 스톱워치 · 룰렛 둘 다 15ms마다 다시 그림
    private long clockStart;
    private int slowDivide = Stopwatch.SLOW_DIVIDE;   // 9초 뒤 느려지는 나누는 수 (서버가 UPDATE로 바꿈)

    // 타이밍형 (룰렛)
    private final RouletteReels reels = new RouletteReels();

    // 선택형 (폭탄): 폭탄 그림. 이 창에서는 문제 글 자리(가운데)에 들어간다
    private final BombView bombView = new BombView();
    private boolean stopKeyHeld = false;   // 멈춤 키를 누르고 있는 중 (꾹 누르면 반복 입력이 와서 세 칸이 한꺼번에 멈추지 않게)

    private String title = "";
    private String kind = null;      // 지금 열린 종류 (닫혀 있으면 null)
    private boolean waiting = false; // 답을 보내고 서버 판정을 기다리는 중 (두 번 보내기 막기)

    public MiniGamePanel(Consumer<String> answerSender, Runnable onClosed) {
        this.answerSender = answerSender;
        this.onClosed = onClosed;
        setOpaque(false);
        setLayout(new BorderLayout(0, 10));
        setBorder(BorderFactory.createEmptyBorder(HEADER + 12, 16, 12, 16));
        setVisible(false);

        promptText.setFont(Theme.font(Font.BOLD, 15));
        add(promptText, BorderLayout.CENTER);

        // 입력형: 입력칸 + 제출. Enter도 제출 (포커스가 입력칸에 있으므로 채팅이 아니라 여기로 감)
        input.setFont(Theme.font(Font.PLAIN, 15));
        input.setBackground(Theme.FIELD);
        input.setForeground(Theme.TEXT);
        input.setCaretColor(Theme.TEXT);
        input.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(Theme.PANEL_BORDER),
                BorderFactory.createEmptyBorder(6, 10, 6, 10)));
        input.addActionListener(e -> submitInput());
        submit.addActionListener(e -> submitInput());
        inputRow.add(input, BorderLayout.CENTER);
        inputRow.add(submit, BorderLayout.EAST);

        hint.setFont(Theme.font(Font.PLAIN, 11));
        hint.setForeground(Theme.TEXT_DIM);

        clock.setFont(Theme.font(Font.BOLD, 46));
        clock.setForeground(Theme.GOLD);

        // Esc: 선택형 · 확인형만 닫힘 (서버에는 안 보냄, 다시 조사하면 다시 열림)
        // 입력형 · 타이밍형(스톱워치 · 룰렛)은 서버가 판정 중이라 러너가 닫지 못하게 한다
        getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW)
                .put(KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), "closeMiniGame");
        getActionMap().put("closeMiniGame", new AbstractAction() {
            private static final long serialVersionUID = 1L;

            @Override
            public void actionPerformed(ActionEvent e) {
                if (Protocol.MG_CHOICE.equals(kind) || Protocol.MG_CONFIRM.equals(kind)
                        || Protocol.MG_BOMB.equals(kind)) {
                    close();
                }
            }
        });
    }

    // ---------------- 서버 메시지 ----------------

    // MINIGAME:종류:내용 → 창 열기 (이미 열려 있으면 새 내용으로 바꿈)
    public void open(String kind, String content) {
        this.kind = kind;
        waiting = false;
        clockTimer.stop();
        stopKeyHeld = false;
        remove(inputRow);
        remove(buttonRow);
        remove(hint);
        remove(clock);
        remove(reels);
        remove(bombView);
        add(promptText, BorderLayout.CENTER);    // 폭탄 창이 빼 두었을 수 있음

        if (isInputKind(kind)) {
            title = inputTitle(kind);
            promptText.setText(content);
            input.setText("");
            input.setEditable(true);
            submit.setEnabled(true);
            add(inputRow, BorderLayout.SOUTH);
        } else if (kind.equals(Protocol.MG_CHOICE)) {
            title = "선택";
            String[] parts = content.split("\\|");
            promptText.setText(parts[0]);
            buttonRow.removeAll();
            for (int i = 1; i < parts.length; i++) {
                String answer = String.valueOf(i);           // 1부터
                buttonRow.add(choiceButton(parts[i], answer));
            }
            add(buttonRow, BorderLayout.SOUTH);
            hint.setText("Esc: 닫기");
            add(hint, BorderLayout.NORTH);
        } else if (kind.equals(Protocol.MG_CONFIRM)) {
            title = "확인";
            promptText.setText(content);
            buttonRow.removeAll();
            buttonRow.add(choiceButton("예", Protocol.MG_YES));
            buttonRow.add(choiceButton("아니오", Protocol.MG_NO));
            add(buttonRow, BorderLayout.SOUTH);
            hint.setText("Enter: 예  ·  Esc: 닫기");
            add(hint, BorderLayout.NORTH);
        } else if (kind.equals(Protocol.MG_BOMB)) {
            title = "폭탄 - 전구를 관찰자에게 설명하세요";
            remove(promptText);
            add(bombView, BorderLayout.CENTER);
            bombView.show(content);
            buttonRow.removeAll();
            for (String color : Protocol.BOMB_COLORS) {
                ChatPanel.AccentButton b = choiceButton(color, color);
                b.setBorder(BorderFactory.createEmptyBorder(6, 10, 6, 10));   // 5개가 한 줄에 들어가게
                buttonRow.add(b);
            }
            enableWires();
            add(buttonRow, BorderLayout.SOUTH);
            hint.setText("자를 전선을 누르세요. 틀리면 펑!   Esc: 닫기");
            add(hint, BorderLayout.NORTH);
        } else if (kind.equals(Protocol.MG_STOPWATCH)) {
            title = "스톱워치";
            promptText.setText(content);
            hint.setText("왼쪽 Ctrl 또는 Space: 멈춤");
            add(hint, BorderLayout.NORTH);
            add(clock, BorderLayout.SOUTH);
            clockStart = System.currentTimeMillis();   // 서버가 보낸 직후라 서버 시작 시각과 거의 같다
            slowDivide = Stopwatch.SLOW_DIVIDE;        // 해킹을 받았으면 서버가 바로 UPDATE로 알려 줌
            showClock();
            clockTimer.start();
        } else if (kind.equals(Protocol.MG_ROULETTE)) {
            title = "룰렛 777";
            promptText.setText("7을 세 개 맞추세요! (칸마다 2배씩 빨라짐)");
            hint.setText("왼쪽 Ctrl 또는 Space: 왼쪽 칸부터 하나씩 멈춤");
            add(hint, BorderLayout.NORTH);
            add(reels, BorderLayout.SOUTH);
            reels.start(parseSpeed(content));
            clockTimer.start();
        } else {
            // 모르는 종류: 창을 열지 않는다
            // 다른 창이 떠 있던 중이면 그 창도 닫는다 (안 그러면 빈 창이 화면에 남고 키는 미로로 감)
            this.kind = null;
            waiting = false;
            if (isVisible()) {
                setVisible(false);
                onClosed.run();
            }
            return;
        }

        setVisible(true);
        revalidate();
        repaint();
        if (isInputKind(kind)) {
            input.requestFocusInWindow();   // 바로 칠 수 있게
        }
    }

    // MINIGAME_UPDATE:내용 → 창은 그대로, 문제 글만 바꿈 (곱셈 다음 문제 등). 입력칸은 비우고 다시 입력 가능
    public void update(String content) {
        if (!isOpen()) {
            return;
        }
        if (Protocol.MG_ROULETTE.equals(kind)) {
            reels.setSpeed(parseSpeed(content));   // 룰렛은 내용 = 새 속도 (해킹으로 느려짐)
            hint.setText("느려졌다! 왼쪽 Ctrl 또는 Space: 왼쪽 칸부터 하나씩 멈춤");
            return;
        }
        if (Protocol.MG_BOMB.equals(kind)) {
            bombView.show(content);     // 새 전구 · 자른 전선
            enableWires();
            waiting = false;
            repaint();
            return;
        }
        if (Protocol.MG_STOPWATCH.equals(kind)) {
            // 스톱워치는 내용 = 9초 뒤 나누는 수 (해킹으로 느려짐)
            // 서버와 같은 함수로 시작 시각을 옮김 → 숫자가 뒤로 튀지 않고 서버 판정과 같은 값으로 이어짐
            // 아래로 내려가면 waiting이 풀려서 STOP을 두 번 보낼 수 있게 되므로 여기서 끝낸다
            int divide = parseDivide(content);
            clockStart = Stopwatch.shiftedStart(clockStart, System.currentTimeMillis(), slowDivide, divide);
            slowDivide = divide;
            if (!waiting) {
                hint.setText("9초 뒤 더 느려진다! 왼쪽 Ctrl 또는 Space: 멈춤");
            }
            return;
        }
        promptText.setText(content);
        if (isInputKind(kind)) {
            input.setText("");
            input.setEditable(true);
            submit.setEnabled(true);
            input.requestFocusInWindow();
        } else {
            for (java.awt.Component c : buttonRow.getComponents()) {
                c.setEnabled(true);
            }
        }
        waiting = false;
        repaint();
    }

    // MINIGAME_CLOSE · 방 이동 · 게임 오버 · 다시 시작 → 닫기 (닫혀 있으면 아무것도 안 함)
    public void close() {
        if (!isOpen()) {
            return;
        }
        kind = null;
        waiting = false;
        clockTimer.stop();
        setVisible(false);
        onClosed.run();
    }

    public boolean isOpen() {
        return kind != null;
    }

    // 창(게임 창)이 포커스를 잃었을 때 (RunnerGameScreen.releaseKeys) — 누르던 키는 뗀 것으로
    // 안 그러면 Alt+Tab 하는 사이 뗌이 안 와서, 돌아와 처음 누른 키가 "아직 누르는 중"으로 무시됨
    public void releaseKeys() {
        stopKeyHeld = false;
    }

    // 창이 떠 있을 때 RunnerGameScreen.handleKey가 넘겨주는 키. 처리했으면 true (다른 곳으로 안 감)
    // 지금은 타이밍형(스톱워치 · 룰렛)의 멈춤 키만: 왼쪽 Ctrl · Space
    // 누름 · 뗌 · 글자(KEY_TYPED 공백)까지 모두 먹는다 → 채팅칸에 공백이 들어가지 않고, 뗄 때 조사도 안 됨
    // 멈춤은 "누를 때" (뗄 때까지 기다리면 그만큼 늦어짐)
    // 룰렛은 뗐다가 다시 눌러야 다음 칸 (꾹 누르면 KEY_PRESSED가 반복해서 와서 세 칸이 한꺼번에 멈추므로)
    public boolean handleKey(KeyEvent e) {
        // 확인 창 ("○○을 담을까요?"): Enter = 예 (버튼 클릭과 같음)
        if (Protocol.MG_CONFIRM.equals(kind) && e.getKeyCode() == KeyEvent.VK_ENTER) {
            if (e.getID() == KeyEvent.KEY_PRESSED && buttonRow.getComponentCount() > 0) {
                ((ChatPanel.AccentButton) buttonRow.getComponent(0)).doClick();
            }
            return true;    // 채팅칸으로 Enter가 가지 않게
        }
        boolean stopwatch = Protocol.MG_STOPWATCH.equals(kind);
        boolean roulette = Protocol.MG_ROULETTE.equals(kind);
        if (!stopwatch && !roulette) {
            return false;
        }
        boolean stopKey = e.getKeyCode() == KeyEvent.VK_SPACE || e.getKeyChar() == ' '
                || (e.getKeyCode() == KeyEvent.VK_CONTROL && e.getKeyLocation() == KeyEvent.KEY_LOCATION_LEFT);
        if (!stopKey) {
            return false;
        }
        if (e.getID() == KeyEvent.KEY_PRESSED) {
            if (stopwatch) {
                stopClock();
            } else if (!stopKeyHeld) {
                stopKeyHeld = true;
                stopReel();
            }
        } else if (e.getID() == KeyEvent.KEY_RELEASED) {
            stopKeyHeld = false;
        }
        return true;
    }

    // ---------------- 내부 ----------------

    private static boolean isInputKind(String kind) {
        return Protocol.MG_DICTATION.equals(kind) || Protocol.MG_MATH.equals(kind)
                || Protocol.MG_NUMBER.equals(kind);
    }

    private static String inputTitle(String kind) {
        switch (kind) {
            case Protocol.MG_DICTATION: return "받아쓰기 - 문장을 똑같이 입력하세요";
            case Protocol.MG_MATH:      return "계산 - 답을 입력하세요";
            default:                    return "숫자 입력";
        }
    }

    // 입력형 제출 (Enter · 제출 버튼)
    private void submitInput() {
        if (!isOpen() || waiting) {
            return;
        }
        String text = input.getText().strip();
        if (text.isEmpty()) {
            return;
        }
        if (text.length() > Protocol.MAX_ANSWER_LENGTH) {
            text = text.substring(0, Protocol.MAX_ANSWER_LENGTH);
        }
        // 서버가 판정해서 UPDATE · CLOSE · 새 MINIGAME을 보낼 때까지 잠금
        waiting = true;
        input.setEditable(false);
        submit.setEnabled(false);
        answerSender.accept(text);
    }

    // 15ms마다: 스톱워치는 숫자, 룰렛은 칸을 다시 그림
    private void tick() {
        if (Protocol.MG_ROULETTE.equals(kind)) {
            reels.repaint();
        } else {
            showClock();
        }
    }

    // 룰렛 한 칸 멈춤 → ANSWER:칸번호:그림. 세 칸 다 멈추면 서버 결과까지 잠금
    // (7이 아닌 칸이면 서버가 바로 실패 → 창이 닫힘)
    private void stopReel() {
        if (waiting) {
            return;
        }
        String answer = reels.stopNext();
        if (answer == null) {
            return;
        }
        if (reels.isAllStopped()) {
            waiting = true;
            clockTimer.stop();
            hint.setText("판정 중…");
        }
        answerSender.accept(answer);
    }

    // 룰렛 속도 글 → 숫자 (이상하면 기본값)
    private static int parseSpeed(String content) {
        try {
            return Math.max(10, Integer.parseInt(content.strip()));
        } catch (NumberFormatException e) {
            return maze.common.Roulette.DEFAULT_SPEED;
        }
    }

    // 스톱워치 나누는 수 글 → 숫자 (이상하면 기본값)
    private static int parseDivide(String content) {
        try {
            return Math.max(1, Integer.parseInt(content.strip()));
        } catch (NumberFormatException e) {
            return Stopwatch.SLOW_DIVIDE;
        }
    }

    // 스톱워치 숫자 다시 쓰기 (15ms마다)
    private void showClock() {
        clock.setText(Stopwatch.format(Stopwatch.hundredths(System.currentTimeMillis() - clockStart, slowDivide)));
    }

    // 스톱워치 멈춤 → ANSWER:STOP. 키를 꾹 눌러 반복으로 들어와도 waiting으로 한 번만
    // 숫자는 누른 순간 값으로 멈춰 둔다 (서버 결과를 기다리는 동안 계속 올라가면 헷갈림)
    private void stopClock() {
        if (waiting) {
            return;
        }
        waiting = true;
        clockTimer.stop();
        showClock();
        hint.setText("판정 중…");
        answerSender.accept(Protocol.MG_STOP);
    }

    // 폭탄: 아직 안 자른 전선 버튼만 누를 수 있게 (버튼 글 = 전선 색)
    private void enableWires() {
        for (java.awt.Component c : buttonRow.getComponents()) {
            c.setEnabled(!bombView.isCut(((ChatPanel.AccentButton) c).getText()));
        }
    }

    // 선택형 · 확인형 버튼 하나
    private ChatPanel.AccentButton choiceButton(String label, String answer) {
        ChatPanel.AccentButton b = new ChatPanel.AccentButton(label);
        b.addActionListener(e -> {
            if (!isOpen() || waiting) {
                return;
            }
            waiting = true;
            for (java.awt.Component c : buttonRow.getComponents()) {
                c.setEnabled(false);
            }
            answerSender.accept(answer);
        });
        return b;
    }

    // 둥근 어두운 창 + 제목 줄 (CardPanel과 같은 느낌, 제목이 바뀌어서 직접 그림)
    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        int w = getWidth() - 1;
        int h = getHeight() - 1;
        g2.setColor(new Color(0, 0, 0, 120));               // 그림자
        g2.fillRoundRect(3, 4, w - 2, h - 2, ARC, ARC);
        g2.setColor(Theme.PANEL);
        g2.fillRoundRect(0, 0, w, h, ARC, ARC);
        g2.setColor(Theme.PANEL_HEADER);
        g2.fillRoundRect(0, 0, w, HEADER + ARC, ARC, ARC);
        g2.setColor(Theme.PANEL);
        g2.fillRect(1, HEADER, w - 1, ARC);                  // 제목 줄 아래쪽 모서리는 각지게
        g2.setColor(Theme.GOLD);
        g2.drawRoundRect(0, 0, w, h, ARC, ARC);
        g2.setFont(Theme.font(Font.BOLD, 13));
        g2.setColor(Theme.TEXT);
        g2.drawString(title, 14, 20);
        g2.dispose();
    }
}
