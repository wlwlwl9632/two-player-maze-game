package maze.server;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

import maze.common.MazeMap;
import maze.common.Protocol;
import maze.common.TableFile;

// 물건 줍기 (gimmick=shop) — 러너와 관찰자가 같이 푸는 기믹 (C)
//
// 1. 방에 들어오면 가격표의 물건 중 8개를 뽑아 물건 자리(U)에 놓음 → 러너에게만 SHOP:물건,물건,…
//    (할인을 넣어 4만 ~ 5만 원이 되는 조합이 꼭 있게 뽑는다)
// 2. 러너가 물건 이름을 관찰자에게 말함 → 관찰자가 책의 가격표 · 할인표로 계산해서 담을 물건을 알려 줌
// 3. 물건 위에서 Ctrl → 확인 창 "가위를 담을까요?" → 예 = 장바구니에. 합계가 5만 원을 넘는 순간 실패
// 4. 계산대(T)에서 Ctrl → 확인 창 → 예 = 4만 원 이상 5만 원 이하면 성공, 4만 원보다 적어도 실패
// 5. 실패하면 목숨 -1 → 장바구니를 비우고 물건 8개를 새로 뽑음
//
// 할인: 묶음의 두 물건이 장바구니에 둘 다 있으면 두 가격 대신 묶음 가격. 합계는 담을 때마다 처음부터 다시 계산
// 러너에게는 가격 · 합계를 알려 주지 않는다 (계산은 관찰자 몫). 담은 물건은 다시 내려놓을 수 없음
// 물건 번호: 방의 U 칸을 위에서부터 줄 순서로 (러너 화면도 같은 순서로 SHOP을 읽음)
// 데이터: src/data/prices.txt (물건|가격) · src/data/discounts.txt (물건1+물건2|묶음 가격) — 관찰자 책 4 · 5쪽과 같은 파일
// 쓰는 부품: ① 데이터 파일(TableFile) ③ 확인형 창
public class ShopGimmick extends Gimmick {

    private static final String PRICE_FILE = "/data/prices.txt";
    private static final String DISCOUNT_FILE = "/data/discounts.txt";
    private static final int ON_FLOOR = 8;         // 방에 놓는 물건 수
    private static final int MIN_TOTAL = 40000;
    private static final int MAX_TOTAL = 50000;
    private static final int PICK_TRIES = 200;     // 정답 조합이 있게 다시 뽑아 보는 횟수

    // 창 단계: 지금 열린 확인 창이 무엇인지
    private static final int STAGE_NONE = 0;
    private static final int STAGE_PICK = 1;       // "○○을 담을까요?"
    private static final int STAGE_PAY = 2;        // "계산할까요?"

    private final Map<String, Integer> prices = new LinkedHashMap<>();   // 물건 → 가격
    private final List<String[]> bundles = new ArrayList<>();             // {물건1, 물건2}
    private final List<Integer> bundlePrices = new ArrayList<>();         // 묶음 가격 (bundles와 같은 순서)
    private boolean dataOk = false;

    private final List<int[]> spots = new ArrayList<>();    // 물건 자리 {x, y} (위에서부터 줄 순서)
    private int counters = 0;                              // 계산대 칸 수
    private final Random random = new Random();

    private String[] onFloor = null;                       // 자리마다 놓인 물건 (null = 비었음). 배열이 null = 아직 안 뽑음
    private final List<String> cart = new ArrayList<>();   // 장바구니 (담은 순서)
    private int stage = STAGE_NONE;
    private int chosen = -1;                               // 확인 창을 연 물건 자리

    public ShopGimmick(GameRoom room, MazeMap map) {
        super(room, map);
        for (int y = 0; y < map.getHeight(); y++) {
            for (int x = 0; x < map.getWidth(); x++) {
                if (map.getTile(x, y) == MazeMap.ITEM_SPOT) {
                    spots.add(new int[] { x, y });
                } else if (map.getTile(x, y) == MazeMap.COUNTER) {
                    counters++;
                }
            }
        }
        if (spots.size() != ON_FLOOR || counters == 0) {
            log("물건 자리(U)가 " + ON_FLOOR + "개 · 계산대(T)가 1개 이상이어야 함: 물건 자리 " + spots.size() + "개, 계산대 " + counters + "개");
        }
        dataOk = loadData();
    }

    // prices.txt · discounts.txt 읽기 + 검사. 틀리면 서버 창에 남기고 false
    private boolean loadData() {
        try {
            for (String[] row : TableFile.load(PRICE_FILE, 2)) {
                int price = Integer.parseInt(row[1]);
                if (price <= 0 || prices.containsKey(row[0])) {
                    log("prices.txt 가격이 0 이하이거나 같은 물건이 두 번: " + row[0]);
                    return false;
                }
                // SHOP:물건,물건,… 으로 보내므로 ','가 들어가면 칸이 밀리고, 빈 이름은 "이미 담음"으로 보인다
                if (row[0].isBlank() || row[0].contains(",") || row[0].contains("+")) {
                    log("prices.txt 물건 이름은 비우거나 ',' · '+'를 쓰면 안 됨: " + row[0]);
                    return false;
                }
                prices.put(row[0], price);
            }
            List<String> inBundle = new ArrayList<>();
            for (String[] row : TableFile.load(DISCOUNT_FILE, 2)) {
                String[] two = row[0].split("\\+");
                if (two.length != 2) {
                    log("discounts.txt 묶음은 물건1+물건2: " + row[0]);
                    return false;
                }
                String a = two[0].strip();
                String b = two[1].strip();
                if (!prices.containsKey(a) || !prices.containsKey(b) || a.equals(b)) {
                    log("discounts.txt 가격표에 없는 물건: " + row[0]);
                    return false;
                }
                if (inBundle.contains(a) || inBundle.contains(b)) {
                    log("discounts.txt 물건 하나는 묶음 하나에만: " + row[0]);
                    return false;
                }
                // 묶음 가격은 두 가격 합보다 싸고(할인), 둘 중 비싼 것보다는 비싸거나 같아야 한다
                // → 그래야 물건을 더 담았는데 합계가 내려가는 일이 없다. 내려갈 수 있으면 정답 조합도
                //   담는 순서에 따라 중간에 5만 원을 넘어 실패할 수 있다
                //   (예: 물병 8000 · 컵 3000 묶음이 5000이면 물병만 담으면 8000, 컵을 더 담으면 5000으로 내려감)
                int pa = prices.get(a);
                int pb = prices.get(b);
                int bundle = Integer.parseInt(row[1]);
                if (bundle >= pa + pb || bundle < Math.max(pa, pb)) {
                    log("discounts.txt 묶음 가격은 " + Math.max(pa, pb) + " 이상 " + (pa + pb) + " 미만: " + row[0] + "|" + bundle);
                    return false;
                }
                inBundle.add(a);
                inBundle.add(b);
                bundles.add(new String[] { a, b });
                bundlePrices.add(bundle);
            }
        } catch (IOException e) {
            log("데이터 파일 읽기 실패: " + e.getMessage());
            return false;
        } catch (NumberFormatException e) {
            log("가격은 숫자만: " + e.getMessage());
            return false;
        }
        if (prices.size() < ON_FLOOR) {
            log("prices.txt 물건이 " + ON_FLOOR + "개보다 적음: " + prices.size() + "개");
            return false;
        }
        return true;
    }

    private boolean ready() {
        return dataOk && spots.size() == ON_FLOOR && counters > 0;
    }

    @Override
    public void onEnter() {
        if (!ready()) {
            sendClue("가게", "가게 문이 닫혀 있다. (데이터 파일 · 물건 자리 문제 — 서버 창 확인)");
            return;
        }
        if (onFloor == null) {
            newRound();     // 처음 들어올 때 한 번. 나갔다 와도 그대로 (실패했을 때만 새로)
        }
        sendShop();         // 러너 화면은 방을 옮기면 물건을 지우므로 들어올 때마다 다시
        if (isCleared()) {
            return;
        }
        String text = "물건 " + ON_FLOOR + "개가 놓여 있다. 4만 원 이상 5만 원 이하로 담아 계산대로! (가격은 관찰자 책에)";
        if (!cart.isEmpty()) {
            text += " 장바구니: " + String.join(", ", cart);
        }
        sendClue("가게", text);
    }

    @Override
    public void onLeave() {
        stage = STAGE_NONE;     // 창은 GameRoom이 닫아 줌
    }

    @Override
    public void onInspect(int x, int y, String dir) {
        if (!ready() || onFloor == null) {
            return;
        }
        boolean atCounter = map.getTile(x, y) == MazeMap.COUNTER;
        int i = spotAt(x, y);
        if (isCleared()) {
            if (atCounter) {
                sendClue("계산대", "계산은 이미 끝났다.");
            }
            return;
        }
        if (atCounter) {
            if (cart.isEmpty()) {
                sendClue("계산대", "아직 아무것도 담지 않았다.");
                return;
            }
            stage = STAGE_PAY;
            openMiniGame(Protocol.MG_CONFIRM, "담은 물건 " + cart.size() + "개를 계산할까요? (4만 ~ 5만 원이 아니면 목숨 -1)");
        } else if (i >= 0 && onFloor[i] != null) {
            stage = STAGE_PICK;
            chosen = i;
            openMiniGame(Protocol.MG_CONFIRM, onFloor[i] + "을(를) 담을까요? (5만 원을 넘으면 목숨 -1)");
        }
    }

    @Override
    public void onAnswer(String text) {
        if (!isMiniGameOpen() || isCleared() || stage == STAGE_NONE) {
            return;
        }
        int now = stage;
        stage = STAGE_NONE;
        if (!text.equals(Protocol.MG_YES)) {
            closeMiniGame();    // 아니오 (그 밖의 답도 판정하지 않고 닫기)
            return;
        }
        if (now == STAGE_PICK) {
            String item = onFloor[chosen];
            if (item == null) {
                closeMiniGame();
                return;
            }
            onFloor[chosen] = null;
            cart.add(item);
            closeMiniGame();
            sendShop();
            if (total() > MAX_TOTAL) {
                sendClue("가게", item + "을(를) 담자 장바구니가 5만 원을 넘었다!");
                fail();         // → 살아 있으면 reset()
            } else {
                sendClue("가게", item + "을(를) 담았다. 장바구니: " + String.join(", ", cart));
            }
        } else {
            int t = total();
            if (t >= MIN_TOTAL && t <= MAX_TOTAL) {
                clear();        // 창은 GameRoom이 닫아 줌
                openAllDoors();
                sendClue("계산대", "딩동! 합계 " + t + "원. 계산 완료. 어디선가 문이 열리는 소리가 났다.");
            } else {
                sendClue("계산대", "합계 " + t + "원. 4만 원보다 적다!");
                fail();
            }
        }
    }

    // 실패 → 장바구니 비우고 물건 새로
    @Override
    public void reset() {
        stage = STAGE_NONE;
        newRound();
        sendShop();
        sendClue("가게", "점원이 물건을 모두 다시 진열했다. 새 물건 " + ON_FLOOR + "개! 장바구니는 비었다.");
    }

    // ---------------- 뽑기 · 계산 ----------------

    // 물건을 섞어 앞에서 8개 → 4만 ~ 5만 원이 되는 조합이 있을 때까지 다시 (몇 번 해도 없으면 서버 창에 남기고 그대로)
    private void newRound() {
        cart.clear();
        List<String> names = new ArrayList<>(prices.keySet());
        for (int t = 0; t < PICK_TRIES; t++) {
            Collections.shuffle(names, random);
            List<String> eight = names.subList(0, ON_FLOOR);
            if (hasAnswer(eight)) {
                break;
            }
            if (t == PICK_TRIES - 1) {
                log("4만 ~ 5만 원 조합이 있게 뽑지 못함 (가격표 확인)");
            }
        }
        onFloor = new String[ON_FLOOR];
        for (int i = 0; i < ON_FLOOR; i++) {
            onFloor[i] = names.get(i);
        }
    }

    // 8개로 만들 수 있는 조합(2^8 = 256가지)을 모두 계산해서 4만 ~ 5만 원이 하나라도 있는지
    private boolean hasAnswer(List<String> items) {
        for (int mask = 1; mask < (1 << items.size()); mask++) {
            List<String> pick = new ArrayList<>();
            for (int i = 0; i < items.size(); i++) {
                if ((mask & (1 << i)) != 0) {
                    pick.add(items.get(i));
                }
            }
            int t = totalOf(pick);
            if (t >= MIN_TOTAL && t <= MAX_TOTAL) {
                return true;
            }
        }
        return false;
    }

    private int total() {
        return totalOf(cart);
    }

    // 가격 합 - 할인 (묶음 두 물건이 둘 다 있으면 두 가격 대신 묶음 가격)
    private int totalOf(List<String> items) {
        int sum = 0;
        for (String item : items) {
            sum += prices.get(item);
        }
        for (int b = 0; b < bundles.size(); b++) {
            String[] two = bundles.get(b);
            if (items.contains(two[0]) && items.contains(two[1])) {
                sum -= prices.get(two[0]) + prices.get(two[1]) - bundlePrices.get(b);
            }
        }
        return sum;
    }

    // 러너에게 물건 목록 (자리 순서, 빈칸 = 담음)
    private void sendShop() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < ON_FLOOR; i++) {
            if (i > 0) {
                sb.append(',');
            }
            if (onFloor[i] != null) {
                sb.append(onFloor[i]);
            }
        }
        sendToRunner(Protocol.SHOP + sb);
    }

    // (x, y)가 몇 번째 물건 자리인지 (아니면 -1)
    private int spotAt(int x, int y) {
        for (int i = 0; i < spots.size(); i++) {
            if (spots.get(i)[0] == x && spots.get(i)[1] == y) {
                return i;
            }
        }
        return -1;
    }
}
