package downloadrouter.engine;

import downloadrouter.config.RoutingRule;
import downloadrouter.config.Settings;
import downloadrouter.history.HistoryStore;
import downloadrouter.history.RouteRecord;
import downloadrouter.history.RouteState;
import downloadrouter.processing.DownloadOrigin;
import downloadrouter.processing.FileNames;
import downloadrouter.transfer.FileTransfer;
import downloadrouter.transfer.OriginalKeeper;
import downloadrouter.transfer.TransferMethod;
import downloadrouter.transfer.TransferResult;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.DosFileAttributes;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.logging.Level;
import java.util.logging.Logger;

/** 프로그램을 쓰기 전부터 쌓여 있던 파일을 사용자가 원할 때 한꺼번에 정리한다. */
final class ExistingFiles {

    private static final Logger LOG = Logger.getLogger(ExistingFiles.class.getName());
    /** "자료.zip"을 "자료 (1).zip"보다 먼저 정리해야 번호만 다른 똑같은 파일을 알아볼 수 있다. */
    private static final Comparator<Path> ORIGINAL_NAME_FIRST = Comparator
            .comparing((Path file) -> FileNames.withoutNumber(file.getFileName().toString()))
            .thenComparing(file -> file.getFileName().toString().length())
            .thenComparing(Path::getFileName);

    @FunctionalInterface
    interface Undo {
        RouteRecord apply(String id) throws IOException;
    }

    private record GroupKey(RoutingRule rule, boolean downloaded) {
    }

    private final HistoryStore history;
    private final FileTransfer transfer;
    private final OriginalKeeper originalKeeper;
    private final Clock clock;

    ExistingFiles(HistoryStore history, FileTransfer transfer, OriginalKeeper originalKeeper, Clock clock) {
        this.history = history;
        this.transfer = transfer;
        this.originalKeeper = originalKeeper;
        this.clock = clock;
    }

    CleanupPlan plan(Path directory, Settings settings) throws IOException {
        Map<GroupKey, List<Path>> files = new LinkedHashMap<>();
        Map<GroupKey, Long> bytes = new LinkedHashMap<>();
        settings.rules().forEach(rule -> List.of(true, false).forEach(downloaded ->
                files.put(new GroupKey(rule, downloaded), new ArrayList<>())));
        int untouched = 0;

        try (DirectoryStream<Path> entries = Files.newDirectoryStream(directory)) {
            for (Path file : entries) {
                String fileName = file.getFileName().toString();
                DosFileAttributes attributes = readAttributes(file);
                if (attributes == null || !attributes.isRegularFile() || attributes.isHidden() || attributes.isSystem()
                        || FileNames.isTemporary(fileName) || history.keepingOriginalAt(file).isPresent()) {
                    continue;
                }

                DownloadOrigin origin = DownloadOrigin.read(file);
                Optional<RoutingRule> rule = settings.findRule(fileName, origin);
                if (rule.isEmpty() || rule.get().destinationIn(directory).equals(directory)
                        || RouterEngine.hasCompanionFolder(file)) {
                    untouched++;
                    continue;
                }

                boolean downloaded = !settings.browserDownloadsOnly()
                        || origin.recorded() && !origin.looksExtracted(fileName);
                GroupKey key = new GroupKey(rule.get(), downloaded);
                files.get(key).add(file);
                bytes.merge(key, attributes.size(), Long::sum);
            }
        }

        files.values().forEach(group -> group.sort(ORIGINAL_NAME_FIRST));
        List<CleanupPlan.Group> groups = files.entrySet().stream()
                .filter(entry -> !entry.getValue().isEmpty())
                .map(entry -> new CleanupPlan.Group(
                        entry.getKey().rule(), entry.getKey().downloaded(), entry.getValue(), bytes.get(entry.getKey())
                ))
                .toList();
        return new CleanupPlan(groups, untouched);
    }

    /** 자동으로 열기 규칙은 적용하지 않는다. 쌓여 있던 토렌트 수백 개가 한꺼번에 열리면 안 된다. */
    CleanupResult organize(Path directory, Settings settings, List<CleanupPlan.Group> groups, Progress progress) {
        String batch = UUID.randomUUID().toString();
        int total = groups.stream().mapToInt(group -> group.files().size()).sum();
        int done = 0;
        int duplicates = 0;
        int failed = 0;

        for (CleanupPlan.Group group : groups) {
            for (Path file : group.files()) {
                if (shouldStop(progress)) {
                    return new CleanupResult(done, duplicates, failed);
                }
                try {
                    RouteRecord record = organize(directory, settings, group.rule(), file, batch);
                    if (record.state() == RouteState.ORIGINAL_LEFT) {
                        failed++;
                    } else if (record.state() == RouteState.COMPLETED && record.method() == TransferMethod.ALREADY_THERE) {
                        duplicates++;
                    } else {
                        done++;
                    }
                } catch (IOException e) {
                    LOG.log(Level.WARNING, "정리하지 못한 파일: " + file, e);
                    failed++;
                }
                progress.advanced(done + duplicates + failed, total);
            }
        }
        return new CleanupResult(done, duplicates, failed);
    }

    /** 같은 파일이 여러 개였다면 정리된 파일 하나에서 모두 되살려야 하므로, 그 파일을 만든 기록을 마지막에 되돌리도록 거꾸로 간다. */
    CleanupResult undo(String batch, Undo undo, Progress progress) {
        List<RouteRecord> records = history.inBatch(batch).reversed().stream()
                .filter(record -> record.state() == RouteState.COMPLETED || record.state() == RouteState.KEEPING_ORIGINAL)
                .toList();
        int done = 0;
        int failed = 0;

        for (RouteRecord record : records) {
            if (shouldStop(progress)) {
                break;
            }
            try {
                undo.apply(record.id());
                done++;
            } catch (IOException e) {
                LOG.log(Level.WARNING, "되돌리지 못한 파일: " + record.destination(), e);
                failed++;
            }
            progress.advanced(done + failed, records.size());
        }
        return new CleanupResult(done, 0, failed);
    }

    /** 사용자가 멈췄거나 프로그램이 끝나는 중이면 true. 어느 쪽이든 하던 파일까지는 마치고 멈춘다. */
    private static boolean shouldStop(Progress progress) {
        return progress.isCancelled() || Thread.currentThread().isInterrupted();
    }

    private RouteRecord organize(
            Path directory, Settings settings, RoutingRule rule, Path file, String batch
    ) throws IOException {
        Instant now = clock.instant();
        Instant createdAt = Files.readAttributes(file, DosFileAttributes.class).creationTime().toInstant();
        String site = DownloadOrigin.read(file).site();

        TransferResult result = transfer.transfer(file, rule.destinationIn(directory));
        RouteRecord record = RouteRecord.routed(file, result, rule.name(), site, batch, now);

        // 방금 받은 파일은 브라우저 목록에서 아직 쓸 수 있으므로 평소처럼 원래 위치에도 남겨 둔다.
        if (!createdAt.plus(settings.keepOriginalFor()).isAfter(now)) {
            try {
                record = originalKeeper.settle(record);
            } catch (IOException e) {
                // 파일이 사용 중이라 원래 파일을 아직 못 지웠다. 남겨 둔 파일과 똑같이 나중에 마무리한다.
                LOG.log(Level.FINE, "나중에 마무리합니다: " + file, e);
            }
        }
        history.save(record);
        return record;
    }

    private static DosFileAttributes readAttributes(Path file) {
        try {
            return Files.readAttributes(file, DosFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
        } catch (IOException e) {
            return null;
        }
    }
}
