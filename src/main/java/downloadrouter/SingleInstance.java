package downloadrouter;

import downloadrouter.watcher.DirectoryWatcher;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.channels.OverlappingFileLockException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Duration;
import java.util.Arrays;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * 프로그램이 하나만 실행되게 한다. 두 개가 같은 폴더를 정리하면 서로 방해하기 때문이다.
 * 이미 실행 중일 때 또 실행하면, 요청 파일을 남겨 먼저 켜진 쪽이 창을 열거나 끝내게 한다.
 */
final class SingleInstance implements AutoCloseable {

    enum Request {
        SHOW,
        QUIT
    }

    private static final Logger LOG = Logger.getLogger(SingleInstance.class.getName());
    private static final Duration QUIT_CHECK_INTERVAL = Duration.ofMillis(100);

    private final Path requests;
    private final FileChannel channel;
    private final FileLock lock;
    private DirectoryWatcher watcher;

    private SingleInstance(Path requests, FileChannel channel, FileLock lock) {
        this.requests = requests;
        this.channel = channel;
        this.lock = lock;
    }

    /** 이미 실행 중인 프로그램이 있으면 비어 있다. 프로그램이 갑자기 꺼져도 잠금은 Windows가 풀어 준다. */
    static Optional<SingleInstance> acquire(Path home) throws IOException {
        Path requests = Files.createDirectories(home.resolve("requests"));
        FileChannel channel = FileChannel.open(
                home.resolve("running.lock"), StandardOpenOption.CREATE, StandardOpenOption.WRITE
        );
        try {
            FileLock lock = channel.tryLock();
            if (lock != null) {
                SingleInstance instance = new SingleInstance(requests, channel, lock);
                instance.discardOldRequests();
                return Optional.of(instance);
            }
        } catch (OverlappingFileLockException e) {
            // 같은 프로세스에서 이미 잠갔다.
        }
        channel.close();
        return Optional.empty();
    }

    static void send(Path home, Request request) throws IOException {
        Path file = home.resolve("requests").resolve(request.name());
        Files.deleteIfExists(file);
        Files.createFile(file);
    }

    /** 실행 중인 프로그램이 있으면 끝내고 기다린다. 제한 시간 안에 끝났거나 실행 중이 아니었으면 true. */
    static boolean quitRunning(Path home, Duration timeout) throws IOException, InterruptedException {
        long deadline = System.nanoTime() + timeout.toNanos();
        boolean requested = false;
        while (true) {
            Optional<SingleInstance> acquired = acquire(home);
            if (acquired.isPresent()) {
                acquired.get().close();
                return true;
            }
            if (System.nanoTime() > deadline) {
                return false;
            }
            if (!requested) {
                send(home, Request.QUIT);
                requested = true;
            }
            Thread.sleep(QUIT_CHECK_INTERVAL);
        }
    }

    void listen(Consumer<Request> listener) throws IOException {
        watcher = new DirectoryWatcher(requests, new DirectoryWatcher.Listener() {
            @Override
            public void appeared(Path file) {
                receive(file, listener);
            }

            @Override
            public void disappeared(Path file) {
            }
        });
        watcher.start();
    }

    @Override
    public void close() throws IOException {
        if (watcher != null) {
            watcher.close();
        }
        lock.release();
        channel.close();
    }

    private void receive(Path file, Consumer<Request> listener) {
        try {
            Files.deleteIfExists(file);
        } catch (IOException e) {
            LOG.log(Level.WARNING, "요청 파일을 지우지 못했습니다.", e);
        }
        Arrays.stream(Request.values())
                .filter(request -> request.name().equals(file.getFileName().toString()))
                .forEach(listener);
    }

    private void discardOldRequests() throws IOException {
        try (DirectoryStream<Path> files = Files.newDirectoryStream(requests)) {
            for (Path file : files) {
                Files.deleteIfExists(file);
            }
        }
    }
}
