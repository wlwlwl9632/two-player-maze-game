package maze.common;

// 서버와 클라이언트가 함께 사용하는 통신 규칙
public class Protocol {

    // 서버 접속 포트
    public static final int PORT = 30000;


    // 역할
    public static final String NONE = "NONE";
    public static final String RUNNER = "RUNNER";
    public static final String OBSERVER = "OBSERVER";


    // 서버 → 클라이언트 메시지
    public static final String PLAYER = "PLAYER:";                // PLAYER:번호
    public static final String ROLE_STATE = "ROLE_STATE:";        // ROLE_STATE:역할1:역할2
    public static final String ROLE_REJECTED = "ROLE_REJECTED:";  // ROLE_REJECTED:사유
    public static final String GAME_START = "GAME_START";
    public static final String OPPONENT_DISCONNECTED = "OPPONENT_DISCONNECTED";


    // 클라이언트 → 서버 메시지
    public static final String ROLE_SELECT = "ROLE_SELECT:";      // ROLE_SELECT:역할


    // 채팅 (양방향)
    // 클라이언트 → 서버 : CHAT:내용
    // 서버 → 클라이언트 : CHAT:보낸사람역할:내용 (역할은 서버가 붙임)
    public static final String CHAT = "CHAT:";
    public static final int MAX_CHAT_LENGTH = 200;                // 채팅 최대 글자 수


    private Protocol() {
    }
}
