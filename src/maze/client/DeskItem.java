package maze.client;

import java.awt.Color;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;

import javax.swing.JComponent;

// 관찰자 책상 위의 물건 하나 (핸드폰, 책, 쪽지 …)
// 새 물건을 추가할 때는 이 객체를 하나 만들어 DeskPanel.addItem()에 넘기면 된다
public class DeskItem {

    private final String name;          // 물건 이름 (책상 위 글자, 펼친 창 제목)
    private final Rectangle bounds;     // 책상 위 위치와 크기
    private final Color color;          // 그림이 없을 때 쓰는 색
    private final BufferedImage image;  // 책상 위 그림 (없으면 null → 색 상자로 그림)
    private final JComponent content;   // 펼쳤을 때 보이는 내용

    // 그림이 있는 물건 (imagePath 예: "/images/desk/phone.png")
    public DeskItem(String name, Rectangle bounds, Color color, String imagePath, JComponent content) {
        this.name = name;
        this.bounds = bounds;
        this.color = color;
        this.image = Theme.loadImage(imagePath);    // 파일이 없으면 null
        this.content = content;
    }

    // 그림이 아직 없는 물건 (색 상자로 그림)
    public DeskItem(String name, Rectangle bounds, Color color, JComponent content) {
        this(name, bounds, color, null, content);
    }

    public String getName() {
        return name;
    }

    public Rectangle getBounds() {
        return bounds;
    }

    public Color getColor() {
        return color;
    }

    public BufferedImage getImage() {
        return image;
    }

    public JComponent getContent() {
        return content;
    }

    // 빛나는 중인지 (예: 해킹할 수 있을 때 핸드폰). 바꾼 뒤에는 DeskPanel을 다시 그린다
    private boolean glowing = false;

    public boolean isGlowing() {
        return glowing;
    }

    public void setGlowing(boolean glowing) {
        this.glowing = glowing;
    }
}
