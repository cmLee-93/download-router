package downloadrouter.watcher;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

@DisplayName("DirectoryWatcher 테스트")
class DirectoryWatcherTest {

    @TempDir
    Path tempDirectory;

    // 존재하는 디렉터리는 정상적으로 감시 대상으로 등록할 수 있어야 한다.
    @Test
    @DisplayName("존재하는 디렉터리는 정상적으로 감시 대상으로 등록할 수 있다")
    void shouldCreateWatcherForExistingDirectory() {
        assertDoesNotThrow(() -> {
            try (DirectoryWatcher watcher = new DirectoryWatcher(tempDirectory, path -> {})) {
            }
        });
    }

    // 존재하지 않는 디렉터리를 감시 대상으로 지정하면 예외가 발생해야 한다.
    @Test
    @DisplayName("존재하지 않는 디렉터리는 감시 대상으로 사용할 수 없다")
    void shouldRejectNonExistingDirectory() {
        Path missingDirectory = tempDirectory.resolve("missing");
        assertThrows(IllegalArgumentException.class, () -> new DirectoryWatcher(missingDirectory, path -> {}));
    }

    // 일반 파일은 감시 디렉터리로 사용할 수 없어야 한다.
    @Test
    @DisplayName("일반 파일은 감시 디렉터리로 사용할 수 없다")
    void shouldRejectFileAsWatchDirectory() throws IOException {
        Path file = Files.createFile(tempDirectory.resolve("test.txt"));
        assertThrows(IllegalArgumentException.class, () -> new DirectoryWatcher(file, path -> {}));
    }

    // 감시 중인 디렉터리에 새 파일이 생성되면 생성된 경로를 전달해야 한다.
    @Test
    @DisplayName("새 파일이 생성되면 생성된 경로를 전달한다")
    void shouldNotifyWhenFileIsCreated() throws Exception {
        ArrayBlockingQueue<Path> createdPaths = new ArrayBlockingQueue<>(1);

        try (DirectoryWatcher watcher = new DirectoryWatcher(tempDirectory, createdPaths::offer)) {
            Thread watcherThread = new Thread(watcher::start, "directory-watcher-test");
            watcherThread.start();

            Path createdFile = Files.createFile(tempDirectory.resolve("test.txt"));
            Path detectedPath = createdPaths.poll(2, TimeUnit.SECONDS);

            assertEquals(createdFile, detectedPath);
        }
    }
}
