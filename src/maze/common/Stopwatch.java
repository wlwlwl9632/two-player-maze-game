package maze.common;

// 10.00초 맞추기 스톱워치 공식 (지형주, 공통 부품 ④). 서버 판정과 러너 화면이 이 한 곳을 같이 쓴다
// → 두 곳에 따로 쓰면 한쪽만 고쳤을 때 "화면엔 10.00인데 실패"가 생긴다
//
// 화면 시간: 9초까지는 실제 시간 그대로, 9초가 넘으면 5배 느리게 (×0.2)
//   실제 9초 → 9.00   실제 14초 → 10.00   실제 19초 → 11.00
// 느려지는 이유: 10초 근처에서 맞추기 쉽게 + 네트워크로 답이 늦게 닿는 시간도 화면 시간으로는 1/5로 줄어든다
// 해킹 도움을 받으면 9초 뒤에 10배 느리게 (×0.1). 나누는 수(divide)는 서버가 MINIGAME_UPDATE로 알려 준다
//
// 0.01초 단위 정수(hundredths)로 다룬다. 1000 = 10.00초
// 소수(double) 대신 정수 나눗셈을 쓰는 이유: 0.2 같은 소수는 컴퓨터에서 딱 떨어지지 않아 9.99/10.00 경계가 흔들릴 수 있다
public class Stopwatch {

    public static final long SLOW_AFTER_MS = 9000;   // 이 시간(실제 ms)부터 느려짐
    public static final int SLOW_DIVIDE = 5;         // 느려진 뒤에는 실제 시간을 5로 나눔 (= ×0.2)
    public static final int ASSIST_DIVIDE = 10;      // 해킹 도움을 받으면 10으로 나눔 (= ×0.1)

    // 실제로 흐른 ms → 화면 시간 (ms)
    public static long gameMs(long realMs, int divide) {
        if (realMs <= 0) {
            return 0;
        }
        if (realMs <= SLOW_AFTER_MS) {
            return realMs;
        }
        return SLOW_AFTER_MS + (realMs - SLOW_AFTER_MS) / divide;
    }

    // 화면 시간 (ms) → 그때까지 실제로 흘러야 하는 ms (gameMs의 반대)
    public static long realMs(long gameMs, int divide) {
        if (gameMs <= SLOW_AFTER_MS) {
            return gameMs;
        }
        return SLOW_AFTER_MS + (gameMs - SLOW_AFTER_MS) * divide;
    }

    // 실제로 흐른 ms → 화면 시간 (0.01초 단위, 0.01초 아래는 버림)
    // 반올림하지 않는 이유: 9.996초가 화면에 "10.00"으로 보였는데 판정은 9.99가 되는 일을 막기 위해
    //                     (화면 · 판정 둘 다 이 함수 → 둘 다 버림)
    public static int hundredths(long realMs, int divide) {
        return (int) (gameMs(realMs, divide) / 10);
    }

    public static int hundredths(long realMs) {
        return hundredths(realMs, SLOW_DIVIDE);
    }

    // 화면 시간(0.01초 단위) → 그때까지 실제로 흘러야 하는 ms (안 멈췄을 때 언제 끝낼지 계산)
    public static long realMsFor(int hundredths, int divide) {
        return realMs(hundredths * 10L, divide);
    }

    public static long realMsFor(int hundredths) {
        return realMsFor(hundredths, SLOW_DIVIDE);
    }

    // 스톱워치가 도는 중에 나누는 수가 바뀔 때 새 시작 시각
    // 시작 시각을 그대로 두면 9초 뒤에는 숫자가 뒤로 튄다 (예: 실제 12초 9.60 → 9.30)
    // → 지금 화면 숫자가 새 공식에서도 같은 값이 되도록 시작 시각을 옮긴다 (9초 전이면 그대로)
    // 서버와 러너 화면이 둘 다 이 함수로 옮기므로, 바뀐 뒤에도 같은 숫자에서 이어서 느리게 올라간다
    public static long shiftedStart(long start, long now, int oldDivide, int newDivide) {
        long shown = gameMs(now - start, oldDivide);
        return now - realMs(shown, newDivide);
    }

    // 1000 → "10.00",  995 → "9.95"
    public static String format(int hundredths) {
        return String.format("%d.%02d", hundredths / 100, hundredths % 100);
    }
}
