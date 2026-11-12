package maze.client;

import java.awt.BorderLayout;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;

import maze.common.Protocol;

// 채팅 화면 (채팅 로그 + 입력창 + 전송 버튼)
// 러너 / 관찰자 화면 어디에든 붙일 수 있도록 독립된 패널로 구성
public class ChatPanel extends JPanel {

    private static final long serialVersionUID = 1L;

    private JTextArea chatArea;
    private JTextField txtInput;
    private JButton btnSend;

    private NetworkClient network;


    public ChatPanel(NetworkClient network) {

        this.network = network;

        setLayout(new BorderLayout(5, 5));
        setBorder(BorderFactory.createTitledBorder("채팅"));


        // 채팅 로그
        chatArea = new JTextArea();
        chatArea.setEditable(false);
        chatArea.setLineWrap(true);       // 긴 문장은 줄바꿈
        chatArea.setFocusable(false);     // 클릭해도 입력창 포커스 유지

        JScrollPane scrollPane = new JScrollPane(chatArea);
        add(scrollPane, BorderLayout.CENTER);


        // 입력창 + 전송 버튼
        JPanel inputPanel = new JPanel(new BorderLayout(5, 0));

        txtInput = new JTextField();
        btnSend = new JButton("전송");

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
    public void appendChat(String sender, String text) {

        appendLine(sender + " " + text);
    }


    // 시스템 안내 문구 추가
    public void appendSystem(String text) {

        appendLine("* " + text);
    }


    private void appendLine(String line) {

        chatArea.append(line + "\n");

        // 새 메시지가 오면 맨 아래로 스크롤
        chatArea.setCaretPosition(chatArea.getDocument().getLength());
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
}
