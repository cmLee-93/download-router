package downloadrouter.history;

import downloadrouter.transfer.TransferMethod;
import downloadrouter.transfer.TransferResult;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("HistoryStore 테스트")
class HistoryStoreTest {

    @TempDir
    Path tempDirectory;

    private Path storeFile;
    private Path source;
    private RouteRecord record;

    @BeforeEach
    void setUp() throws IOException {
        storeFile = tempDirectory.resolve("history.jsonl");
        source = Files.writeString(tempDirectory.resolve("자료 \"따옴표\".zip".replace('"', '\'')), "내용");
        TransferResult result = new TransferResult(tempDirectory.resolve("압축파일").resolve("자료.zip"), TransferMethod.HARD_LINK);
        record = RouteRecord.routed(source, result, "압축", "example.com", null, Instant.ofEpochMilli(1_000));
    }

    @Test
    @DisplayName("다시 켜도 기록과 마지막 상태가 그대로다")
    void shouldRestoreLatestState() throws Exception {
        try (HistoryStore store = HistoryStore.open(storeFile)) {
            store.save(record);
            store.save(record.completed("끝"));
        }

        try (HistoryStore store = HistoryStore.open(storeFile)) {
            assertEquals(List.of(record.completed("끝")), store.newestFirst());
            assertEquals(Optional.empty(), store.keepingOriginalAt(source));
        }
    }

    @Test
    @DisplayName("저장하다 전원이 꺼져 마지막 줄이 잘려도 앞의 기록은 읽는다")
    void shouldIgnoreTornLastLine() throws Exception {
        try (HistoryStore store = HistoryStore.open(storeFile)) {
            store.save(record);
        }
        Files.writeString(storeFile, "{\"record\":{\"id\":\"잘린", StandardOpenOption.APPEND);

        try (HistoryStore store = HistoryStore.open(storeFile)) {
            assertEquals(List.of(record), store.newestFirst());
            store.save(record.completed(null));
        }
        try (HistoryStore store = HistoryStore.open(storeFile)) {
            assertEquals(RouteState.COMPLETED, store.newestFirst().getFirst().state());
        }
    }

    @Test
    @DisplayName("이미 판단한 파일은 알아보고, 내용이 바뀌었거나 실패한 파일은 다시 본다")
    void shouldRememberJudgedFiles() throws Exception {
        try (HistoryStore store = HistoryStore.open(storeFile)) {
            store.save(record.completed(null));
            assertTrue(store.isJudged(source, record.size(), record.modifiedAt()));
            assertFalse(store.isJudged(source, record.size() + 1, record.modifiedAt()));

            store.save(RouteRecord.failed(source, "압축", "", "이유", Instant.now()));
            assertFalse(store.isJudged(source, record.size(), record.modifiedAt()));
        }
    }

    @Test
    @DisplayName("처음 지켜보기 시작한 시각을 폴더마다 기억한다")
    void shouldRememberBaseline() throws Exception {
        try (HistoryStore store = HistoryStore.open(storeFile)) {
            store.startBaseline(tempDirectory, Instant.ofEpochMilli(5_000));
        }

        try (HistoryStore store = HistoryStore.open(storeFile)) {
            assertEquals(Optional.of(Instant.ofEpochMilli(5_000)), store.baselineOf(tempDirectory));
            assertEquals(Optional.empty(), store.baselineOf(tempDirectory.resolve("다른 폴더")));
        }
    }

    @Test
    @DisplayName("같은 기록이 많이 쌓이면 마지막 상태만 남겨 파일을 줄인다")
    void shouldCompactOldLines() throws Exception {
        try (HistoryStore store = HistoryStore.open(storeFile)) {
            store.startBaseline(tempDirectory, Instant.ofEpochMilli(5_000));
            for (int i = 0; i < 500; i++) {
                store.save(record.completed("변경 " + i));
            }
        }

        try (HistoryStore store = HistoryStore.open(storeFile)) {
            assertEquals(List.of(record.completed("변경 499")), store.newestFirst());
            assertEquals(Optional.of(Instant.ofEpochMilli(5_000)), store.baselineOf(tempDirectory));
        }
        assertEquals(2, Files.readAllLines(storeFile).size());
    }
}
