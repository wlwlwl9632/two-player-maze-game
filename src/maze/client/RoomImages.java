package maze.client;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.util.HashMap;
import java.util.Map;

import maze.common.MazeMap;

// 방의 배경 그림
// - 맵 파일에 image= 가 있으면 그 그림을 쓴다 (예: 시작 방 map1.png)
// - 없으면 칸 그림(images/tiles/의 wall · floor · passage_*.png)을 이어 붙여 만든다
//   (방마다 그림을 따로 그리지 않아도 같은 느낌으로 보이게)
// 러너 화면과 관찰자 지도가 함께 쓴다.
public final class RoomImages {

    // 칸 그림 파일
    private static final String TILES = "/images/tiles/";
    private static final String WALL = TILES + "wall.png";
    private static final String FLOOR = TILES + "floor.png";
    // 통로는 어두운 쪽(방 바깥)이 어느 쪽이냐에 따라 4장
    private static final String PASSAGE_UP = TILES + "passage_up.png";
    private static final String PASSAGE_RIGHT = TILES + "passage_right.png";
    private static final String PASSAGE_DOWN = TILES + "passage_down.png";
    private static final String PASSAGE_LEFT = TILES + "passage_left.png";

    // 만든 그림에서 한 칸의 크기 (map1.png의 한 칸과 같게: 1024 / 8, 1536 / 14)
    private static final double CELL_W = 128;
    private static final double CELL_H = 1536 / 14.0;

    private static final Map<String, BufferedImage> cache = new HashMap<>();

    // 방의 배경 그림. 칸 그림도 없으면 null (그러면 각 화면이 색으로 그린다)
    public static synchronized BufferedImage get(MazeMap map) {
        if (map.getImagePath() != null) {
            return Theme.loadImage(map.getImagePath());
        }
        BufferedImage img = cache.get(map.getName());
        if (img == null) {
            img = compose(map);
            if (img != null) {
                cache.put(map.getName(), img);
            }
        }
        return img;
    }

    private static BufferedImage compose(MazeMap map) {
        BufferedImage wall = Theme.loadImage(WALL);
        BufferedImage floor = Theme.loadImage(FLOOR);
        if (wall == null || floor == null) {
            return null;
        }

        int w = (int) Math.round(CELL_W * map.getWidth());
        int h = (int) Math.round(CELL_H * map.getHeight());
        BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = out.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);

        for (int y = 0; y < map.getHeight(); y++) {
            for (int x = 0; x < map.getWidth(); x++) {
                int left = (int) Math.round(x * CELL_W);
                int top = (int) Math.round(y * CELL_H);
                int cellW = (int) Math.round((x + 1) * CELL_W) - left;
                int cellH = (int) Math.round((y + 1) * CELL_H) - top;
                char t = map.getTile(x, y);
                BufferedImage tile;
                if (t == MazeMap.WALL) {
                    tile = wall;
                } else if (t == MazeMap.PASSAGE || t == MazeMap.GATE
                        || t == MazeMap.LOCKED || t == MazeMap.UNLOCKED) {
                    tile = Theme.loadImage(passageFor(map, x, y));
                } else if (t == MazeMap.EXIT) {
                    // 출구: 통로처럼 생겼고 바깥쪽으로 갈수록 금빛으로 진해짐 (exit_up/right/down/left)
                    tile = Theme.loadImage(passageFor(map, x, y).replace("passage_", "exit_"));
                } else {
                    tile = floor;
                }
                g.drawImage(tile != null ? tile : floor, left, top, cellW, cellH, null);
            }
        }
        g.dispose();
        return out;
    }

    // 통로 칸: 어두운 쪽이 방 바깥을 향하는 그림을 고른다
    private static String passageFor(MazeMap map, int x, int y) {
        if (y == 0) {
            return PASSAGE_UP;                  // 위쪽 가장자리
        } else if (x == map.getWidth() - 1) {
            return PASSAGE_RIGHT;               // 오른쪽
        } else if (y == map.getHeight() - 1) {
            return PASSAGE_DOWN;                // 아래쪽
        } else if (x == 0) {
            return PASSAGE_LEFT;                // 왼쪽
        }
        return PASSAGE_UP;                      // 가장자리가 아니면 위쪽 그림
    }

    private RoomImages() {
    }
}
