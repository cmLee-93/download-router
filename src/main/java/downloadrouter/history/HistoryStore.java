package downloadrouter.history;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;

import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * 처리 기록을 한 줄에 하나씩 덧붙여 저장한다.
 * 같은 기록이 여러 번 나오면 마지막 줄이 현재 상태다. 도중에 전원이 꺼져도 마지막 줄만 버리면 되므로 앞의 기록은 안전하다.
 */
public final class HistoryStore implements AutoCloseable {

    private static final Logger LOG = Logger.getLogger(HistoryStore.class.getName());
    private static final Duration RETENTION = Duration.ofDays(365);
    private static final int COMPACT_MARGIN = 200;

    /** 이 시각보다 먼저 다운로드 폴더에 있던 파일은 자동으로 건드리지 않는다. */
    private record Baseline(String directory, long since) {
    }

    private record Line(RouteRecord record, Baseline baseline) {
    }

    private final Path file;
    private final Gson gson = new Gson();
    private final Map<String, RouteRecord> records = new LinkedHashMap<>();
    private final Map<Path, String> latestIdBySource = new HashMap<>();
    private final Map<Path, Instant> baselines = new HashMap<>();
    /** FileChannel은 쓰는 도중 스레드가 중단되면 닫혀 버려서, 종료하는 순간의 기록을 잃을 수 있다. */
    private FileOutputStream output;

    private HistoryStore(Path file) {
        this.file = file;
    }

    public static HistoryStore open(Path file) throws IOException {
        HistoryStore store = new HistoryStore(file);
        Files.createDirectories(file.toAbsolutePath().getParent());
        if (store.load()) {
            store.compact();
        }
        store.output = new FileOutputStream(file.toFile(), true);
        return store;
    }

    public synchronized void save(RouteRecord record) {
        remember(record);
        append(List.of(new Line(record, null)));
    }

    /** 최근에 처리한 순서대로 돌려준다. */
    public synchronized List<RouteRecord> newestFirst() {
        List<RouteRecord> sorted = new ArrayList<>(records.values());
        sorted.sort((a, b) -> Long.compare(b.routedAt(), a.routedAt()));
        return sorted;
    }

    public synchronized Optional<RouteRecord> find(String id) {
        return Optional.ofNullable(records.get(id));
    }

    public synchronized List<RouteRecord> inState(RouteState state) {
        return records.values().stream().filter(record -> record.state() == state).toList();
    }

    public synchronized List<RouteRecord> inBatch(String batch) {
        return records.values().stream().filter(record -> batch.equals(record.batch())).toList();
    }

    /** 이 경로를 가장 최근에 처리한 기록. */
    public synchronized Optional<RouteRecord> latestAt(Path source) {
        return Optional.ofNullable(latestIdBySource.get(source)).map(records::get);
    }

    public Optional<RouteRecord> keepingOriginalAt(Path source) {
        return latestAt(source).filter(record -> record.state() == RouteState.KEEPING_ORIGINAL);
    }

    /** 이미 어떻게 할지 정한 파일이면 true. 실패한 파일은 다시 시도할 수 있도록 제외한다. */
    public boolean isJudged(Path file, long size, long modifiedAt) {
        return latestAt(file)
                .filter(record -> record.state() != RouteState.FAILED)
                .filter(record -> record.describes(size, modifiedAt))
                .isPresent();
    }

    public synchronized Optional<Instant> baselineOf(Path directory) {
        return Optional.ofNullable(baselines.get(directory));
    }

    public synchronized void startBaseline(Path directory, Instant since) {
        baselines.put(directory, since);
        append(List.of(new Line(null, new Baseline(directory.toString(), since.toEpochMilli()))));
    }

    @Override
    public synchronized void close() throws IOException {
        output.close();
    }

    /** 기록을 읽고, 파일을 정돈해서 다시 써야 하면 true를 돌려준다. */
    private boolean load() throws IOException {
        if (Files.notExists(file)) {
            return false;
        }

        String content = new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
        int lines = 0;
        for (String text : content.split("\n")) {
            if (text.isBlank()) {
                continue;
            }
            lines++;
            try {
                Line line = gson.fromJson(text, Line.class);
                if (line.record() != null && line.record().state() != null) {
                    remember(line.record());
                } else if (line.baseline() != null) {
                    baselines.put(Path.of(line.baseline().directory()), Instant.ofEpochMilli(line.baseline().since()));
                }
            } catch (JsonParseException | InvalidPathException | NullPointerException e) {
                // 저장 도중 꺼지면 마지막 줄이 잘릴 수 있다. 그 줄만 건너뛴다.
                LOG.warning("읽을 수 없는 기록 한 줄을 건너뜁니다.");
            }
        }

        // 잘린 줄 뒤에 그대로 덧붙이면 새 기록까지 함께 읽지 못하게 된다.
        boolean torn = !content.isEmpty() && !content.endsWith("\n");
        return torn || lines > records.size() * 2 + COMPACT_MARGIN;
    }

    private void remember(RouteRecord record) {
        RouteRecord previous = records.put(record.id(), record);
        if (previous != null && !previous.source().equals(record.source())) {
            latestIdBySource.remove(previous.sourcePath(), previous.id());
        }
        latestIdBySource.put(record.sourcePath(), record.id());
    }

    private void append(Collection<Line> lines) {
        StringBuilder text = new StringBuilder();
        lines.forEach(line -> text.append(gson.toJson(line)).append('\n'));

        try {
            output.write(text.toString().getBytes(StandardCharsets.UTF_8));
            output.getFD().sync();
        } catch (IOException e) {
            // 기록을 못 남겨도 파일은 안전하다. 다음에 켤 때 이미 연결된 파일임을 알아본다.
            LOG.log(Level.WARNING, "기록을 저장하지 못했습니다.", e);
        }
    }

    /** 지난 상태가 쌓인 파일을 현재 상태만 남겨 다시 쓴다. */
    private void compact() throws IOException {
        long oldest = Instant.now().minus(RETENTION).toEpochMilli();
        records.values().removeIf(record -> record.routedAt() < oldest && Files.notExists(record.sourcePath()));
        latestIdBySource.values().retainAll(records.keySet());

        StringBuilder text = new StringBuilder();
        baselines.forEach((directory, since) -> text
                .append(gson.toJson(new Line(null, new Baseline(directory.toString(), since.toEpochMilli()))))
                .append('\n'));
        records.values().forEach(record -> text.append(gson.toJson(new Line(record, null))).append('\n'));

        Path temporary = file.resolveSibling(file.getFileName() + ".new");
        Files.writeString(temporary, text);
        Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
    }
}
