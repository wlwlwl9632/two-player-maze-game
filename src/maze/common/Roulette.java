package maze.common;

// 룰렛 777의 그림 목록 · 칸 속도 (지형주, 공통 부품 ④). 서버(그림 확인)와 러너 화면(돌리기)이 같이 쓴다
//
// 칸 3개. 1칸은 1배, 2칸은 2배, 3칸은 4배 빠르게 그림이 바뀐다
// 1배 = 방 파일 speed= (ms, 그림 하나가 보이는 시간. 기본 400 → 2칸 200 · 3칸 100)
// 해킹이 성공하면 서버가 speed를 2배로 늘려 MINIGAME_UPDATE로 보냄 → 모든 칸이 50% 느려짐 (RouletteGimmick.onAssist)
//
// 멈춘 그림은 러너 화면이 정해서 보낸다 (ANSWER:칸번호:그림). 서버는 순서 · 있는 그림인지 · 7인지만 확인
// → 그림이 0.1초마다 바뀌어서, 서버 시계로 정하면 네트워크가 조금만 늦어도 "화면은 7인데 실패"가 된다
public class Roulette {

    public static final String SEVEN = "7";
    // 맑은 고딕에 있는 기호만 (이모지는 Windows 기본 글꼴에서 □로 나올 수 있음)
    public static final String[] SYMBOLS = { SEVEN, "★", "♠", "♥", "◆", "●", "▲" };
    public static final int REELS = 3;
    public static final int DEFAULT_SPEED = 400;
    private static final int[] SPEED_UP = { 1, 2, 4 };   // 칸마다 몇 배 빠른지

    // 칸 reel(0부터)에서 그림 하나가 보이는 시간 (ms)
    public static long interval(int speed, int reel) {
        return Math.max(1, speed / SPEED_UP[reel]);
    }

    // 있는 그림인지 (서버가 러너가 보낸 그림을 확인할 때)
    public static boolean isSymbol(String s) {
        for (String symbol : SYMBOLS) {
            if (symbol.equals(s)) {
                return true;
            }
        }
        return false;
    }
}
