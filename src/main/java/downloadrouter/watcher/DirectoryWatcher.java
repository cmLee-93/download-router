package downloadrouter.watcher;

import java.io.IOException;
import java.nio.file.ClosedWatchServiceException;
import java.nio.file.Files;
import java.nio.file.NotDirectoryException;
import java.nio.file.Path;
import java.nio.file.WatchEvent;
import java.nio.file.WatchKey;
import java.nio.file.WatchService;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.FileTime;

import static java.nio.file.StandardWatchEventKinds.ENTRY_CREATE;
import static java.nio.file.StandardWatchEventKinds.ENTRY_DELETE;
import static java.nio.file.StandardWatchEventKinds.OVERFLOW;

/**
 * 폴더 하나를 지켜보다가 파일이 나타나거나 사라지면 알린다. 하위 폴더는 보지 않는다.
 * Windows는 이름 변경을 "이전 이름이 사라짐"과 "새 이름이 나타남"으로 나누어 순서대로 알려 준다.
 */
public final class DirectoryWatcher implements AutoCloseable {

    public interface Listener {

        void appeared(Path path);

        void disappeared(Path path);

        /** 변화가 한꺼번에 몰려 일부를 놓쳤다. 폴더를 직접 다시 확인해야 한다. */
        default void missedSome() {
        }

        /** 폴더가 지워지거나 드라이브가 빠져 더는 지켜볼 수 없다. */
        default void lost() {
        }
    }

    private final Path directory;
    private final Listener listener;
    private final FileTime createdAt;
    private final WatchService watchService;

    public DirectoryWatcher(Path directory, Listener listener) throws IOException {
        if (!Files.isDirectory(directory)) {
            throw new NotDirectoryException(directory.toString());
        }
        this.directory = directory;
        this.listener = listener;
        this.createdAt = creationTime(directory);
        this.watchService = directory.getFileSystem().newWatchService();
        directory.register(watchService, ENTRY_CREATE, ENTRY_DELETE);
    }

    /** 별도 스레드에서 지켜보기 시작한다. */
    public void start() {
        Thread.ofPlatform().name("directory-watcher").daemon().start(this::watch);
    }

    /**
     * 처음 등록한 폴더가 아직 그 경로에 있으면 true.
     * 폴더의 이름이 바뀌면 Windows는 바뀐 폴더의 변화를 계속 알려 줄 뿐, 옮겨졌다고 알려 주지는 않는다.
     */
    public boolean isInPlace() {
        try {
            return creationTime(directory).equals(createdAt);
        } catch (IOException e) {
            return false;
        }
    }

    private static FileTime creationTime(Path directory) throws IOException {
        return Files.readAttributes(directory, BasicFileAttributes.class).creationTime();
    }

    private void watch() {
        try {
            while (true) {
                WatchKey key = watchService.take();
                key.pollEvents().forEach(this::deliver);

                if (!key.reset()) {
                    listener.lost();
                    return;
                }
            }
        } catch (InterruptedException | ClosedWatchServiceException e) {
            // 프로그램이 끝나거나 다른 폴더로 바꿀 때 정상적으로 도착하는 곳이다.
        }
    }

    private void deliver(WatchEvent<?> event) {
        if (event.kind() == OVERFLOW) {
            listener.missedSome();
            return;
        }

        Path path = directory.resolve((Path) event.context());
        if (event.kind() == ENTRY_CREATE) {
            listener.appeared(path);
        } else {
            listener.disappeared(path);
        }
    }

    @Override
    public void close() throws IOException {
        watchService.close();
    }
}
