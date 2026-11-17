package maze.client;

import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextField;
import javax.swing.JTextPane;
import javax.swing.text.BadLocationException;
import javax.swing.text.SimpleAttributeSet;
import javax.swing.text.StyleConstants;
import javax.swing.text.StyledDocument;

import maze.common.Protocol;

// 채팅 화면 (채팅 로그 + 입력창 + 전송 버튼)
// 러너 / 관찰자 화면 어디에든 붙일 수 있도록 독립된 패널로 구성
public class ChatPanel extends CardPanel {

    private static final long serialVersionUID = 1L;
    private JTextPane chatArea;
    private StyledDocument doc;
    private JTextField txtInput;
    private JButton btnSend;
    private NetworkClient network;

    public ChatPanel(NetworkClient network) {
        super("채팅");
        this.network = network;

        // 채팅 로그 (보낸 사람 이름마다 색을 다르게 하려고 JTextPane 사용)
        chatArea = new JTextPane();
        chatArea.setEditable(false);
        chatArea.setFocusable(false);     // 클릭해도 입력창 포커스 유지
        chatArea.setOpaque(false);
        chatArea.setFont(Theme.font(Font.PLAIN, 13));
        chatArea.setForeground(Theme.TEXT);
        chatArea.setBorder(BorderFactory.createEmptyBorder(0, 2, 0, 2));
        doc = chatArea.getStyledDocument();

        JScrollPane scrollPane = new JScrollPane(chatArea);
        Theme.styleScrollPane(scrollPane, Theme.PANEL);
        scrollPane.setOpaque(false);
        scrollPane.getViewport().setOpaque(false);
        add(scrollPane, BorderLayout.CENTER);

        // 입력창 + 전송 버튼
        JPanel inputPanel = Theme.clear(new JPanel(new BorderLayout(8, 0)));
        inputPanel.setBorder(BorderFactory.createEmptyBorder(10, 0, 0, 0));

        txtInput = new JTextField();
        txtInput.setFont(Theme.font(Font.PLAIN, 13));
        txtInput.setBackground(Theme.FIELD);
        txtInput.setForeground(Theme.TEXT);
        txtInput.setCaretColor(Theme.TEXT);
        txtInput.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(Theme.PANEL_BORDER),
                BorderFactory.createEmptyBorder(6, 10, 6, 10)));

        btnSend = new AccentButton("전송");

        inputPanel.add(txtInput, BorderLayout.CENTER);
        inputPanel.add(btnSend, BorderLayout.EAST);

        add(inputPanel, BorderLayout.SOUTH);

        // 전송 버튼 클릭과 입력창 Enter 를 같은 동작으로 처리
        SendAction action = new SendAction();

        btnSend.addActionListener(action);
        txtInput.addActionListener(action);
    }

    // 전송 버튼 또는 Enter 입력 시 서버로 채팅 전송
    class SendAction implements ActionListener {
        @Override
        public void actionPerformed(ActionEvent e) {
            String text = txtInput.getText().trim();
            // 빈 메시지는 보내지 않음
            if (text.isEmpty()) {
                return;
            }
            // 내용만 보내고, 보낸 사람의 역할은 서버가 붙임
            network.send(Protocol.CHAT + text);
            // 보내고 나면 입력창 비우고 다시 입력할 수 있게 포커스 이동
            txtInput.setText("");
            txtInput.requestFocus();
        }
    }

    // 채팅 한 줄 추가
    // senderRole : 서버가 붙여 준 역할, mine : 내가 보낸 메시지인지
    public void appendChat(String senderRole, boolean mine, String text) {
        String label;
        Color color;
        if (senderRole.equals(Protocol.RUNNER)) {
            label = "[러너]";
            color = Theme.RUNNER_COLOR;
        } else if (senderRole.equals(Protocol.OBSERVER)) {
            label = "[관찰자]";
            color = Theme.OBSERVER_COLOR;
        } else {
            label = "[" + senderRole + "]";
            color = Theme.TEXT_DIM;
        }
        appendStyled(label, color, false);
        if (mine) {
            appendStyled("(나)", Theme.TEXT_DIM, false);
        }
        appendStyled(" " + text + "\n", Theme.TEXT, true);
    }

    // 시스템 안내 문구 추가
    public void appendSystem(String text) {
        appendStyled("* " + text + "\n", Theme.SYSTEM_COLOR, false);
    }

    private void appendStyled(String str, Color color, boolean bold) {
        SimpleAttributeSet attr = new SimpleAttributeSet();
        StyleConstants.setForeground(attr, color);
        StyleConstants.setBold(attr, bold);
        try {
            doc.insertString(doc.getLength(), str, attr);
        } catch (BadLocationException e) {
            e.printStackTrace();
        }
        // 새 메시지가 오면 맨 아래로 스크롤
        chatArea.setCaretPosition(doc.getLength());
    }

    // 입력 가능 여부 설정 (연결이 끊기면 입력 막기)
    public void setInputEnabled(boolean enabled) {
        txtInput.setEnabled(enabled);
        btnSend.setEnabled(enabled);
    }

    // 입력창에 커서 두기
    public void focusInput() {
        txtInput.requestFocusInWindow();
    }

    // 입력창에 커서가 있는지 (조사 키 E 처리 등에서 사용)
    public boolean isInputFocused() {
        return txtInput.isFocusOwner();
    }

    // 보라색 둥근 버튼
    static class AccentButton extends JButton {
        private static final long serialVersionUID = 1L;

        AccentButton(String text) {
            super(text);
            setFont(Theme.font(Font.BOLD, 13));
            setForeground(Color.WHITE);
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setFocusable(false);
            setCursor(new Cursor(Cursor.HAND_CURSOR));
            setBorder(BorderFactory.createEmptyBorder(6, 16, 6, 16));
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            Color fill = !isEnabled() ? Theme.PANEL_BORDER
                    : getModel().isPressed() ? Theme.ACCENT.darker()
                    : getModel().isRollover() ? Theme.ACCENT.brighter()
                    : Theme.ACCENT;
            g2.setColor(fill);
            g2.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 6, 6);
            g2.setStroke(new BasicStroke(1f));
            g2.dispose();
            super.paintComponent(g);
        }
    }
}
