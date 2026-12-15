package maze.client;

import java.awt.Color;
import java.awt.Font;
import java.awt.GraphicsEnvironment;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

import javax.imageio.ImageIO;
import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JScrollBar;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.plaf.basic.BasicScrollBarUI;

// 게임 화면 공통 색 · 글꼴 · 이미지 불러오기
public final class Theme {

    // ---- 색 ----
    public static final Color BACKGROUND = new Color(0x161925);   // 창 배경
    public static final Color PANEL = new Color(0x21253A);        // 패널 안쪽
    public static final Color PANEL_HEADER = new Color(0x2A2F48); // 패널 제목 줄
    public static final Color PANEL_BORDER = new Color(0x3A4166); // 패널 테두리
    public static final Color FIELD = new Color(0x191C2C);        // 입력창 · 목록 칸
    public static final Color TEXT = new Color(0xE6E8F2);         // 기본 글자
    public static final Color TEXT_DIM = new Color(0x9AA0B8);     // 흐린 글자
    public static final Color ACCENT = new Color(0x6B4FD8);       // 전송 버튼
    public static final Color GOLD = new Color(0xE8B04B);         // 강조 (단서 · 선택 칸)
    public static final Color RUNNER_COLOR = new Color(0xFF9F43); // 채팅 [러너]
    public static final Color OBSERVER_COLOR = new Color(0x5AA9FF); // 채팅 [관찰자]
    public static final Color NPC_COLOR = new Color(0x6FD3A0);    // 상호작용 [NPC]
    public static final Color SYSTEM_COLOR = new Color(0x8A90A8); // 채팅 시스템 안내

    // ---- 글꼴 ----
    private static final String FONT_NAME = pickFontName();

    public static Font font(int style, int size) {
        return new Font(FONT_NAME, style, size);
    }

    // 맑은 고딕이 있으면 사용, 없으면 기본 글꼴
    private static String pickFontName() {
        String[] names = GraphicsEnvironment.getLocalGraphicsEnvironment()
                .getAvailableFontFamilyNames();
        for (String want : new String[] { "맑은 고딕", "Malgun Gothic" }) {
            if (Arrays.asList(names).contains(want)) {
                return want;
            }
        }
        return Font.DIALOG;
    }

    // ---- 이미지 ----
    private static final Map<String, BufferedImage> cache = new HashMap<>();

    // src 기준 경로로 이미지 읽기 (예: "/images/hp.png"). 없으면 null
    public static synchronized BufferedImage loadImage(String path) {
        if (path == null) {
            return null;
        }
        if (cache.containsKey(path)) {
            return cache.get(path);
        }
        BufferedImage img = null;
        try (InputStream in = Theme.class.getResourceAsStream(path)) {
            if (in != null) {
                img = ImageIO.read(in);
            } else {
                System.out.println("이미지를 찾을 수 없습니다: " + path);
            }
        } catch (IOException e) {
            System.out.println("이미지 읽기 오류: " + path);
        }
        cache.put(path, img);
        return img;
    }

    // 거의 투명한 가장자리를 뺀, 실제 그림이 있는 영역
    public static Rectangle opaqueBounds(BufferedImage img) {
        int minX = img.getWidth();
        int minY = img.getHeight();
        int maxX = -1;
        int maxY = -1;
        for (int y = 0; y < img.getHeight(); y++) {
            for (int x = 0; x < img.getWidth(); x++) {
                int alpha = img.getRGB(x, y) >>> 24;
                if (alpha >= 128) {
                    if (x < minX) minX = x;
                    if (y < minY) minY = y;
                    if (x > maxX) maxX = x;
                    if (y > maxY) maxY = y;
                }
            }
        }
        if (maxX < 0) {
            return new Rectangle(0, 0, img.getWidth(), img.getHeight());
        }
        return new Rectangle(minX, minY, maxX - minX + 1, maxY - minY + 1);
    }

    // 이미지의 일부를 새 이미지로 복사
    public static BufferedImage crop(BufferedImage img, Rectangle r) {
        BufferedImage out = new BufferedImage(r.width, r.height, BufferedImage.TYPE_INT_ARGB);
        out.getGraphics().drawImage(img, 0, 0, r.width, r.height,
                r.x, r.y, r.x + r.width, r.y + r.height, null);
        return out;
    }

    // ---- 공통 부품 ----

    // 패널 안에 쓰는 여러 줄 글 (자동 줄바꿈, 수정 불가)
    public static JTextArea makeText(String text, Color color, int size) {
        JTextArea area = new JTextArea(text);
        area.setEditable(false);
        area.setFocusable(false);
        area.setLineWrap(true);
        area.setWrapStyleWord(true);
        area.setOpaque(false);
        area.setForeground(color);
        area.setFont(font(Font.PLAIN, size));
        area.setBorder(null);
        return area;
    }

    // 스크롤 영역을 어두운 색 · 얇은 스크롤바로
    public static void styleScrollPane(JScrollPane pane, Color background) {
        styleScrollPane(pane, background, PANEL_BORDER, FIELD);
    }

    // 스크롤바 색을 직접 정할 때 (펼친 책 종이 위: 갈색 막대)
    public static void styleScrollPane(JScrollPane pane, Color background, Color thumb, Color track) {
        pane.setBorder(BorderFactory.createEmptyBorder());
        pane.getViewport().setBackground(background);
        pane.setBackground(background);
        styleScrollBar(pane.getVerticalScrollBar(), thumb, track);
        styleScrollBar(pane.getHorizontalScrollBar(), thumb, track);
    }

    private static void styleScrollBar(JScrollBar bar, Color thumb, Color track) {
        bar.setPreferredSize(new java.awt.Dimension(8, 8));
        bar.setOpaque(false);
        bar.setUI(new BasicScrollBarUI() {
            @Override
            protected void configureScrollBarColors() {
                thumbColor = thumb;
                trackColor = track;
            }

            @Override
            protected javax.swing.JButton createDecreaseButton(int orientation) {
                return zeroButton();
            }

            @Override
            protected javax.swing.JButton createIncreaseButton(int orientation) {
                return zeroButton();
            }

            private javax.swing.JButton zeroButton() {
                javax.swing.JButton b = new javax.swing.JButton();
                b.setPreferredSize(new java.awt.Dimension(0, 0));
                return b;
            }
        });
    }

    // 배경을 칠하지 않는 컴포넌트로
    public static <T extends JComponent> T clear(T c) {
        c.setOpaque(false);
        return c;
    }

    private Theme() {
    }
}
