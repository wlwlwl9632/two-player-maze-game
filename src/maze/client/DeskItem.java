package maze.client;

import java.awt.Color;
import java.awt.Rectangle;

import javax.swing.JComponent;

// 관찰자 책상 위의 물건 하나 (핸드폰, 책, 쪽지 …)
// 새 물건을 추가할 때는 이 객체를 하나 만들어 DeskPanel.addItem()에 넘기면 된다
public class DeskItem {

    private final String name;          // 물건 이름 (책상 위 글자, 펼친 창 제목)
    private final Rectangle bounds;     // 책상 위 위치와 크기
    private final Color color;          // 그림이 생기기 전까지 쓰는 색
    private final JComponent content;   // 펼쳤을 때 보이는 내용

    public DeskItem(String name, Rectangle bounds, Color color, JComponent content) {
        this.name = name;
        this.bounds = bounds;
        this.color = color;
        this.content = content;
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

    public JComponent getContent() {
        return content;
    }
}
