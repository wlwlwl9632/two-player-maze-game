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

    // 미로 이동 · 체력
    // 클라이언트(러너) → 서버
    public static final String MOVE = "MOVE:";                    // MOVE:방향
    // 서버 → 클라이언트 (둘 다)
    public static final String ROOM = "ROOM:";                    // ROOM:열:행 (전체 지도에서 러너가 있는 방. POS보다 먼저 옴)
    public static final String POS = "POS:";                      // POS:x:y:방향 (러너 위치와 바라보는 방향)
    public static final String HP = "HP:";                        // HP:남은체력
    public static final String GAME_OVER = "GAME_OVER";           // 체력 0
    public static final String GAME_RESET = "GAME_RESET";         // 처음부터 다시 (뒤이어 POS, HP가 온다)
    public static final String CLEAR = "CLEAR";                   // 출구 도착
    // 서버 → 러너
    public static final String BUMP = "BUMP:";                    // BUMP:WALL 또는 BUMP:OBSTACLE
    // 서버 → 관찰자
    // 러너 주변 1칸 중 새로 밝혀진 칸 (한 칸에 한 번만, POS보다 먼저 보냄)
    public static final String EXPLORED = "EXPLORED:";            // EXPLORED:x:y

    // 기믹
    // 클라이언트(러너) → 서버
    // 왼쪽 Ctrl로 조사. 좌표는 보내지 않는다 (서버가 아는 러너 위치 · 방향으로 판정)
    public static final String INSPECT = "INSPECT";
    // 러너가 기믹에 답을 입력 (받아쓰기 문장, 쪽지 계산 답 등)
    public static final String ANSWER = "ANSWER:";                // ANSWER:내용
    public static final int MAX_ANSWER_LENGTH = 100;              // 답 최대 글자 수
    // 서버 → 러너만 (관찰자에게 보내면 안 되는 단서. 판마다 바뀌는 정답이 들어갈 수 있다)
    // 이름에는 ':'를 쓰지 않는다 (서버가 공백으로 바꿔 보냄). 내용에는 ':'가 있어도 된다 (받는 쪽에서 3조각으로 나눔)
    public static final String CLUE = "CLUE:";                    // CLUE:이름:내용
    // 서버 → 둘 다
    public static final String GIMMICK_CLEAR = "GIMMICK_CLEAR";   // 지금 방의 기믹을 풀었음
    public static final String GIMMICK_FAIL = "GIMMICK_FAIL";     // 지금 방의 기믹에 실패함
    // 지금 방의 칸 하나가 바뀜 (문 열림 등). 좌표는 지금 방 기준, 글자는 MazeMap의 칸 글자
    // 바뀐 칸이 있는 방에 다시 들어오면 ROOM 바로 뒤에 다시 보낸다
    public static final String TILE = "TILE:";                    // TILE:x:y:글자
    // 서버 → 러너만: 지금 방 전체를 n초 동안 보여 준 뒤, 그 방에서는 시야를 아주 좁게 (기억 가시방)
    // 보여 주는 동안 이동은 서버가 막는다. 기믹을 풀면(GIMMICK_CLEAR) · 방을 옮기면(ROOM) 시야가 원래대로
    public static final String PREVIEW = "PREVIEW:";              // PREVIEW:초

    // 방향
    public static final String UP = "UP";
    public static final String DOWN = "DOWN";
    public static final String LEFT = "LEFT";
    public static final String RIGHT = "RIGHT";

    // 부딪힌 대상
    public static final String WALL = "WALL";
    public static final String OBSTACLE = "OBSTACLE";

    public static final int MAX_HP = 3;                           // 러너 최대 체력
    public static final String FIRST_MAP = "/maps/map1.txt";      // 시작 맵
    public static final long RESET_DELAY_MS = 3000;               // 게임 오버 후 다시 시작까지
    public static final long HIT_COOLDOWN_MS = 1000;              // 장애물에 부딪힌 뒤 무적 시간

    private Protocol() {
    }
}
