package downloadrouter.processing;

import downloadrouter.processing.DownloadCompletionChecker.Status;
import downloadrouter.support.TestClock;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

@DisplayName("DownloadCompletionChecker 테스트")
class DownloadCompletionCheckerTest {

    private static final Duration STABLE = Duration.ofMinutes(1);

    @TempDir
    Path tempDirectory;

    private final TestClock clock = new TestClock();
    private final DownloadCompletionChecker checker = new DownloadCompletionChecker(STABLE, clock);

    @Test
    @DisplayName("없는 파일이나 폴더는 확인 대상에서 뺀다")
    void shouldReportMissing() {
        assertEquals(Status.MISSING, checker.check(tempDirectory));
        assertEquals(Status.MISSING, checker.check(tempDirectory.resolve("없음.zip")));
    }

    @Test
    @DisplayName("크기가 정해진 시간 동안 그대로여야 다 받은 것으로 본다")
    void shouldWaitUntilStable() throws Exception {
        Path file = Files.writeString(tempDirectory.resolve("자료.zip"), "절반");

        assertEquals(Status.IN_PROGRESS, checker.check(file));
        clock.skip(STABLE.minusSeconds(5));
        Files.writeString(file, "절반보다 많이 받음");
        assertEquals(Status.IN_PROGRESS, checker.check(file));
        clock.skip(STABLE.minusSeconds(5));
        assertEquals(Status.IN_PROGRESS, checker.check(file));
        clock.skip(Duration.ofSeconds(10));
        assertEquals(Status.COMPLETE, checker.check(file));
    }

    @Test
    @DisplayName("브라우저가 자리만 잡아 둔 빈 파일은 아무리 기다려도 다 받은 것으로 보지 않는다")
    void shouldNotAcceptEmptyFile() throws Exception {
        Path file = Files.createFile(tempDirectory.resolve("자료.zip"));

        checker.check(file);
        clock.skip(STABLE.multipliedBy(10));
        assertEquals(Status.IN_PROGRESS, checker.check(file));
    }

    @Test
    @DisplayName("크기가 그대로여도 다른 프로그램이 쓰는 중이면 기다린다")
    void shouldWaitForWriter() throws Exception {
        Path file = Files.writeString(tempDirectory.resolve("공간을 미리 잡은 파일.mkv"), "content");
        checker.check(file);
        clock.skip(STABLE.multipliedBy(2));

        try (FileChannel ignored = FileChannel.open(file, StandardOpenOption.WRITE)) {
            assertEquals(Status.IN_PROGRESS, checker.check(file));
        }
        assertEquals(Status.COMPLETE, checker.check(file));
    }

    @Test
    @DisplayName("백신이나 뷰어가 읽는 중인 것은 방해가 되지 않는다")
    void shouldIgnoreReader() throws Exception {
        Path file = Files.writeString(tempDirectory.resolve("자료.zip"), "content");
        checker.check(file);
        clock.skip(STABLE.multipliedBy(2));

        try (FileChannel ignored = FileChannel.open(file, StandardOpenOption.READ)) {
            assertEquals(Status.COMPLETE, checker.check(file));
        }
    }

    @Test
    @DisplayName("안정 시간은 음수일 수 없다")
    void shouldRejectNegativeDuration() {
        assertThrows(IllegalArgumentException.class, () -> new DownloadCompletionChecker(Duration.ofSeconds(-1), clock));
    }
}
