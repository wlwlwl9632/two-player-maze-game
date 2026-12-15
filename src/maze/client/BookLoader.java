package maze.client;

import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.Graphics;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextArea;
import javax.swing.Scrollable;
import javax.swing.SwingConstants;

import maze.common.DataFile;
import maze.common.TableFile;

// 책 파일(src/book/...)을 읽어 쪽(Page) 목록으로 만든다
//
// 목차 파일 (예: /book/guide/index.txt)
//   # 책 제목
//   쪽 파일 이름   ← 한 줄에 하나, 목차 파일과 같은 폴더. 적힌 순서 = 쪽 순서
//
// 쪽 파일
//   # 제목                          새 쪽 시작 ("#"만 쓰면 제목 없는 쪽)
//   글                              본문 (빈 줄 = 문단 띄우기)
//   | 칸 | 칸 |                     표 (이어진 '|' 줄 = 표 하나, 첫 줄은 제목 줄)
//   @표 /data/파일.txt | 제목 | 제목  데이터 파일을 표로 (서버와 같은 파일)
//   @동물 /data/animals.txt          색칠된 동물 그림
//   @가격 · @할인 · @전구 · @전선      그림 쪽 (BookPictures 위쪽 설명)
//   @왼쪽 / @오른쪽                  이 줄 아래 내용을 왼쪽 쪽 / 오른쪽 쪽에 (없으면 모두 오른쪽, 왼쪽은 문양)
//   // 주석
//
// 쪽 파일은 화면에만 쓰고 네트워크로 보내지 않으므로 ':'를 써도 된다 (그래서 DataFile로 읽지 않음)
public class BookLoader {

    // 쪽 하나: 제목 + 화면에 보일 내용 (+ 왼쪽 쪽 내용. 없으면 null → 왼쪽은 문양)
    public static class Page {
        public final String title;
        public final JComponent content;
        public final JComponent left;

        Page(String title, JComponent content) {
            this(title, content, null);
        }

        Page(String title, JComponent content, JComponent left) {
            this.title = title;
            this.content = content;
            this.left = left;
        }
    }

    // 표 색: 펼친 책 종이(BookView.PAPER) 위에 놓이는 밝은 표
    private static final Color CELL = new Color(0xF8EED6);       // 표 칸 바탕
    private static final Color LINE = new Color(0xB89B6A);       // 표 선
    private static final Color HEAD = new Color(0xE3CFA2);       // 표 제목 줄

    private static final String PRICE_FILE = "/data/prices.txt";   // 세일 전단지의 원래 값 (줄 긋기)

    private String bookTitle = "";
    private final List<Page> pages = new ArrayList<>();

    // 목차 파일을 읽어 쪽을 모두 만든다. 쪽 파일 하나가 잘못되면 그 자리에 오류 쪽을 넣고 계속
    // 목차 파일 자체를 못 읽으면 IOException
    public BookLoader(String indexPath) throws IOException {
        String folder = indexPath.substring(0, indexPath.lastIndexOf('/') + 1);   // "/book/guide/"
        for (String line : DataFile.loadLines(indexPath)) {
            if (line.startsWith("#")) {
                bookTitle = line.substring(1).strip();
            } else {
                String pagePath = folder + line;
                try {
                    readPageFile(pagePath);
                } catch (IOException e) {
                    System.out.println("책 쪽 읽기 실패: " + e.getMessage());
                    pages.add(new Page("(읽지 못한 쪽)", errorText(e.getMessage())));
                }
            }
        }
    }

    public String getBookTitle() {
        return bookTitle;
    }

    public List<Page> getPages() {
        return pages;
    }

    // ---------------- 쪽 파일 읽기 ----------------

    // 줄을 차례로 보며 '#'이 나오면 새 쪽, 나머지는 지금 쪽에 블록(글 · 표 · 그림)으로 붙인다
    private void readPageFile(String path) throws IOException {
        String title = null;         // 지금 만드는 쪽의 제목 (null = 아직 '#' 전)
        PagePanel right = null;      // 오른쪽 쪽 내용
        PagePanel left = null;       // 왼쪽 쪽 내용 (@왼쪽이 나와야 생김)
        PagePanel body = null;       // 지금 내용을 붙이는 쪽 (right 또는 left)
        StringBuilder text = new StringBuilder();   // 모으는 중인 본문 글
        List<String[]> table = new ArrayList<>();   // 모으는 중인 '|' 표

        for (String line : readRawLines(path)) {
            if (line.startsWith("//")) {
                continue;
            }
            if (line.startsWith("#")) {
                if (body != null) {
                    flush(body, text, table);
                    pages.add(new Page(title, right, left));
                }
                title = line.substring(1).strip();
                right = new PagePanel();
                left = null;
                body = right;
                continue;
            }
            if (body == null) {
                if (line.isEmpty()) {
                    continue;        // '#' 앞의 빈 줄은 무시
                }
                throw new IOException("첫 내용 줄 앞에 '# 제목' 줄이 있어야 합니다: " + path);
            }

            if (line.equals("@왼쪽") || line.equals("@오른쪽")) {
                flush(body, text, table);
                if (line.equals("@왼쪽")) {
                    if (left == null) {
                        left = new PagePanel();
                    }
                    body = left;
                } else {
                    body = right;
                }
                continue;
            }
            if (line.startsWith("|")) {
                flushText(body, text);
                table.add(splitRow(line));
            } else if (line.startsWith("@")) {
                flush(body, text, table);
                body.addBlock(makeDirective(line));
            } else {
                flushTable(body, table);
                text.append(line).append('\n');   // 빈 줄도 그대로 → 문단 띄우기
            }
        }
        if (body == null) {
            throw new IOException("쪽이 하나도 없습니다 ('# 제목' 줄 필요): " + path);
        }
        flush(body, text, table);
        pages.add(new Page(title, right, left));
    }

    // "| a | b |" → {"a", "b"} (앞뒤 '|'는 있어도 없어도 됨)
    private static String[] splitRow(String line) {
        String s = line.strip();
        if (s.startsWith("|")) s = s.substring(1);
        if (s.endsWith("|")) s = s.substring(0, s.length() - 1);
        String[] cells = s.split("\\|", -1);
        for (int i = 0; i < cells.length; i++) {
            cells[i] = cells[i].strip();
        }
        return cells;
    }

    // "@표 /data/x.txt | 제목1 | 제목2" 또는 "@동물 /data/animals.txt"
    private static JComponent makeDirective(String line) {
        String[] parts = splitRow(line.replaceFirst("^@", ""));   // [0] = "표 /data/x.txt", [1..] = 제목
        String[] words = parts[0].split("\\s+");
        String kind = words[0];
        String dataPath = words.length > 1 ? words[1] : "";
        try {
            if (kind.equals("표")) {
                int columns = parts.length - 1;
                if (columns < 1) {
                    throw new IOException("@표 뒤에 '| 제목'이 하나 이상 있어야 합니다: " + line);
                }
                List<String[]> rows = new ArrayList<>();
                String[] header = new String[columns];
                System.arraycopy(parts, 1, header, 0, columns);
                rows.add(header);
                rows.addAll(TableFile.load(dataPath, columns));
                return makeTable(rows);
            }
            if (kind.equals("동물")) {
                return new AnimalPicture(TableFile.load(dataPath, 3));
            }
            String option = words.length > 2 ? words[2] : null;   // 범위 "1-6" 또는 전구 모양
            if (kind.equals("가격")) {
                return new BookPictures.PriceFlyer(BookPictures.range(TableFile.load(dataPath, 2), option));
            }
            if (kind.equals("할인")) {
                return new BookPictures.SaleFlyer(BookPictures.range(TableFile.load(dataPath, 2), option),
                        TableFile.load(PRICE_FILE, 2));
            }
            if (kind.equals("전구")) {
                return new BookPictures.BulbPicture(dataPath);           // "@전구 네모" → 두 번째 낱말이 모양
            }
            if (kind.equals("전선")) {
                return new BookPictures.WirePicture(TableFile.load(dataPath, 2), option == null ? "원" : option);
            }
            throw new IOException("모르는 명령입니다: " + line);
        } catch (IOException e) {
            System.out.println("책 데이터 읽기 실패: " + e.getMessage());
            return errorText(e.getMessage());
        }
    }

    private static void flush(PagePanel body, StringBuilder text, List<String[]> table) {
        flushText(body, text);
        flushTable(body, table);
    }

    private static void flushText(PagePanel body, StringBuilder text) {
        String s = text.toString().strip();   // 블록 앞뒤 빈 줄은 지움 (가운데 빈 줄은 남김)
        text.setLength(0);
        if (!s.isEmpty()) {
            JTextArea area = Theme.makeText(s, BookView.INK, 13);
            body.addBlock(area);
        }
    }

    private static void flushTable(PagePanel body, List<String[]> table) {
        if (!table.isEmpty()) {
            body.addBlock(makeTable(new ArrayList<>(table)));
            table.clear();
        }
    }

    // 쪽 파일의 줄 그대로 (빈 줄 유지, 앞뒤 공백만 정리, 메모장 BOM 제거)
    private static List<String> readRawLines(String path) throws IOException {
        InputStream in = BookLoader.class.getResourceAsStream(path);
        if (in == null) {
            throw new IOException("책 파일을 찾을 수 없습니다: " + path);
        }
        List<String> lines = new ArrayList<>();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (lines.isEmpty() && line.startsWith("﻿")) {
                    line = line.substring(1);
                }
                lines.add(line.strip());
            }
        }
        return lines;
    }

    // ---------------- 화면 부품 ----------------

    // 표: 첫 행은 제목 줄. 칸 사이 1px 틈으로 선을 그린다 (바탕색 = 선 색)
    // 칸 너비는 그 칸에서 가장 긴 글자에 맞춘다 (똑같이 나누면 펼친 책 한 쪽이 좁아서 긴 칸이 "…"로 잘림)
    private static JComponent makeTable(List<String[]> rows) {
        int columns = rows.get(0).length;
        JLabel[][] labels = new JLabel[rows.size()][columns];
        int[] widths = new int[columns];
        for (int r = 0; r < rows.size(); r++) {
            String[] row = rows.get(r);
            for (int c = 0; c < columns; c++) {
                String cell = c < row.length ? row[c] : "";   // 칸이 모자란 줄은 빈칸
                JLabel label = new JLabel(cell, SwingConstants.CENTER);
                label.setOpaque(true);
                label.setBackground(r == 0 ? HEAD : CELL);
                label.setForeground(r == 0 ? BookView.INK_TITLE : BookView.INK);
                label.setFont(Theme.font(r == 0 ? Font.BOLD : Font.PLAIN, 12));
                label.setBorder(BorderFactory.createEmptyBorder(4, 3, 4, 3));
                labels[r][c] = label;
                widths[c] = Math.max(widths[c], label.getPreferredSize().width);
            }
        }
        JPanel grid = new JPanel(new GridBagLayout());
        grid.setBackground(LINE);
        grid.setBorder(BorderFactory.createMatteBorder(1, 1, 0, 0, LINE));
        GridBagConstraints gc = new GridBagConstraints();
        gc.fill = GridBagConstraints.BOTH;
        gc.insets = new Insets(0, 0, 1, 1);    // 오른쪽 · 아래 1px = 선
        for (int r = 0; r < rows.size(); r++) {
            for (int c = 0; c < columns; c++) {
                gc.gridx = c;
                gc.gridy = r;
                gc.weightx = widths[c];        // 남는 너비도 글자 길이 비율로 나눔
                JLabel label = labels[r][c];
                Dimension pref = label.getPreferredSize();
                label.setPreferredSize(new Dimension(widths[c], pref.height));
                label.setMinimumSize(new Dimension(widths[c], pref.height));
                grid.add(label, gc);
            }
        }
        // BoxLayout 안에서 표가 세로로 늘어나지 않게
        grid.setMaximumSize(new Dimension(Integer.MAX_VALUE, grid.getPreferredSize().height));
        return grid;
    }

    private static JComponent errorText(String message) {
        return Theme.makeText("이 부분을 읽지 못했습니다.\n" + message, new Color(0xB03A2E), 12);
    }

    // 색 이름 → 실제 색 (책 그림용. 러너 바닥 색과 같은 이름을 쓴다)
    static Color colorOf(String name) {
        switch (name) {
            case "빨강": return new Color(0xE04848);
            case "주황": return new Color(0xF08A2E);
            case "노랑": return new Color(0xF2D23C);
            case "초록": return new Color(0x3FB55A);
            case "파랑": return new Color(0x3C7BE0);
            case "검정": return new Color(0x1A1A1A);
            case "흰색": return new Color(0xF4F4F4);
            default:     return Color.GRAY;
        }
    }

    // 쪽 내용: 블록을 위에서 아래로 쌓는다.
    // Scrollable: 스크롤 안에서 가로는 창 너비에 맞춰 글이 줄바꿈되고, 세로만 스크롤
    static class PagePanel extends JPanel implements Scrollable {

        private static final long serialVersionUID = 1L;

        PagePanel() {
            setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
            setOpaque(false);
            setBorder(BorderFactory.createEmptyBorder(2, 2, 2, 2));
        }

        void addBlock(JComponent block) {
            if (getComponentCount() > 0) {
                add(Box.createVerticalStrut(10));
            }
            block.setAlignmentX(Component.LEFT_ALIGNMENT);
            add(block);
        }

        @Override
        public Dimension getPreferredScrollableViewportSize() {
            return getPreferredSize();
        }

        @Override
        public int getScrollableUnitIncrement(Rectangle visible, int orientation, int direction) {
            return 16;
        }

        @Override
        public int getScrollableBlockIncrement(Rectangle visible, int orientation, int direction) {
            return visible.height - 16;
        }

        @Override
        public boolean getScrollableTracksViewportWidth() {
            return true;
        }

        @Override
        public boolean getScrollableTracksViewportHeight() {
            return false;
        }
    }

    // 동물 그림: 동물마다 칸 하나, 자기 색으로 칠한 그림 + 이름
    // 그림 파일(/images/animals/이름.png)이 있으면 그 모양(불투명한 부분)을 색으로 칠하고,
    // 없으면 색 동그라미로 대신 그린다 → 데이터 파일 색만 바꾸면 그림 색도 같이 바뀜
    static class AnimalPicture extends JComponent {

        private static final long serialVersionUID = 1L;

        // 펼친 책 오른쪽 쪽 너비(약 175px)에 맞춰 3칸씩 (10마리 = 4줄)
        private static final int COLS = 3;
        private static final int CELL_W = 56;
        private static final int CELL_H = 78;
        private static final int PIC = 48;      // 그림 크기
        private static final Color BACK = new Color(0x8C8F9C);   // 검정 · 흰색 동물이 모두 잘 보이는 중간 회색

        private final List<String[]> animals;          // {동물, 색, 그림이름}
        private final List<BufferedImage> tinted = new ArrayList<>();

        AnimalPicture(List<String[]> animals) {
            this.animals = animals;
            for (String[] a : animals) {
                BufferedImage img = Theme.loadImage("/images/animals/" + a[2] + ".png");
                tinted.add(img == null ? null : tint(img, colorOf(a[1])));
            }
            int rows = (animals.size() + COLS - 1) / COLS;
            Dimension size = new Dimension(COLS * CELL_W, rows * CELL_H);
            setPreferredSize(size);
            setMaximumSize(size);
        }

        // 그림의 모양만 남기고 색을 한 가지로 칠함 (투명도는 그대로)
        private static BufferedImage tint(BufferedImage src, Color color) {
            BufferedImage out = new BufferedImage(src.getWidth(), src.getHeight(), BufferedImage.TYPE_INT_ARGB);
            int rgb = color.getRGB() & 0xFFFFFF;
            for (int y = 0; y < src.getHeight(); y++) {
                for (int x = 0; x < src.getWidth(); x++) {
                    int alpha = src.getRGB(x, y) & 0xFF000000;
                    out.setRGB(x, y, alpha | rgb);
                }
            }
            return out;
        }

        @Override
        protected void paintComponent(Graphics g0) {
            Graphics2D g = (Graphics2D) g0;
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setColor(BACK);
            g.fillRoundRect(0, 0, getPreferredSize().width, getPreferredSize().height, 12, 12);

            g.setFont(Theme.font(Font.BOLD, 12));
            FontMetrics fm = g.getFontMetrics();
            for (int i = 0; i < animals.size(); i++) {
                int x = (i % COLS) * CELL_W;
                int y = (i / COLS) * CELL_H;
                Color color = colorOf(animals.get(i)[1]);
                int pic = PIC;
                int px = x + (CELL_W - pic) / 2;
                int py = y + 6;

                if (tinted.get(i) != null) {
                    g.drawImage(tinted.get(i), px, py, pic, pic, null);
                } else {
                    // 임시 그림: 색 동그라미 + 테두리 (흰색 동물도 보이게)
                    g.setColor(color);
                    g.fillOval(px, py, pic, pic);
                    g.setColor(new Color(0x33, 0x33, 0x33));
                    g.drawOval(px, py, pic, pic);
                }

                // 이름 (색 이름은 쓰지 않음 → 그림 색을 보고 알아내기)
                String name = animals.get(i)[0];
                g.setColor(new Color(0x1E1E28));
                g.drawString(name, x + (CELL_W - fm.stringWidth(name)) / 2, py + pic + 16);
            }
        }
    }
}
