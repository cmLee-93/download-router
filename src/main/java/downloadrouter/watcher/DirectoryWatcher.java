package downloadrouter.watcher;

import java.io.IOException;
import java.nio.file.*;
import java.util.function.Consumer;

import static java.nio.file.StandardWatchEventKinds.ENTRY_CREATE;
import static java.nio.file.StandardWatchEventKinds.OVERFLOW;

public class DirectoryWatcher implements AutoCloseable {

    private final Path directory;
    private final WatchService watchService;
    private final Consumer<Path> onCreated;
    private volatile boolean running;

    public DirectoryWatcher(Path directory, Consumer<Path> onCreated) throws IOException {
        this.directory = directory;
        this.onCreated = onCreated;
        this.watchService = FileSystems.getDefault().newWatchService();

        validateDirectory();
        directory.register(watchService, ENTRY_CREATE);
    }

    public void start() {
        running = true;

        while (running) {
            WatchKey key;

            try {
                key = watchService.take();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            } catch (ClosedWatchServiceException e) {
                break;
            }

            for (WatchEvent<?> event : key.pollEvents()) {
                WatchEvent.Kind<?> kind = event.kind();

                if (kind == OVERFLOW) {
                    System.out.println("[Watcher] 이벤트가 유실되었습니다.");
                    continue;
                }

                if (kind == ENTRY_CREATE) {
                    Path createdPath = resolveCreatedPath(event);
                    onCreated.accept(createdPath);
                }
            }

            boolean valid = key.reset();

            if (!valid) {
                System.out.println("[Watcher] 디렉터리 감시를 계속할 수 없습니다: " + directory);
                break;
            }
        }

        running = false;
    }

    private Path resolveCreatedPath(WatchEvent<?> event) {
        @SuppressWarnings("unchecked")
        WatchEvent<Path> pathEvent = (WatchEvent<Path>) event;
        return directory.resolve(pathEvent.context());
    }

    private void validateDirectory() {
        if (!Files.exists(directory)) {
            throw new IllegalArgumentException("감시할 디렉터리가 존재하지 않습니다: " + directory);
        }

        if (!Files.isDirectory(directory)) {
            throw new IllegalArgumentException("감시 대상이 디렉터리가 아닙니다: " + directory);
        }
    }

    @Override
    public void close() throws IOException {
        running = false;
        watchService.close();
    }
}
