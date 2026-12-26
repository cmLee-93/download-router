package downloadrouter.engine;

import java.time.Duration;

/**
 * 엔진이 기다리는 시간. 시험할 때 짧게 바꿀 수 있도록 한곳에 모았다.
 *
 * @param checkInterval     받는 중인 파일을 확인하는 간격
 * @param stableFor         크기가 이만큼 변하지 않아야 다 받은 것으로 본다
 * @param originWait        브라우저가 출처 표시를 붙일 때까지 기다리는 최대 시간
 * @param vanishWait        원래 파일이 사라졌을 때 실제로 지운 것인지 확인하기까지 기다리는 시간
 * @param settleInterval    남겨 둔 원래 파일을 지울 때가 되었는지 확인하는 간격
 * @param reconnectInterval 지켜볼 폴더가 없을 때 다시 확인하는 간격
 * @param retryDelay        실패한 파일을 다시 시도하기까지의 시간. 실패할 때마다 두 배로 늘어난다
 */
public record Timing(
        Duration checkInterval,
        Duration stableFor,
        Duration originWait,
        Duration vanishWait,
        Duration settleInterval,
        Duration reconnectInterval,
        Duration retryDelay
) {

    public static Timing standard() {
        return new Timing(
                Duration.ofMillis(250),
                Duration.ofMillis(500),
                Duration.ofSeconds(3),
                Duration.ofSeconds(2),
                Duration.ofSeconds(30),
                Duration.ofSeconds(10),
                Duration.ofSeconds(5)
        );
    }
}
