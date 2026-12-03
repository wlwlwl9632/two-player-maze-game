package maze.common;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

// 기믹 · 책에 쓰는 데이터 파일(src/data/*.txt) 읽기와 무작위로 뽑기
// - 한 줄 = 항목 하나 (받아쓰기 문장 등) → loadLines
// - 여러 줄이 한 묶음 (동화 세트 등) → loadSets, 묶음 사이에 "---" 줄
// - 빈 줄과 "//"로 시작하는 줄(주석)은 건너뜀 (맵 파일과 같은 규칙)
// - ':'가 들어간 줄은 받지 않는다: 메시지를 split(":")로 나누기 때문에 내용에 ':'가 있으면 메시지가 깨진다
//
// 서버(기믹)와 클라이언트(관찰자 책)가 같이 쓰므로 maze.common에 둔다
public class DataFile {

    public static final String SET_SEPARATOR = "---";

    private static final Random random = new Random();

    // 한 줄에 하나씩 읽기 (예: loadLines("/data/dictation.txt"))
    // 파일이 없거나, 항목이 하나도 없거나, ':'가 들어간 줄이 있으면 IOException
    public static List<String> loadLines(String resourcePath) throws IOException {
        List<String> lines = new ArrayList<>();
        for (String line : readContentLines(resourcePath)) {
            // 묶음 구분 줄은 한 줄 목록에서는 의미가 없으므로 건너뜀
            if (!line.equals(SET_SEPARATOR)) {
                lines.add(line);
            }
        }
        if (lines.isEmpty()) {
            throw new IOException("데이터가 비어 있습니다: " + resourcePath);
        }
        return lines;
    }

    // "---" 줄로 나눈 묶음 목록 읽기 (예: 동화 세트 하나 = 여러 줄)
    // 비어 있는 묶음(--- 가 연달아 있는 곳)은 버린다
    public static List<List<String>> loadSets(String resourcePath) throws IOException {
        List<List<String>> sets = new ArrayList<>();
        List<String> current = new ArrayList<>();
        for (String line : readContentLines(resourcePath)) {
            if (line.equals(SET_SEPARATOR)) {
                if (!current.isEmpty()) {
                    sets.add(current);
                    current = new ArrayList<>();
                }
            } else {
                current.add(line);
            }
        }
        if (!current.isEmpty()) {
            sets.add(current);      // 마지막 묶음 (끝에 --- 가 없어도 됨)
        }
        if (sets.isEmpty()) {
            throw new IOException("데이터가 비어 있습니다: " + resourcePath);
        }
        return sets;
    }

    // 목록에서 무작위로 하나
    public static <T> T pickRandom(List<T> list) {
        return list.get(random.nextInt(list.size()));
    }

    // 목록에서 무작위로 하나, 단 last와 다른 것 (재도전 때 방금 것이 또 나오지 않게)
    // 항목이 하나뿐이면 어쩔 수 없이 그것을 준다
    public static <T> T pickRandomExcept(List<T> list, T last) {
        if (list.size() <= 1 || last == null) {
            return pickRandom(list);
        }
        T picked;
        do {
            picked = pickRandom(list);
        } while (picked.equals(last));
        return picked;
    }

    // 파일에서 내용 줄만 (앞뒤 공백 정리, 빈 줄 · 주석 빼고)
    private static List<String> readContentLines(String resourcePath) throws IOException {
        InputStream in = DataFile.class.getResourceAsStream(resourcePath);
        if (in == null) {
            throw new IOException("데이터 파일을 찾을 수 없습니다: " + resourcePath);
        }
        List<String> lines = new ArrayList<>();
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(in, StandardCharsets.UTF_8))) {
            String line;
            int lineNo = 0;
            while ((line = reader.readLine()) != null) {
                lineNo++;
                // 메모장으로 UTF-8 저장하면 맨 앞에 BOM(﻿)이 붙는다. strip()으로는 안 지워져서 직접 뺀다
                if (lineNo == 1 && line.startsWith("﻿")) {
                    line = line.substring(1);
                }
                line = line.strip();
                if (line.isEmpty() || line.startsWith("//")) {
                    continue;
                }
                if (line.indexOf(':') >= 0) {
                    throw new IOException("':'는 쓸 수 없습니다 (" + resourcePath + " " + lineNo + "번째 줄): " + line);
                }
                lines.add(line);
            }
        }
        return lines;
    }
}
