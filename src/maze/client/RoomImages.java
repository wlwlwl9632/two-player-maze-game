package maze.client;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.util.HashMap;
import java.util.Map;

import maze.common.MazeMap;

// 방의 배경 그림
// - 맵 파일에 image= 가 있으면 그 그림을 쓴다 (예: 시작 방 map1.png)
// - 없으면 map1.png에서 벽 · 바닥 · 통로 칸 그림을 잘라 이어 붙여 만든다
//   (방마다 그림을 따로 그리지 않아도 같은 느낌으로 보이게)
// 러너 화면과 관찰자 지도가 함께 쓴다.
public final class RoomImages {

    // 칸 그림을 잘라 올 그림과, 그 그림의 칸 수
    private static final String TILESET = "/images/map/map1.png";
    private static final int TILESET_COLS = 8;
    private static final int TILESET_ROWS = 14;

    // map1.png 안에서 잘라 올 칸 (열, 행)
    private static final int[] WALL = { 0, 1 };       // 왼쪽 벽
    private static final int[] FLOOR = { 2, 2 };      // 안쪽 바닥 (그늘 없는 칸)
    private static final int[] PASSAGE = { 3, 0 };    // 위쪽 통로 (바깥쪽이 어두운 칸)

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
        BufferedImage set = Theme.loadImage(TILESET);
        if (set == null) {
            return null;
        }
        double cw = (double) set.getWidth() / TILESET_COLS;    // 128
        double ch = (double) set.getHeight() / TILESET_ROWS;   // 약 110
        BufferedImage wall = cut(set, WALL, cw, ch);
        BufferedImage floor = cut(set, FLOOR, cw, ch);
        BufferedImage passage = cut(set, PASSAGE, cw, ch);

        int w = (int) Math.round(cw * map.getWidth());
        int h = (int) Math.round(ch * map.getHeight());
        BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = out.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);

        for (int y = 0; y < map.getHeight(); y++) {
            for (int x = 0; x < map.getWidth(); x++) {
                int left = (int) Math.round(x * cw);
                int top = (int) Math.round(y * ch);
                int cellW = (int) Math.round((x + 1) * cw) - left;
                int cellH = (int) Math.round((y + 1) * ch) - top;
                char t = map.getTile(x, y);
                if (t == MazeMap.WALL) {
                    g.drawImage(wall, left, top, cellW, cellH, null);
                } else if (t == MazeMap.PASSAGE || t == MazeMap.GATE) {
                    drawPassage(g, passage, map, x, y, left, top, cellW, cellH);
                } else {
                    g.drawImage(floor, left, top, cellW, cellH, null);
                }
            }
        }
        g.dispose();
        return out;
    }

    // 통로 칸: 어두운 쪽이 방 바깥을 향하도록 돌려 그린다
    // (원래 그림은 위쪽 통로용이라 위가 어둡다)
    private static void drawPassage(Graphics2D g, BufferedImage passage, MazeMap map,
            int x, int y, int left, int top, int w, int h) {
        int quarter;    // 시계 방향으로 90도씩 몇 번 돌릴지
        if (y == 0) {
            quarter = 0;                        // 위쪽 가장자리
        } else if (x == map.getWidth() - 1) {
            quarter = 1;                        // 오른쪽
        } else if (y == map.getHeight() - 1) {
            quarter = 2;                        // 아래쪽
        } else if (x == 0) {
            quarter = 3;                        // 왼쪽
        } else {
            quarter = 0;                        // 가장자리가 아니면 그대로
        }
        AffineTransform old = g.getTransform();
        g.translate(left + w / 2.0, top + h / 2.0);
        g.rotate(Math.PI / 2 * quarter);
        // 90도 돌리면 가로세로가 바뀌므로 그릴 크기도 바꾼다
        int dw = (quarter % 2 == 0) ? w : h;
        int dh = (quarter % 2 == 0) ? h : w;
        g.drawImage(passage, -dw / 2, -dh / 2, dw, dh, null);
        g.setTransform(old);
    }

    private static BufferedImage cut(BufferedImage set, int[] cell, double cw, double ch) {
        int x = (int) Math.round(cell[0] * cw);
        int y = (int) Math.round(cell[1] * ch);
        int w = (int) Math.round((cell[0] + 1) * cw) - x;
        int h = (int) Math.round((cell[1] + 1) * ch) - y;
        return set.getSubimage(x, y, w, h);
    }

    private RoomImages() {
    }
}
