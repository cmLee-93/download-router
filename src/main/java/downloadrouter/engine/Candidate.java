package downloadrouter.engine;

import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;

/** 다운로드 폴더에 새로 나타나 아직 어떻게 할지 정하지 않은 파일. */
final class Candidate {

    enum Arrival {
        /** 브라우저가 임시 파일의 이름을 바꿔 완성했다. */
        FROM_BROWSER,
        /** 압축을 풀었거나, 직접 옮겼거나, 다른 프로그램이 저장했다. */
        OTHERWISE,
        /** 프로그램이 꺼져 있던 동안 나타나 과정을 보지 못했다. */
        UNSEEN,
        /** 맞는 규칙이 없어 남겨 두었다가, 규칙이 바뀌어 다시 확인한다. */
        RECONSIDERED
    }

    private static final Duration GIVE_UP_AFTER = Duration.ofDays(1);

    final Path path;
    final Arrival arrival;
    final Instant foundAt;
    Instant nextCheck;
    boolean busy;
    int failures;

    Candidate(Path path, Arrival arrival, Instant foundAt) {
        this.path = path;
        this.arrival = arrival;
        this.foundAt = foundAt;
        this.nextCheck = foundAt;
    }

    String fileName() {
        return path.getFileName().toString();
    }

    boolean isDue(Instant now) {
        return !busy && !now.isBefore(nextCheck);
    }

    boolean hasWaited(Duration duration, Instant now) {
        return !now.isBefore(foundAt.plus(duration));
    }

    boolean shouldGiveUp(Instant now) {
        return hasWaited(GIVE_UP_AFTER, now);
    }

    /** 오래 걸리는 파일일수록 뜸하게 확인한다. */
    void checkAgainLater(Duration interval, Instant now) {
        long factor = hasWaited(Duration.ofMinutes(5), now) ? 60 : hasWaited(Duration.ofSeconds(30), now) ? 8 : 1;
        nextCheck = now.plus(interval.multipliedBy(factor));
    }

    void retryAfterFailure(Duration delay, Instant now) {
        busy = false;
        failures++;
        nextCheck = now.plus(delay.multipliedBy(1L << Math.min(failures - 1, 10)));
    }
}
