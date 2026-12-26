package downloadrouter.support;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

/** 실제로 흐르지만 원하는 만큼 건너뛸 수 있는 시계. */
public final class TestClock extends Clock {

    private volatile Duration skipped = Duration.ZERO;

    public void skip(Duration duration) {
        skipped = skipped.plus(duration);
    }

    @Override
    public Instant instant() {
        return Instant.now().plus(skipped);
    }

    @Override
    public ZoneId getZone() {
        return ZoneOffset.UTC;
    }

    @Override
    public Clock withZone(ZoneId zone) {
        return this;
    }
}
