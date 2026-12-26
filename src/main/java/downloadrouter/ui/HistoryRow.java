package downloadrouter.ui;

import downloadrouter.history.RouteRecord;
import downloadrouter.history.RouteState;
import downloadrouter.processing.LeaveReason;

import java.nio.file.Path;
import java.text.Normalizer;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Stream;

/** 최근 정리 목록의 한 줄. */
sealed interface HistoryRow {

    /** 파일 하나. */
    record FileRow(RouteRecord record) implements HistoryRow {

        @Override
        public String id() {
            return record.id();
        }

        @Override
        public Instant time() {
            return record.routedTime();
        }
    }

    /** 쌓여 있던 파일을 한꺼번에 정리한 일. 수천 개가 목록을 덮지 않도록 한 줄로 묶는다. */
    record CleanupRow(String batch, int total, int restorable, Instant time) implements HistoryRow {

        @Override
        public String id() {
            return batch;
        }
    }

    String id();

    Instant time();

    /** 찾는 말이 있으면 묶어 둔 파일도 하나씩 보여 준다. */
    static List<HistoryRow> rowsOf(List<RouteRecord> newestFirst, String query) {
        List<String> words = Stream.of(searchable(query).split("\\s+")).filter(word -> !word.isEmpty()).toList();
        if (!words.isEmpty()) {
            return newestFirst.stream()
                    .filter(record -> words.stream().allMatch(textOf(record)::contains))
                    .<HistoryRow>map(FileRow::new)
                    .toList();
        }

        List<HistoryRow> rows = new ArrayList<>();
        Map<String, Integer> cleanupIndexes = new HashMap<>();
        for (RouteRecord record : newestFirst) {
            if (record.batch() != null) {
                Integer index = cleanupIndexes.putIfAbsent(record.batch(), rows.size());
                if (index == null) {
                    rows.add(new CleanupRow(record.batch(), 1, restorable(record), record.routedTime()));
                } else {
                    CleanupRow row = (CleanupRow) rows.get(index);
                    rows.set(index, new CleanupRow(
                            row.batch(), row.total() + 1, row.restorable() + restorable(record), row.time()
                    ));
                }
            } else if (record.leaveReason() != LeaveReason.NOT_FROM_BROWSER) {
                // 압축을 풀어 나온 파일은 받은 파일이 아니므로 찾을 때만 보여 준다.
                rows.add(new FileRow(record));
            }
        }
        return rows;
    }

    static boolean isRouted(RouteRecord record) {
        return record.state() == RouteState.KEEPING_ORIGINAL || record.state() == RouteState.COMPLETED;
    }

    private static int restorable(RouteRecord record) {
        return isRouted(record) ? 1 : 0;
    }

    private static String textOf(RouteRecord record) {
        Path destination = record.destinationPath();
        String folder = destination == null ? "" : destination.getParent().getFileName() + "";
        return searchable(String.join(" ", record.fileName(), folder, orEmpty(record.rule()), orEmpty(record.site())));
    }

    private static String orEmpty(String text) {
        return text == null ? "" : text;
    }

    private static String searchable(String text) {
        return Normalizer.normalize(text, Normalizer.Form.NFC).toLowerCase(Locale.ROOT);
    }
}
