package downloadrouter.processing;

import com.sun.nio.file.ExtendedOpenOption;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.FileTime;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

/**
 * 파일을 다 받았는지 판단한다.
 * 기다리지 않고 지금 상태만 답하므로, 여러 파일을 한 스레드에서 번갈아 확인할 수 있다.
 */
public final class DownloadCompletionChecker {

    public enum Status {
        /** 파일이 사라졌거나 일반 파일이 아니다. */
        MISSING,
        /** 아직 받는 중이거나 다른 프로그램이 쓰는 중이다. */
        IN_PROGRESS,
        /** 정리해도 된다. */
        COMPLETE
    }

    private record Observation(long size, FileTime modifiedAt, Instant unchangedSince) {
    }

    private final Duration stableDuration;
    private final Clock clock;
    private final Map<Path, Observation> observations = new HashMap<>();

    public DownloadCompletionChecker(Duration stableDuration, Clock clock) {
        if (stableDuration.isNegative()) {
            throw new IllegalArgumentException("안정 시간은 0 이상이어야 합니다.");
        }
        this.stableDuration = stableDuration;
        this.clock = Objects.requireNonNull(clock);
    }

    public Status check(Path path) {
        BasicFileAttributes attributes;
        try {
            attributes = Files.readAttributes(path, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
        } catch (NoSuchFileException e) {
            forget(path);
            return Status.MISSING;
        } catch (IOException e) {
            return Status.IN_PROGRESS;
        }

        if (!attributes.isRegularFile()) {
            forget(path);
            return Status.MISSING;
        }

        // Firefox 등은 받기 전에 최종 이름으로 빈 파일을 먼저 만든다.
        if (attributes.size() == 0 || !isStable(path, attributes) || isBeingWritten(path)) {
            return Status.IN_PROGRESS;
        }
        return Status.COMPLETE;
    }

    public void forget(Path path) {
        observations.remove(path);
    }

    private boolean isStable(Path path, BasicFileAttributes attributes) {
        Instant now = clock.instant();
        Observation previous = observations.get(path);

        if (previous == null
                || previous.size() != attributes.size()
                || !previous.modifiedAt().equals(attributes.lastModifiedTime())) {
            observations.put(path, new Observation(attributes.size(), attributes.lastModifiedTime(), now));
            return stableDuration.isZero();
        }
        return !previous.unchangedSince().plus(stableDuration).isAfter(now);
    }

    /**
     * 다른 프로그램이 쓰기용으로 열어 둔 파일이면 true.
     * 공간을 미리 잡아 두는 프로그램은 받는 중에도 크기가 변하지 않으므로 크기만으로는 알 수 없다.
     * 읽기만 하는 프로그램(백신, 뷰어)은 방해가 되지 않는다.
     */
    private boolean isBeingWritten(Path path) {
        try (FileChannel ignored = FileChannel.open(path, StandardOpenOption.READ, ExtendedOpenOption.NOSHARE_WRITE)) {
            return false;
        } catch (IOException e) {
            return true;
        }
    }
}
