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
    public static final char SWITCH = 'L';
    public static final char KEY = 'K';         // 열쇠 (밟고 Ctrl → 얻음. 바닥처럼 걸을 수 있음)
    public static final char MACHINE = 'M';     // 기계 (열쇠를 가진 채 밟고 Ctrl → 같은 방의 문(G)이 열림)
    public static final char GATE = 'G';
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

    public static boolean isGlyph(char t) {
        return t == GLYPH_TRIANGLE || t == GLYPH_SQUARE || t == GLYPH_CIRCLE
                || t == GLYPH_CROSS || t == GLYPH_STAR;
    }        // 잠긴 통로 (기계로 열기 전에는 벽처럼 막힘. 열리면 통로 P와 같음)      // 스위치 발판 (밟고 Ctrl을 누르면 방에 불이 켜짐. 바닥과 같이 걸을 수 있음)

    private final char[][] tiles;   // tiles[y][x]
    private final int width;
    private final int height;
    private final int startX;
    private final int startY;
    private final String imagePath;
    private final String name;      // 맵 파일 경로 (방을 구분하는 이름)
    // 방 설정 (방 파일의 "이름=값" 줄. 예: gimmick=arrows)
    private final Map<String, String> props = new HashMap<>();

    private MazeMap(String name, char[][] tiles, int startX, int startY, String imagePath) {
        this.name = name;
        this.tiles = tiles;
        this.height = tiles.length;
        this.width = tiles[0].length;
        this.startX = startX;
        this.startY = startY;
        this.imagePath = imagePath;
    }

    // 클래스패스에서 맵 파일 읽기 (예: "/maps/map1.txt")
    public static MazeMap load(String resourcePath) throws IOException {
        InputStream in = MazeMap.class.getResourceAsStream(resourcePath);
        if (in == null) {
            throw new IOException("맵 파일을 찾을 수 없습니다: " + resourcePath);
        }

        String imagePath = null;
        Map<String, String> props = new HashMap<>();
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
                // 방 설정 줄 (칸 줄에는 '='가 없다)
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
        MazeMap map = new MazeMap(resourcePath, tiles, startX, startY, imagePath);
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
        return t != WALL && t != OBSTACLE;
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
}
