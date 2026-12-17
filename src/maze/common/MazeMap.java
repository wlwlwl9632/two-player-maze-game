package maze.common;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

// 맵 파일(src/maps/*.txt)을 읽어 칸 정보를 보관
// 서버(이동 판정)와 클라이언트(화면 그리기)가 같은 파일을 함께 사용한다
public class MazeMap {

    // 맵 최대 크기
    public static final int MAX_WIDTH = 18;
    public static final int MAX_HEIGHT = 14;

    // 칸 종류
    public static final char WALL = '#';
    public static final char FLOOR = '.';
    public static final char START = 'S';
    public static final char PASSAGE = 'P';
    public static final char VORTEX = 'V';
    public static final char OBSTACLE = 'X';
    public static final char EXIT = 'E';
    public static final char SHIELD = 'B';      // 방패 블록 (화살 함정 방. 박자에 맞춰 바닥 ↔ 벽. 벽일 때는 못 지나감)
    public static final char SWITCH = 'W';      // 스위치 발판 (밟고 Ctrl을 누르면 방에 불이 켜짐. 바닥과 같이 걸을 수 있음)
    public static final char KEY = 'K';         // 열쇠 (밟고 Ctrl → 얻음. 바닥처럼 걸을 수 있음)
    public static final char MACHINE = 'M';     // 기계 (열쇠를 가진 채 밟고 Ctrl → 같은 방의 문(G)이 열림)
    public static final char GATE = 'G';        // 잠긴 통로 (기계로 열기 전에는 벽처럼 막힘. 열리면 통로 P와 같음)
    // 파이어볼 방 (gimmick=fireball)
    public static final char TOGGLE_A = 'H';    // 관찰자 기계 블록: 처음엔 올라와 있음. 관찰자가 Ctrl을 누를 때마다 내려옴 ↔ 올라옴
    public static final char TOGGLE_B = 'J';    // 관찰자 기계 블록: 처음엔 내려가 있음. H와 반대로 움직임
    public static final char CODE_MACHINE = 'N'; // 번호 기계 (러너가 Ctrl → 번호 입력. 맞으면 파이어볼이 멈추고 철창이 열림)
    // 문양 (바닥에 그려진 모양. 조사하면 단서에 추가. 바닥처럼 걸을 수 있음)
    public static final char GLYPH_TRIANGLE = 't';
    public static final char GLYPH_SQUARE = 's';
    public static final char GLYPH_CIRCLE = 'o';
    public static final char GLYPH_CROSS = 'x';
    public static final char GLYPH_STAR = 'r';
    public static final char DOOR = 'D';     // 닫힌 문 (벽처럼 막힘. 기믹을 풀면 서버가 TILE로 바닥으로 바꿈)
    public static final char LEVER = 'L';    // 레버 (바닥처럼 지나감. 그 칸에서 조사하면 기믹이 판정)
    public static final char DEVICE = 'Q';   // 기믹 장치 (바닥처럼 지나감. 그 칸에서 조사하면 미니게임 창이 열림. 받아쓰기 · 곱셈 등)
    public static final char NOTE = '?';     // 쪽지 자리 (바닥처럼 지나감. 조사하면 기믹이 쪽지 내용을 단서로. 쪽지 계산)
    public static final char CARD = 'C';     // 카드 자리 (바닥처럼 지나감. 조사하면 그 카드를 뒤집음. 카드 짝 맞추기)
    public static final char DOLL = 'I';     // 인형 (거짓말하는 인형 기믹이 이동을 막음. 배경 그림은 바닥, 인형은 러너 화면이 그 위에 그림)
    public static final char ALTAR = 'A';    // 제단 (바닥처럼 지나감. 인형 바로 아래. 여기 서서 조사 = 그 인형과 상호작용)
    public static final char ITEM_SPOT = 'U'; // 물건 자리 (물건 줍기 기믹. 바닥처럼 지나감. 물건 이름은 서버가 SHOP으로 보냄)
    public static final char COUNTER = 'T';   // 계산대 (물건 줍기 기믹. 바닥처럼 지나감. 여기 서서 조사 = 계산)
    public static final char MAN_SPOT = 'F';  // 남자 자리 (수상한 남자 기믹. 서버가 TILE로 그림 번호 '1'~'4'로 바꿔 세움. 지나갈 수 없음)
    // 소지품 · 아이템 문 · 비석 · 포탈 (최정혁)
    public static final char PICKUP = 'Y';     // 주울 수 있는 물건 (방 파일 item=이름. 밟고 Ctrl → 소지품. 주우면 바닥으로 바뀜)
    public static final char LOCKED = 'Z';     // 아이템 문 (방 가장자리 통로 자리. door_need=아이템,… 을 가지고 문을 보고 Ctrl → 열림)
    public static final char UNLOCKED = 'z';   // 열린 아이템 문 (통로처럼 지나감)
    public static final char STELE = 'R';      // 비석 (지나갈 수 없음. 보고 Ctrl → 가진 유물 수에 따라 대사 · 밝기)
    public static final char LASER = 'e';      // 레이저 발사기 (지나갈 수 없음. 보고 Ctrl → 쏘는 번호판을 한 칸 아래로. laser_colors=색,… 위에서부터)
    public static final char LASER_PLATE = 'n'; // 레이저 번호판 (지나갈 수 없음. laser_numbers=번호,… 위에서부터)
    public static final char KEY_DEVICE = 'k'; // 열쇠 장치 (지나갈 수 없음. 레이저를 다 맞추면 불이 초록으로, laser_key_at=x,y 칸에 item= 물건이 나옴)
    public static final char SAFE_PATH = 'h';  // 숨은 길 (safe_path 방. 바닥처럼 걸음. 관찰자 화면에만 보임. 이 방에서 바닥 '.'을 밟으면 체력 -1, 입구로)
    public static final char LETTER = 'l';     // 편지 (바닥처럼 걸음. 밟거나 보고 Ctrl → 방 파일 letter_text= 글을 읽음)
    public static final char PAINTED = 'q';    // 칠한 바닥 (paint 방. 바닥에 서서 Ctrl → 주황색 ↔ 다시 Ctrl → 바닥. 바닥처럼 걸음)
    public static final char PORTAL = 'O';     // 포탈 (2x3칸. portal_to=열,행. 신비한 유물로 Ctrl → 활성화, 밟으면 이동)

    public static boolean isGlyph(char t) {
        return t == GLYPH_TRIANGLE || t == GLYPH_SQUARE || t == GLYPH_CIRCLE
                || t == GLYPH_CROSS || t == GLYPH_STAR;
    }

    private final char[][] tiles;   // tiles[y][x]. 기믹이 setTile로 바꿀 수 있다
    private final char[][] original; // 파일에서 읽은 그대로 (restoreTiles로 되돌릴 때)
    private final int width;
    private final int height;
    private final int startX;
    private final int startY;
    private final String imagePath;
    private final String name;      // 맵 파일 경로 (방을 구분하는 이름)
    // 방 설정 (방 파일의 "이름=값" 줄. 예: gimmick=arrows, arrow_every=300)
    private final Map<String, String> props = new HashMap<>();
    private final String gimmickName; // 이 방의 기믹 이름 (gimmick= 줄, 없으면 null)

    private MazeMap(String name, char[][] tiles, int startX, int startY,
            String imagePath, String gimmickName) {
        this.name = name;
        this.tiles = tiles;
        // 원래 칸을 따로 복사해 둔다 (같은 배열을 가리키면 setTile이 원본까지 바꿔 버림)
        this.original = new char[tiles.length][];
        for (int y = 0; y < tiles.length; y++) {
            this.original[y] = tiles[y].clone();
        }
        this.height = tiles.length;
        this.width = tiles[0].length;
        this.startX = startX;
        this.startY = startY;
        this.imagePath = imagePath;
        this.gimmickName = gimmickName;
    }

    // 클래스패스에서 맵 파일 읽기 (예: "/maps/map1.txt")
    public static MazeMap load(String resourcePath) throws IOException {
        InputStream in = MazeMap.class.getResourceAsStream(resourcePath);
        if (in == null) {
            throw new IOException("맵 파일을 찾을 수 없습니다: " + resourcePath);
        }

        String imagePath = null;
        Map<String, String> props = new HashMap<>();
        String gimmickName = null;
        List<String> rows = new ArrayList<>();
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(in, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                line = line.strip();
                // 빈 줄, 주석은 건너뜀
                if (line.isEmpty() || line.startsWith("//")) {
                    continue;
                }
                if (line.startsWith("image=")) {
                    imagePath = line.substring("image=".length()).trim();
                    continue;
                }
                // 기믹 이름 (예: gimmick=test). 칸 줄로 읽히지 않도록 rows.add보다 먼저 거른다
                if (line.startsWith("gimmick=")) {
                    gimmickName = line.substring("gimmick=".length()).trim();
                }
                // 방 설정 줄 (칸 줄에는 '='가 없다). gimmick= 도 여기에 함께 들어간다
                int eq = line.indexOf('=');
                if (eq > 0) {
                    props.put(line.substring(0, eq).trim(), line.substring(eq + 1).trim());
                    continue;
                }
                rows.add(line);
            }
        }

        if (rows.isEmpty()) {
            throw new IOException("맵에 칸 정보가 없습니다: " + resourcePath);
        }
        int height = rows.size();
        int width = rows.get(0).length();
        if (width > MAX_WIDTH || height > MAX_HEIGHT) {
            throw new IOException("맵이 최대 크기(" + MAX_WIDTH + "x" + MAX_HEIGHT
                    + ")보다 큽니다: " + width + "x" + height);
        }

        char[][] tiles = new char[height][];
        int startX = -1;
        int startY = -1;
        for (int y = 0; y < height; y++) {
            String row = rows.get(y);
            if (row.length() != width) {
                throw new IOException((y + 1) + "번째 줄의 길이가 다릅니다: " + row);
            }
            tiles[y] = row.toCharArray();
            for (int x = 0; x < width; x++) {
                if (tiles[y][x] == START) {
                    startX = x;
                    startY = y;
                }
            }
        }
        // 시작 위치(S)는 시작 방에만 있다. 다른 방은 없어도 된다 (getStartX() == -1)
        MazeMap map = new MazeMap(resourcePath, tiles, startX, startY, imagePath, gimmickName);
        map.props.putAll(props);
        return map;
    }

    // 맵 밖은 벽으로 취급
    public char getTile(int x, int y) {
        if (x < 0 || y < 0 || x >= width || y >= height) {
            return WALL;
        }
        return tiles[y][x];
    }

    // 걸어서 들어갈 수 있는 칸인지
    public boolean isWalkable(int x, int y) {
        char t = getTile(x, y);
        return t != WALL && t != OBSTACLE && t != DOOR && t != STELE
                && t != LASER && t != LASER_PLATE && t != KEY_DEVICE;
    }

    // ---------------- 칸 바꾸기 (기믹: 문 열기, 가시 솟기 등) ----------------
    // 주의: World가 방을 캐시해서 같은 객체를 계속 쓰므로, 바꾼 칸은 restoreTiles() 전까지 남는다
    // 주의: 러너 배경 그림(RoomImages)은 처음 그린 그림을 캐시한다. 그래서 벽(#) · 통로(P)로 바꾸거나
    //       벽 · 통로를 다른 것으로 바꾸면 그림이 안 바뀐다. 바닥 계열 글자(. D X E 등)끼리만 바꾼다

    // (x, y) 칸을 c로 바꿈. 맵 밖이면 아무것도 안 함
    public void setTile(int x, int y, char c) {
        if (x < 0 || y < 0 || x >= width || y >= height) {
            return;
        }
        tiles[y][x] = c;
    }

    // 파일에서 읽었을 때의 칸 (바뀌었는지 비교할 때)
    public char getOriginalTile(int x, int y) {
        if (x < 0 || y < 0 || x >= width || y >= height) {
            return WALL;
        }
        return original[y][x];
    }

    // 바꾼 칸을 모두 파일에서 읽은 그대로 되돌림 (게임을 처음부터 다시 할 때)
    public void restoreTiles() {
        for (int y = 0; y < height; y++) {
            System.arraycopy(original[y], 0, tiles[y], 0, width);
        }
    }

    public int getWidth() {
        return width;
    }

    public int getHeight() {
        return height;
    }

    public int getStartX() {
        return startX;
    }

    public int getStartY() {
        return startY;
    }

    // 맵 파일 경로 (예: "/maps/room_1_2.txt")
    public String getName() {
        return name;
    }

    // 시작 위치(S)가 있는 방인지
    public boolean hasStart() {
        return startX >= 0;
    }

    // 방 설정 값 (없으면 def)
    public String getProp(String key, String def) {
        String v = props.get(key);
        return (v != null) ? v : def;
    }

    public int getIntProp(String key, int def) {
        try {
            return Integer.parseInt(getProp(key, String.valueOf(def)));
        } catch (NumberFormatException e) {
            return def;
        }
    }

    // 배경 그림 경로 (없으면 null. 그림이 없는 방은 칸 그림을 이어 붙여 그린다)
    public String getImagePath() {
        return imagePath;
    }

    // 이 방의 기믹 이름 (기믹이 없는 방이면 null)
    public String getGimmickName() {
        return gimmickName;
    }
}
