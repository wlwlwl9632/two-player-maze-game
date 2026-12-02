package maze.common;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

// 표 모양 데이터 파일 읽기 (src/data/*.txt, 한 줄 = 한 행, 칸은 '|'로 나눔)
// 예) prices.txt 의 "가위|5000" → {"가위", "5000"}
//
// 서버(기믹 판정)와 관찰자 책(표 · 동물 그림)이 같은 파일을 읽어야 정답이 어긋나지 않는다
// → 그래서 maze.common에 둔다. 빈 줄 · 주석 · ':' 금지 규칙은 DataFile과 같다 (DataFile로 읽음)
public class TableFile {

    // 칸 수가 columns와 다른 줄이 있으면 IOException (몇 번째 항목인지 알려 줌)
    public static List<String[]> load(String resourcePath, int columns) throws IOException {
        List<String[]> rows = new ArrayList<>();
        for (String line : DataFile.loadLines(resourcePath)) {
            // split("\\|", -1): '|'는 정규식 특수 문자라 \\ 필요. -1은 끝의 빈 칸도 세려고
            String[] cells = line.split("\\|", -1);
            if (cells.length != columns) {
                throw new IOException("칸이 " + columns + "개여야 합니다 (" + resourcePath + " "
                        + (rows.size() + 1) + "번째 항목): " + line);
            }
            for (int i = 0; i < cells.length; i++) {
                cells[i] = cells[i].strip();
            }
            rows.add(cells);
        }
        return rows;
    }

    private TableFile() {
    }
}
