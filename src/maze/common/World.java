package maze.common;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

// 전체 지도 (src/maps/world.txt)
// 전체 지도의 한 칸 = 방 하나. 칸 좌표(열, 행)마다 어떤 방 파일을 쓰는지 적혀 있다.
// 서버(이동 판정)와 클라이언트(화면 그리기)가 같은 파일을 함께 사용한다.
//
// 방 사이 이동 규칙:
//   러너가 방 가장자리의 통로 칸에서 맵 밖으로 나가려 하면,
//   그 방향의 이웃 방으로 들어간다. 도착 위치는 이웃 방의 반대편 가장자리, 같은 줄(또는 같은 열).
//   예) 위쪽 통로 (3, 0)에서 위로 → 위쪽 방의 (3, 맨 아래 줄)
public class World {

    public static final String FILE = "/maps/world.txt";

    // "열,행" → 방 파일 경로
    private final Map<String, String> roomFiles = new HashMap<>();
    // 이미 읽은 방 (같은 파일을 여러 번 읽지 않도록)
    private final Map<String, MazeMap> loaded = new HashMap<>();
    private int startRoomX = -1;
    private int startRoomY = -1;

    private World() {
    }

    public static World load() throws IOException {
        return load(FILE);
    }

    public static World load(String resourcePath) throws IOException {
        InputStream in = World.class.getResourceAsStream(resourcePath);
        if (in == null) {
            throw new IOException("전체 지도 파일을 찾을 수 없습니다: " + resourcePath);
        }
        World world = new World();
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(in, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                line = line.strip();
                if (line.isEmpty() || line.startsWith("//")) {
                    continue;
                }
                int eq = line.indexOf('=');
                if (eq < 0) {
                    throw new IOException("잘못된 줄: " + line);
                }
                String key = line.substring(0, eq).trim();
                String value = line.substring(eq + 1).trim();
                if (key.equals("start")) {
                    int[] xy = parseXY(value);
                    world.startRoomX = xy[0];
                    world.startRoomY = xy[1];
                } else {
                    int[] xy = parseXY(key);
                    world.roomFiles.put(xy[0] + "," + xy[1], value);
                }
            }
        }
        if (world.startRoomX < 0) {
            throw new IOException("시작 방(start=열,행)이 없습니다: " + resourcePath);
        }
        MazeMap start = world.getRoom(world.startRoomX, world.startRoomY);
        if (start == null || !start.hasStart()) {
            throw new IOException("시작 방에 시작 위치(S)가 없습니다");
        }
        return world;
    }

    private static int[] parseXY(String s) throws IOException {
        String[] p = s.split(",");
        if (p.length != 2) {
            throw new IOException("좌표는 '열,행' 형식이어야 합니다: " + s);
        }
        return new int[] { Integer.parseInt(p[0].trim()), Integer.parseInt(p[1].trim()) };
    }

    // (열, 행) 칸의 방. 방이 없으면(벽이거나 아직 만들지 않은 방) null
    public synchronized MazeMap getRoom(int roomX, int roomY) {
        String key = roomX + "," + roomY;
        String file = roomFiles.get(key);
        if (file == null) {
            return null;
        }
        MazeMap map = loaded.get(key);
        if (map == null) {
            try {
                map = MazeMap.load(file);
            } catch (IOException e) {
                System.err.println("방 파일을 읽을 수 없습니다: " + file + " (" + e.getMessage() + ")");
                return null;
            }
            loaded.put(key, map);
        }
        return map;
    }

    // 읽어 둔 모든 방의 바뀐 칸을 되돌림 (게임을 처음부터 다시 할 때. 서버 · 클라이언트 둘 다)
    public synchronized void restoreAllTiles() {
        for (MazeMap map : loaded.values()) {
            map.restoreTiles();
        }
    }

    public int getStartRoomX() {
        return startRoomX;
    }

    public int getStartRoomY() {
        return startRoomY;
    }

    public MazeMap getStartRoom() {
        return getRoom(startRoomX, startRoomY);
    }
}
