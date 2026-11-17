package maze.client;

import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.util.HashMap;
import java.util.Map;

import maze.common.Protocol;

// 러너 캐릭터 이미지 (방향별 서 있는 모습 1장 + 걷는 모습 5장)
// 이미지 둘레의 투명한 여백은 잘라 낸다.
// 같은 묶음(서 있기 / 걷기)은 같은 영역으로 잘라야 프레임이 바뀔 때 캐릭터가 흔들리지 않는다.
public class RunnerSprites {

    public static final int WALK_FRAMES = 5;

    private static final String[] DIRS = { Protocol.UP, Protocol.DOWN, Protocol.LEFT, Protocol.RIGHT };

    private final Map<String, BufferedImage> stand = new HashMap<>();
    private final Map<String, BufferedImage[]> walk = new HashMap<>();

    // 이미지 24장을 읽고 자르는 데 시간이 걸리므로 한 번만 만들어 함께 쓴다
    private static RunnerSprites instance;

    public static synchronized RunnerSprites get() {
        if (instance == null) {
            instance = new RunnerSprites();
        }
        return instance;
    }

    private RunnerSprites() {
        // 서 있는 모습
        Map<String, BufferedImage> rawStand = new HashMap<>();
        Rectangle standBox = null;
        for (String dir : DIRS) {
            BufferedImage img = Theme.loadImage("/images/RunnerImage/" + fileName(dir) + ".png");
            if (img != null) {
                rawStand.put(dir, img);
                standBox = union(standBox, Theme.opaqueBounds(img));
            }
        }
        for (Map.Entry<String, BufferedImage> e : rawStand.entrySet()) {
            stand.put(e.getKey(), Theme.crop(e.getValue(), standBox));
        }

        // 걷는 모습
        Map<String, BufferedImage[]> rawWalk = new HashMap<>();
        Rectangle walkBox = null;
        for (String dir : DIRS) {
            BufferedImage[] frames = new BufferedImage[WALK_FRAMES];
            boolean complete = true;
            for (int i = 0; i < WALK_FRAMES; i++) {
                frames[i] = Theme.loadImage("/images/RunnerMoveImage/" + fileName(dir) + (i + 1) + ".png");
                if (frames[i] == null) {
                    complete = false;
                    break;
                }
                walkBox = union(walkBox, Theme.opaqueBounds(frames[i]));
            }
            if (complete) {
                rawWalk.put(dir, frames);
            }
        }
        for (Map.Entry<String, BufferedImage[]> e : rawWalk.entrySet()) {
            BufferedImage[] cropped = new BufferedImage[WALK_FRAMES];
            for (int i = 0; i < WALK_FRAMES; i++) {
                cropped[i] = Theme.crop(e.getValue()[i], walkBox);
            }
            walk.put(e.getKey(), cropped);
        }
    }

    // 서 있는 모습 (없으면 null)
    public BufferedImage getStand(String dir) {
        return stand.get(dir);
    }

    // 걷는 모습 frame번째 (없으면 서 있는 모습)
    public BufferedImage getWalk(String dir, int frame) {
        BufferedImage[] frames = walk.get(dir);
        if (frames == null) {
            return getStand(dir);
        }
        return frames[frame % WALK_FRAMES];
    }

    // 이미지 파일 이름은 front / back / left / right
    private static String fileName(String dir) {
        switch (dir) {
            case Protocol.UP:   return "back";
            case Protocol.DOWN: return "front";
            case Protocol.LEFT: return "left";
            default:            return "right";
        }
    }

    private static Rectangle union(Rectangle a, Rectangle b) {
        return a == null ? b : a.union(b);
    }
}
