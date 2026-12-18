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
    public static final String VIEW_DONE = "VIEW_DONE:";          // VIEW_DONE:0|1 (ROOM 바로 앞. 1 = 관찰자도 미로 화면을 보는 방인데 이미 풀어서 책상 화면 그대로)
    public static final String ROOM = "ROOM:";                    // ROOM:열:행 (전체 지도에서 러너가 있는 방. POS보다 먼저 옴)
    public static final String POS = "POS:";                      // POS:x:y:방향 (러너 위치와 바라보는 방향)
    public static final String HP = "HP:";                        // HP:남은체력
    public static final String GAME_OVER = "GAME_OVER";           // 체력 0
    public static final String GAME_RESET = "GAME_RESET";         // 처음부터 다시 (뒤이어 POS, HP가 온다)
    // 게임 오버 뒤 다시 시작: 러너만 시작 방으로 (가 본 방 · 푼 기믹 · 열린 문은 그대로). 뒤이어 ROOM · POS · HP
    // RESPAWN:열:행 = 그 방(죽은 방, 못 푼 기믹)의 칸을 원래대로 되돌림. RESPAWN: (뒤가 빈칸) = 되돌릴 방 없음
    public static final String RESPAWN = "RESPAWN:";
    // 서버 → 관찰자만: 핸드폰 지도에 방 표시 (가는 길은 안 보이고 그 방 자리만). MAP_MARK:열:행:종류
    // 종류 RELIC = 유물 방 (NPC와 이야기하면 서버가 유물 방마다 보냄 → GameRoom.markRoom)
    // 갈림길 방 표시는 메시지 없이 관찰자가 world.txt를 보고 처음부터 그린다
    public static final String MAP_MARK = "MAP_MARK:";
    public static final String MARK_RELIC = "RELIC";
    public static final String MARK_VISITED = "VISITED";   // 테스트용 (-Dmaze.visited): 가 본 방으로 표시
    public static final String CLEAR = "CLEAR";                   // 출구 도착
    // 방 불 켜기 (스위치 발판)
    // 클라이언트(러너) → 서버 : 스위치 발판 위에서 Ctrl
    public static final String LIGHT_ON = "LIGHT_ON";
    // 서버 → 클라이언트 (둘 다) : 지금 방은 불이 켜져 있음
    //   LIT:1 방금 스위치를 눌러 켬 (어둠이 천천히 걷힘)
    //   LIT:0 켜 둔 방에 다시 들어옴 (ROOM 바로 뒤에 옴, 바로 밝음)
    public static final String LIT = "LIT:";
    // 열쇠 · 기계 · 잠긴 통로 (방마다 하나씩)
    // 클라이언트(러너) → 서버 : 열쇠(K)나 기계(M) 위에서 Ctrl
    public static final String USE = "USE";
    // 서버 → 클라이언트 (둘 다). 바뀔 때, 그리고 그 물건이 있는 방에 들어올 때 ROOM 바로 뒤에 옴
    //   KEY:얻었는지(1/0):방금인지(1/0)    GATE:열렸는지(1/0):방금인지(1/0)
    public static final String KEY = "KEY:";
    public static final String GATE = "GATE:";

    // 화살 함정 방 (서버 → 클라이언트 둘 다). 러너가 그 방에 있는 동안 바뀔 때마다 보냄
    // SHIELDS:0110...  방패 블록마다 1(벽) / 0(바닥). 방 파일을 위 → 아래, 왼쪽 → 오른쪽으로 읽은 순서
    public static final String SHIELDS = "SHIELDS:";
    // ARROWS:x,y,방향,날아가는중;...  방향 D(아래로) / U(위로), 날아가는중 1 / 예고 0. 화살이 없으면 "ARROWS:"
    public static final String ARROWS = "ARROWS:";
    // 관찰자 벽 (gimmick=guard 방)
    // 관찰자 → 서버 : GUARD_CLICK:x:y  (그 칸에 벽을 세우거나 지움. 판정은 서버)
    public static final String GUARD_CLICK = "GUARD_CLICK:";
    // 서버 → 클라이언트 (둘 다) : GUARD:x,y;x,y  지금 세워져 있는 벽 (없으면 "GUARD:")
    public static final String GUARD = "GUARD:";
    // 파이어볼 방 (gimmick=fireball)
    // 관찰자 → 서버 : 왼쪽 Ctrl로 기계 작동 (방의 H · J 블록이 모두 반대로)
    public static final String TOGGLE = "TOGGLE";
    // 서버 → 클라이언트 (둘 다) : TOGGLES:0 / TOGGLES:1  (0: H 올라옴 · J 내려감, 1: 반대)
    //                              TOGGLES:X  번호를 맞혀 블록이 모두 내려감 (더는 바뀌지 않음)
    public static final String TOGGLES = "TOGGLES:";
    // 러너 → 서버 : CODE:입력한번호  (번호 기계 N 위에서)
    public static final String CODE = "CODE:";
    // 서버 → 클라이언트 (둘 다) : CODE_RESULT:OK (파이어볼 멈춤 · 철창 열림) / CODE_RESULT:WRONG (체력 -1)
    public static final String CODE_RESULT = "CODE_RESULT:";
    // 회복 하트 (기믹 방을 풀면 작동시킨 기계 앞에 떨어짐. 러너가 밟고 Ctrl → 체력 +1)
    // 서버 → 클라이언트 (둘 다) : HEART:x:y (지금 방에 하트가 있음. 떨어질 때 · 그 방에 들어올 때)
    //                              HEART:TAKEN (방금 주워서 사라짐)
    // 러너 → 서버 : 하트 위에서 Ctrl은 USE로 보낸다 (열쇠 · 기계와 같음)
    public static final String HEART = "HEART:";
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
    // 서버 → 관찰자만: 현상수배 포스터 그림 (기믹 11번). 그림 = /images/wanted/man번호.png, 0 = 수배자 없음
    // 11번 방에 들어올 때 · 실패로 다시 뽑을 때 보냄. 게임 오버(GAME_RESET) 때는 관찰자가 스스로 0으로
    public static final String WANTED = "WANTED:";                // WANTED:번호
    // 서버 → 둘 다
    public static final String GIMMICK_CLEAR = "GIMMICK_CLEAR";   // 지금 방의 기믹을 풀었음
    public static final String GIMMICK_FAIL = "GIMMICK_FAIL";     // 지금 방의 기믹에 실패함
    // 기믹 제한 시간의 남은 초 (바뀔 때마다). 0이면 표시를 지움 (시간 끝 · 성공 · 실패 · 방을 나감)
    public static final String TIMER = "TIMER:";                  // TIMER:초
    // 러너 미니게임 창 (서버 → 러너만). 답은 ANSWER:내용
    //   MINIGAME:종류:내용  창 열기 (열려 있으면 새 내용으로). 받는 쪽은 split(":", 3) → 내용에 ':'가 있어도 됨
    //   MINIGAME_UPDATE:내용  창은 그대로 내용만 (다음 문제)    MINIGAME_CLOSE  닫기
    public static final String MINIGAME = "MINIGAME:";
    public static final String MINIGAME_UPDATE = "MINIGAME_UPDATE:";
    public static final String MINIGAME_CLOSE = "MINIGAME_CLOSE";
    public static final String MG_DICTATION = "DICTATION";        // 입력형: 받아쓰기. 내용 = 문장
    public static final String MG_MATH = "MATH";                  // 입력형: 계산. 내용 = 문제 (예: 23 × 7)
    public static final String MG_NUMBER = "NUMBER";              // 입력형: 숫자. 내용 = 안내 글
    public static final String MG_CHOICE = "CHOICE";              // 선택형: 내용 = 질문|선택1|선택2… → ANSWER:번호(1부터)
    public static final String MG_CONFIRM = "CONFIRM";            // 확인형: 내용 = 질문 → ANSWER:YES / NO
    public static final String MG_YES = "YES";
    public static final String MG_NO = "NO";
    public static final String MG_STOPWATCH = "STOPWATCH";        // 타이밍형: 10.00초 맞추기. 내용 = 안내 글 → ANSWER:STOP
                                                                  //   MINIGAME_UPDATE:나누는 수 → 9초 뒤 더 느리게 (해킹, Stopwatch.ASSIST_DIVIDE)
    public static final String MG_STOP = "STOP";
    public static final String MG_ROULETTE = "ROULETTE";          // 타이밍형: 룰렛 777. 내용 = 1배 속도(ms) → ANSWER:칸번호:그림 (1부터)
                                                                  //   MINIGAME_UPDATE:속도 → 안 멈춘 칸 속도만 바뀜 (해킹)
    public static final String MG_BOMB = "BOMB";                  // 선택형: 폭탄 (13번). 내용 = 전구 모양|전구 색|자른 전선,자른 전선… → ANSWER:전선 색
                                                                  //   MINIGAME_UPDATE도 같은 모양 (전선을 하나 자를 때마다 새 전구)
    public static final String[] BOMB_SHAPES = { "네모", "원", "타원" };
    public static final String[] BOMB_COLORS = { "빨강", "주황", "노랑", "초록", "파랑" };   // 전구 색 = 전선 색
    // 색 바닥 (서버 → 러너, 5번 동물 색 바닥): COLORS:줄0:줄1:… 줄마다 칸 하나에 숫자 한 글자
    //   0 색 없음 · 1 빨강 · 2 파랑 · 3 초록 · 4 검정 · 5 흰색.  "COLORS:"만 오면 색을 모두 지움
    public static final String COLORS = "COLORS:";
    public static final String[] FLOOR_COLOR_NAMES = { "", "빨강", "파랑", "초록", "검정", "흰색" };
    // 관찰자 → 서버: 관찰자가 지금 방 기믹에 직접 입력 (부품 ⑥). 지금은 카드 짝 맞추기만 씀
    public static final String OBS = "OBS:";                      // OBS:내용 (예: OBS:CARD:3)
    public static final int MAX_OBS_LENGTH = 100;
    // 카드 짝 맞추기 (서버 → 둘 다): 카드판 전체 상태를 한 번에. 상태가 바뀔 때마다 다시 보냄
    //   CARD:차례:카드10장:남은기회   카드는 ','로 나눔, 뒷면은 ?   (예: CARD:RUNNER:사과,?,?,포도,…:3)
    //   차례: SHOW 외우는 중 · RUNNER · OBSERVER · WAIT 틀린 두 장을 보여 주는 중 · DONE 다 맞춤
    //   "CARD:"만 오면 카드판을 지움 (클라이언트가 방을 옮길 때 스스로 지우므로 서버는 보내지 않음)
    public static final String CARD = "CARD:";
    public static final String CARD_PICK = "CARD:";               // OBS:CARD:번호 (0~9, 방의 C 칸을 위에서부터 줄 순서로)
    public static final String CARD_SHOW = "SHOW";
    public static final String CARD_WAIT = "WAIT";
    public static final String CARD_DONE = "DONE";
    public static final String CARD_BACK = "?";
    public static final String[] CARD_FRUITS = { "사과", "바나나", "포도", "딸기", "수박" };
    // 서버 → 러너만: 물건 줍기 가게의 물건 (기믹 12번)
    //   SHOP:물건,물건,,물건…   방의 U 칸을 위에서부터 줄 순서로, 빈칸 = 이미 담음 (예: SHOP:가위,,우산,시계,…)
    //   "SHOP:"만 오면 지움 (클라이언트가 방을 옮길 때 스스로 지우므로 서버는 보내지 않음)
    public static final String SHOP = "SHOP:";
    // 지금 방의 칸 하나가 바뀜 (문 열림 등). 좌표는 지금 방 기준, 글자는 MazeMap의 칸 글자
    // 바뀐 칸이 있는 방에 다시 들어오면 ROOM 바로 뒤에 다시 보낸다
    public static final String TILE = "TILE:";                    // TILE:x:y:글자
    // 서버 → 둘 다: 러너의 소지품 (주운 순서, 쉼표로). 예: ITEMS:key_silver,relic_mystic   "ITEMS:" = 빈 소지품
    public static final String ITEMS = "ITEMS:";
    // 서버 → 둘 다: 지금 방 포탈이 켜졌는지 (포탈 방에 들어올 때 · 켤 때). PORTAL:0 / PORTAL:1
    public static final String PORTAL = "PORTAL:";
    // 서버 → 둘 다: 레이저 방 상태. LASER:쏘는번호판0,…(발사기 위에서부터, 번호판 순서 0~):풀었으면1/아니면0
    public static final String LASER = "LASER:";
    // 서버 → 둘 다: 러너를 잠깐 멈춤 (길 찾기 방에 들어올 때). HOLD:밀리초. 그동안 서버도 이동을 받지 않음
    public static final String HOLD = "HOLD:";
    // 서버 → 러너만: 지금 방 전체를 n초 동안 보여 준 뒤, 그 방에서는 시야를 아주 좁게 (기억 가시방)
    // 보여 주는 동안 이동은 서버가 막는다. 기믹을 풀면(GIMMICK_CLEAR) · 방을 옮기면(ROOM) 시야가 원래대로
    public static final String PREVIEW = "PREVIEW:";              // PREVIEW:초
    // 서버 → 러너만: 어두운 방(PREVIEW 뒤)에서 보이는 범위를 n칸 넓힘 (해킹 도움). 방을 옮기면 원래대로
    public static final String SIGHT = "SIGHT:";                  // SIGHT:칸

    // 관찰자 도움 (해킹). 러너 혼자 푸는 기믹(B)에만, 기믹당 1번
    // 서버 → 관찰자 : 지금 방 기믹에 도움을 쓸 수 있음 (핸드폰이 빛남) / 더는 못 씀 (방 이동 · 풀림 · 썼음)
    public static final String ASSIST_READY = "ASSIST_READY:";    // ASSIST_READY:HACK
    public static final String HACK = "HACK";
    public static final String ASSIST_END = "ASSIST_END";
    // 관찰자 → 서버 : 해킹 결과 (판정은 관찰자 클라이언트)
    public static final String ASSIST = "ASSIST:";                // ASSIST:OK 또는 ASSIST:FAIL
    public static final String ASSIST_OK = "OK";
    public static final String ASSIST_FAIL = "FAIL";
    // 서버 → 둘 다 : 도움 효과 안내 (채팅에 한 줄)
    public static final String ASSIST_EFFECT = "ASSIST_EFFECT:";  // ASSIST_EFFECT:설명

    // 방향
    public static final String UP = "UP";
    public static final String DOWN = "DOWN";
    public static final String LEFT = "LEFT";
    public static final String RIGHT = "RIGHT";

    // 부딪힌 대상
    public static final String WALL = "WALL";
    public static final String OBSTACLE = "OBSTACLE";
    public static final String ARROW = "ARROW";                   // BUMP:ARROW 화살 · 파이어볼에 맞음
    public static final String WRONG = "WRONG";                   // BUMP:WRONG 번호를 틀림

    public static final int MAX_HP = 5;                           // 러너 최대 체력
    public static final String FIRST_MAP = "/maps/map1.txt";      // 시작 맵
    public static final long RESET_DELAY_MS = 3000;               // 게임 오버 후 다시 시작까지
    public static final long HIT_COOLDOWN_MS = 1000;              // 장애물에 부딪힌 뒤 무적 시간

    private Protocol() {
    }
}
