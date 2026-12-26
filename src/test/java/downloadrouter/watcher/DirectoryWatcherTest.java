package downloadrouter.watcher;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.NotDirectoryException;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("DirectoryWatcher 테스트")
class DirectoryWatcherTest {

    @TempDir
    Path tempDirectory;

    private final BlockingQueue<String> events = new LinkedBlockingQueue<>();
    private final DirectoryWatcher.Listener listener = new DirectoryWatcher.Listener() {
        @Override
        public void appeared(Path path) {
            events.add("+" + path.getFileName());
        }

        @Override
        public void disappeared(Path path) {
            events.add("-" + path.getFileName());
        }

        @Override
        public void lost() {
            events.add("lost");
        }
    };

    @Test
    @DisplayName("없는 폴더나 일반 파일은 지켜볼 수 없다")
    void shouldRejectNonDirectory() throws Exception {
        Path file = Files.createFile(tempDirectory.resolve("파일.txt"));

        assertThrows(NotDirectoryException.class, () -> new DirectoryWatcher(file, listener));
        assertThrows(NotDirectoryException.class, () -> new DirectoryWatcher(tempDirectory.resolve("없음"), listener));
    }

    @Test
    @DisplayName("이름을 바꾸면 이전 이름이 사라지고 새 이름이 나타난 순서로 알린다")
    void shouldReportRenameInOrder() throws Exception {
        try (DirectoryWatcher watcher = new DirectoryWatcher(tempDirectory, listener)) {
            watcher.start();

            Path temporary = Files.createFile(tempDirectory.resolve("자료.zip.crdownload"));
            Files.move(temporary, tempDirectory.resolve("자료.zip"));

            assertEquals("+자료.zip.crdownload", next());
            assertEquals("-자료.zip.crdownload", next());
            assertEquals("+자료.zip", next());
        }
    }

    @Test
    @DisplayName("하위 폴더 안에서 일어난 일은 알리지 않는다")
    void shouldIgnoreSubdirectories() throws Exception {
        Path subdirectory = Files.createDirectory(tempDirectory.resolve("하위"));

        try (DirectoryWatcher watcher = new DirectoryWatcher(tempDirectory, listener)) {
            watcher.start();
            Files.createFile(subdirectory.resolve("자료.zip"));

            assertNull(events.poll(300, TimeUnit.MILLISECONDS));
        }
    }

    @Test
    @DisplayName("지켜보던 폴더가 지워지면 알린다")
    void shouldReportLostDirectory() throws Exception {
        Path directory = Files.createDirectory(tempDirectory.resolve("곧 지울 폴더"));

        try (DirectoryWatcher watcher = new DirectoryWatcher(directory, listener)) {
            watcher.start();
            Files.delete(directory);

            assertEquals("lost", next());
        }
    }

    @Test
    @DisplayName("지켜보던 폴더의 이름이 바뀌면 그 자리에 새 폴더가 생겨도 다른 폴더로 본다")
    void shouldNoticeReplacedDirectory() throws Exception {
        Path directory = Files.createDirectory(tempDirectory.resolve("Download"));
        // 만든 시각은 몇 밀리초 단위로 끊어지므로, 실제처럼 오래전에 만든 폴더로 시험한다.
        Files.setAttribute(directory, "creationTime", FileTime.from(Instant.now().minus(Duration.ofDays(1))));

        try (DirectoryWatcher watcher = new DirectoryWatcher(directory, listener)) {
            assertTrue(watcher.isInPlace());

            Files.move(directory, tempDirectory.resolve("옛 다운로드"));
            assertFalse(watcher.isInPlace());

            Files.createDirectory(directory);
            assertFalse(watcher.isInPlace());
        }
    }

    private String next() throws InterruptedException {
        return events.poll(3, TimeUnit.SECONDS);
    }
}
