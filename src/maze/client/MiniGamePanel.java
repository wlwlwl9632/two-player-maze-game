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

import maze.common.Protocol;

// 러너 미니게임 창 (지형주, 공통 부품 ③). 러너 미로 화면 가운데에 겹쳐 뜬다
// 서버가 MINIGAME:종류:내용으로 열고, MINIGAME_UPDATE:내용으로 내용만 바꾸고, MINIGAME_CLOSE로 닫는다
// 러너의 답은 기존 ANSWER:내용으로 보낸다 (판정은 서버)
//
// 종류
//   입력형  DICTATION(받아쓰기) · MATH(곱셈) · NUMBER(숫자)  내용 = 문제 글      → ANSWER:입력한 글
//   선택형  CHOICE   내용 = 질문|선택1|선택2…                                    → ANSWER:번호 (1부터)
//   확인형  CONFIRM  내용 = 질문                                                 → ANSWER:YES / ANSWER:NO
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

        // Esc: 선택형 · 확인형만 닫힘 (서버에는 안 보냄, 다시 조사하면 다시 열림)
        // 입력형은 서버의 제한 시간이 흐르고 있어서 러너가 닫지 못하게 한다
        getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW)
                .put(KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), "closeMiniGame");
        getActionMap().put("closeMiniGame", new AbstractAction() {
            private static final long serialVersionUID = 1L;

            @Override
            public void actionPerformed(ActionEvent e) {
                if (isOpen() && !isInputKind(kind)) {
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
        remove(inputRow);
        remove(buttonRow);
        remove(hint);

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
            hint.setText("Esc: 닫기");
            add(hint, BorderLayout.NORTH);
        } else {
            // 아직 만들지 않은 종류 (타이밍형 등): 창을 열지 않는다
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
        setVisible(false);
        onClosed.run();
    }

    public boolean isOpen() {
        return kind != null;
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
