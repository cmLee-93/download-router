package downloadrouter.engine;

import downloadrouter.config.RoutingRule;
import downloadrouter.config.Settings;
import downloadrouter.engine.Candidate.Arrival;
import downloadrouter.history.HistoryStore;
import downloadrouter.history.RouteRecord;
import downloadrouter.history.RouteState;
import downloadrouter.processing.BrowserArrivals;
import downloadrouter.processing.DownloadCompletionChecker;
import downloadrouter.processing.DownloadOrigin;
import downloadrouter.processing.FileNames;
import downloadrouter.processing.LeaveReason;
import downloadrouter.transfer.FileTransfer;
import downloadrouter.transfer.OriginalKeeper;
import downloadrouter.transfer.RouteImpossibleException;
import downloadrouter.transfer.TransferMethod;
import downloadrouter.transfer.TransferResult;
import downloadrouter.watcher.DirectoryWatcher;
import downloadrouter.windows.FileActions;
import downloadrouter.windows.LinkFinder;

import java.io.IOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.DosFileAttributes;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * 다운로드 폴더를 지켜보다가 받은 파일을 규칙에 따라 정리한다.
 * 판단은 모두 엔진 스레드 하나에서 하므로 상태를 잠글 필요가 없다. 오래 걸리는 복사만 별도 스레드로 보낸다.
 */
public final class RouterEngine implements AutoCloseable {

    @FunctionalInterface
    private interface RecordOperation {
        RouteRecord apply(RouteRecord record) throws IOException;
    }

    private static final Logger LOG = Logger.getLogger(RouterEngine.class.getName());
    private static final int FAILURES_BEFORE_NOTICE = 3;
    private static final int MAX_FAILURES = 10;
    /** 꺼져 있던 동안 받은 파일은 이보다 최근일 때만 자동으로 연다. 컴퓨터를 켜자마자 옛 토렌트가 열리지 않게 한다. */
    private static final Duration OPEN_LIMIT = Duration.ofMinutes(5);
    private static final Duration CLOSE_LIMIT = Duration.ofSeconds(5);

    private final HistoryStore history;
    private final FileActions fileActions;
    private final Timing timing;
    private final Clock clock;
    private final FileTransfer transfer = new FileTransfer();
    private final OriginalKeeper originalKeeper;
    private final ExistingFiles existingFiles;
    private final List<EngineListener> listeners = new CopyOnWriteArrayList<>();
    /**
     * 지금 다루고 있는 기록. 하나의 기록에는 한 번에 한 작업만 한다.
     * 정리와 되돌리기가 겹치면 서로 상대가 파일을 남길 것으로 보고 양쪽을 모두 지울 수 있다.
     */
    private final Set<String> updating = ConcurrentHashMap.newKeySet();
    private final ScheduledThreadPoolExecutor engineThread;
    private final ExecutorService copyThread;

    // 아래 값은 엔진 스레드에서만 바꾼다.
    private final Map<Path, Candidate> candidates = new LinkedHashMap<>();
    private final BrowserArrivals arrivals = new BrowserArrivals();
    private final DownloadCompletionChecker completionChecker;
    private DirectoryWatcher watcher;
    private boolean checkScheduled;
    private boolean paused;

    private volatile Settings settings;
    private volatile EngineStatus status;

    public RouterEngine(
            Settings settings,
            HistoryStore history,
            FileActions fileActions,
            LinkFinder linkFinder,
            Timing timing,
            Clock clock
    ) {
        this.settings = settings;
        this.history = history;
        this.fileActions = fileActions;
        this.timing = timing;
        this.clock = clock;
        this.originalKeeper = new OriginalKeeper(transfer, fileActions, linkFinder, clock);
        this.existingFiles = new ExistingFiles(history, transfer, originalKeeper, clock);
        this.completionChecker = new DownloadCompletionChecker(timing.stableFor(), clock);
        this.status = new EngineStatus(EngineStatus.State.FOLDER_MISSING, settings.watchPath());
        this.engineThread = new ScheduledThreadPoolExecutor(1, Thread.ofPlatform().name("router-engine").daemon().factory());
        this.engineThread.setExecuteExistingDelayedTasksAfterShutdownPolicy(false);
        this.copyThread = Executors.newSingleThreadExecutor(Thread.ofPlatform().name("router-copy").daemon().factory());
    }

    public void addListener(EngineListener listener) {
        listeners.add(listener);
    }

    public void removeListener(EngineListener listener) {
        listeners.remove(listener);
    }

    public Settings settings() {
        return settings;
    }

    public EngineStatus status() {
        return status;
    }

    public List<RouteRecord> history() {
        return history.newestFirst();
    }

    public void start() {
        submit(() -> {
            removeLeftovers();
            connect();
        });
        long interval = timing.settleInterval().toMillis();
        engineThread.scheduleWithFixedDelay(guard(this::settleExpired), interval, interval, TimeUnit.MILLISECONDS);
    }

    public synchronized void applySettings(Settings next) {
        boolean folderChanged = !next.watchPath().equals(settings.watchPath());
        settings = next;

        submit(() -> {
            if (folderChanged) {
                history.startBaseline(next.watchPath(), clock.instant());
                connect();
            } else {
                reconsiderLeftFiles();
            }
            settleExpired();
        });
    }

    public void setPaused(boolean value) {
        submit(() -> {
            paused = value;
            if (status.state() != EngineStatus.State.FOLDER_MISSING) {
                publish(paused ? EngineStatus.State.PAUSED : EngineStatus.State.WATCHING);
            }
        });
    }

    /** 정리한 파일 하나를 원래 위치로 되돌린다. */
    public CompletableFuture<RouteRecord> undo(String id) {
        return onCopyThread(() -> undoNow(id));
    }

    /** 이미 다운로드 폴더에 있던 파일을 어떻게 정리하게 될지 미리 본다. 파일은 건드리지 않는다. */
    public CompletableFuture<CleanupPlan> planCleanup() {
        return onCopyThread(() -> existingFiles.plan(status.directory(), settings));
    }

    public CompletableFuture<CleanupResult> cleanUp(List<CleanupPlan.Group> groups, Progress progress) {
        return onCopyThread(() -> existingFiles.organize(status.directory(), settings, groups, progress));
    }

    public CompletableFuture<CleanupResult> undoCleanup(String batch, Progress progress) {
        return onCopyThread(() -> existingFiles.undo(batch, this::undoNow, progress));
    }

    /** 하던 일을 마치고 끝낸다. 오래 걸리는 복사는 중단하며, 원래 파일이 남아 있으므로 다음에 켤 때 다시 한다. */
    @Override
    public void close() throws IOException {
        engineThread.shutdown();
        awaitEnd(engineThread);
        copyThread.shutdownNow();
        awaitEnd(copyThread);
        closeWatcher();
    }

    private static void awaitEnd(ExecutorService executor) {
        try {
            executor.awaitTermination(CLOSE_LIMIT.toMillis(), TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private void connect() {
        Path directory = settings.watchPath();
        candidates.clear();
        try {
            closeWatcher();
            // 먼저 등록하고 나서 폴더를 훑어야 그 사이에 받은 파일을 놓치지 않는다.
            DirectoryWatcher next = new DirectoryWatcher(directory, new WatchEvents());
            watcher = next;
            status = new EngineStatus(paused ? EngineStatus.State.PAUSED : EngineStatus.State.WATCHING, directory);
            next.start();
            scanMissed(directory);
            LOG.info("지켜보기 시작: " + directory);
        } catch (IOException e) {
            LOG.log(Level.WARNING, "폴더를 지켜볼 수 없어 다시 시도합니다: " + directory, e);
            status = new EngineStatus(EngineStatus.State.FOLDER_MISSING, directory);
            schedule(this::reconnect, timing.reconnectInterval());
        }
        notifyListeners(listener -> listener.statusChanged(status));
    }

    /** 폴더가 지워지거나 이름이 바뀌었다. 같은 경로에 다시 생기면 이어서 지켜본다. */
    private void loseFolder() {
        if (status.state() != EngineStatus.State.FOLDER_MISSING) {
            LOG.info("지켜보던 폴더가 없어졌습니다: " + status.directory());
            publish(EngineStatus.State.FOLDER_MISSING);
            reconnect();
        }
    }

    private void reconnect() {
        if (status.state() == EngineStatus.State.FOLDER_MISSING) {
            if (Files.isDirectory(settings.watchPath())) {
                connect();
            } else {
                schedule(this::reconnect, timing.reconnectInterval());
            }
        }
    }

    /** 꺼져 있었거나 알림을 놓친 동안 받은 파일을 찾는다. 처음 실행하기 전부터 있던 파일은 건드리지 않는다. */
    private void scanMissed(Path directory) throws IOException {
        Instant since = history.baselineOf(directory).orElse(null);
        if (since == null) {
            history.startBaseline(directory, clock.instant());
            return;
        }

        Files.walkFileTree(directory, Set.of(), 1, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attributes) {
                if (attributes.isRegularFile()
                        && !attributes.creationTime().toInstant().isBefore(since)
                        && !history.isJudged(file, attributes.size(), attributes.lastModifiedTime().toMillis())) {
                    addCandidate(file, Arrival.UNSEEN);
                }
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFileFailed(Path file, IOException e) {
                return FileVisitResult.CONTINUE;
            }
        });
    }

    private void addCandidate(Path path, Arrival arrival) {
        if (FileNames.isTemporary(path.getFileName().toString()) || isHidden(path)) {
            return;
        }
        // 훑다가 먼저 찾은 파일이라도, 도착하는 과정을 본 쪽의 판단이 더 정확하다.
        Candidate known = candidates.get(path);
        if (known == null || known.arrival == Arrival.UNSEEN) {
            candidates.put(path, new Candidate(path, arrival, clock.instant()));
        }
        scheduleCheck();
    }

    /** 확인할 파일이 있을 때만 주기적으로 깨어난다. */
    private void scheduleCheck() {
        if (checkScheduled || candidates.isEmpty()) {
            return;
        }
        checkScheduled = true;
        schedule(() -> {
            checkScheduled = false;
            checkCandidates();
            scheduleCheck();
        }, timing.checkInterval());
    }

    private void checkCandidates() {
        Instant now = clock.instant();
        for (Candidate candidate : List.copyOf(candidates.values())) {
            if (!candidate.isDue(now)) {
                continue;
            }

            switch (completionChecker.check(candidate.path)) {
                case MISSING -> forget(candidate);
                case IN_PROGRESS -> {
                    candidate.checkAgainLater(timing.checkInterval(), now);
                    if (candidate.shouldGiveUp(now)) {
                        forget(candidate);
                    }
                }
                case COMPLETE -> {
                    try {
                        decide(candidate, now);
                    } catch (IOException e) {
                        // 확인하는 사이에 파일이 바뀌거나 사라졌다. 다음 차례에 다시 본다.
                        candidate.checkAgainLater(timing.checkInterval(), now);
                    } catch (RuntimeException e) {
                        LOG.log(Level.SEVERE, "정리할 수 없는 파일이라 그대로 둡니다: " + candidate.path, e);
                        forget(candidate);
                    }
                }
            }
        }
    }

    private void decide(Candidate candidate, Instant now) throws IOException {
        Optional<RouteRecord> kept = history.keepingOriginalAt(candidate.path);
        if (kept.isPresent()) {
            forget(candidate);
            update(kept.get(), originalKeeper::syncEdited);
            return;
        }
        if (candidate.arrival != Arrival.FROM_BROWSER && isHandledBefore(candidate)) {
            forget(candidate);
            return;
        }

        // 브라우저는 이름을 바꾼 직후에 출처 표시를 따로 붙인다.
        DownloadOrigin origin = DownloadOrigin.read(candidate.path);
        if (candidate.arrival == Arrival.FROM_BROWSER && !origin.recorded() && !candidate.hasWaited(timing.originWait(), now)) {
            candidate.checkAgainLater(timing.checkInterval(), now);
            return;
        }

        Optional<LeaveReason> reason = reasonToLeave(candidate, origin);
        if (reason.isPresent()) {
            leave(candidate, origin, reason.get());
            return;
        }

        Optional<RoutingRule> rule = settings.findRule(candidate.fileName(), origin);
        if (rule.isPresent()) {
            route(candidate, origin, rule.get());
        } else {
            leave(candidate, origin, LeaveReason.NO_RULE);
        }
    }

    /** 이미 처리한 파일이 다시 나타난 경우다. 되돌렸거나, 직접 꺼내 왔거나, 이름을 바꾼 것이므로 다시 정리하지 않는다. */
    private boolean isHandledBefore(Candidate candidate) throws IOException {
        Path path = candidate.path;
        for (RouteRecord record : history.inState(RouteState.KEEPING_ORIGINAL)) {
            if (Files.notExists(record.sourcePath())
                    && Files.exists(record.destinationPath())
                    && Files.isSameFile(path, record.destinationPath())) {
                update(record, originalKeeper::settle);
                return true;
            }
        }

        BasicFileAttributes attributes = Files.readAttributes(path, BasicFileAttributes.class);
        if (candidate.arrival == Arrival.RECONSIDERED
                || !history.isJudged(path, attributes.size(), attributes.lastModifiedTime().toMillis())) {
            return false;
        }

        RouteRecord previous = history.latestAt(path).orElseThrow();
        if (previous.state() == RouteState.COMPLETED && Files.notExists(previous.destinationPath())) {
            save(previous.undone(path));
        }
        return true;
    }

    private Optional<LeaveReason> reasonToLeave(Candidate candidate, DownloadOrigin origin) {
        if (settings.browserDownloadsOnly() && !isBrowserDownload(candidate, origin)) {
            return Optional.of(LeaveReason.NOT_FROM_BROWSER);
        }
        if (paused) {
            return Optional.of(LeaveReason.PAUSED);
        }
        if (hasCompanionFolder(candidate.path)) {
            return Optional.of(LeaveReason.COMPANION_FOLDER);
        }
        return Optional.empty();
    }

    private static boolean isBrowserDownload(Candidate candidate, DownloadOrigin origin) {
        return switch (candidate.arrival) {
            case FROM_BROWSER, RECONSIDERED -> true;
            case OTHERWISE -> false;
            case UNSEEN -> origin.recorded() && !origin.looksExtracted(candidate.fileName());
        };
    }

    /** "페이지 전체 저장"은 문서와 "이름_files" 폴더를 함께 만든다. 문서만 옮기면 그림이 깨진다. */
    static boolean hasCompanionFolder(Path file) {
        String fileName = file.getFileName().toString();
        if (!FileNames.extensionOf(fileName).startsWith("htm")) {
            return false;
        }
        String baseName = fileName.substring(0, fileName.lastIndexOf('.'));
        return Files.isDirectory(file.resolveSibling(baseName + "_files"))
                || Files.isDirectory(file.resolveSibling(baseName + ".files"));
    }

    private void leave(Candidate candidate, DownloadOrigin origin, LeaveReason reason) throws IOException {
        forget(candidate);
        // 브라우저와 관계없는 파일까지 적으면 기록이 어지러워진다.
        if (origin.recorded() || candidate.arrival == Arrival.FROM_BROWSER) {
            save(RouteRecord.leftAlone(candidate.path, reason, origin.site(), clock.instant()));
        }
    }

    private void route(Candidate candidate, DownloadOrigin origin, RoutingRule rule) throws IOException {
        Path directory = rule.destinationIn(status.directory());
        if (directory.equals(status.directory())) {
            leave(candidate, origin, LeaveReason.SAME_FOLDER);
            return;
        }

        candidate.busy = true;
        Executor executor;
        try {
            executor = transfer.needsCopy(candidate.path, directory) ? copyThread : Runnable::run;
        } catch (IOException e) {
            retryLater(candidate, origin, rule, e);
            return;
        }

        executor.execute(() -> {
            try {
                TransferResult result = transfer.transfer(candidate.path, directory);
                RouteRecord record =
                        RouteRecord.routed(candidate.path, result, rule.name(), origin.site(), null, clock.instant());
                submit(() -> finishRoute(candidate, rule, record));
            } catch (RouteImpossibleException e) {
                submit(() -> leaveQuietly(candidate, origin, e.reason()));
            } catch (IOException | RuntimeException e) {
                submit(() -> retryLater(candidate, origin, rule, e));
            }
        });
    }

    private void finishRoute(Candidate candidate, RoutingRule rule, RouteRecord record) {
        RouteRecord saved = history.latestAt(candidate.path)
                .filter(previous -> previous.state() == RouteState.LEFT_ALONE || previous.state() == RouteState.FAILED)
                .map(record::replacing)
                .orElse(record);
        forget(candidate);
        save(saved);
        LOG.info("정리: " + candidate.fileName() + " → " + saved.destination());

        if (rule.openAfterRouting() && mayOpen(candidate, saved)) {
            open(saved);
        }
        notifyListeners(listener -> listener.routed(saved));

        if (settings.keepOriginalMinutes() == 0) {
            update(saved, originalKeeper::settle);
        }
    }

    private boolean mayOpen(Candidate candidate, RouteRecord record) {
        return switch (candidate.arrival) {
            case FROM_BROWSER, OTHERWISE -> true;
            case UNSEEN -> clock.millis() - record.modifiedAt() < OPEN_LIMIT.toMillis();
            case RECONSIDERED -> false;
        };
    }

    /** 연결된 프로그램이 늦게 뜨는 동안 다른 파일의 정리가 밀리지 않게 따로 연다. */
    private void open(RouteRecord record) {
        Thread.ofPlatform().name("router-open").daemon().start(() -> {
            try {
                fileActions.open(record.destinationPath());
            } catch (IOException e) {
                LOG.log(Level.WARNING, "정리한 파일을 열지 못했습니다: " + record.destination(), e);
            }
        });
    }

    private void leaveQuietly(Candidate candidate, DownloadOrigin origin, LeaveReason reason) {
        try {
            leave(candidate, origin, reason);
        } catch (IOException e) {
            LOG.log(Level.FINE, "기록하기 전에 파일이 사라졌습니다: " + candidate.path, e);
        }
    }

    private void retryLater(Candidate candidate, DownloadOrigin origin, RoutingRule rule, Exception cause) {
        candidate.retryAfterFailure(timing.retryDelay(), clock.instant());
        LOG.log(Level.WARNING, "정리하지 못해 다시 시도합니다: " + candidate.path, cause);

        if (candidate.failures == FAILURES_BEFORE_NOTICE) {
            try {
                RouteRecord record =
                        RouteRecord.failed(candidate.path, rule.name(), origin.site(), cause.getMessage(), clock.instant());
                save(record);
                notifyListeners(listener -> listener.failed(record));
            } catch (IOException e) {
                forget(candidate);
            }
        } else if (candidate.failures >= MAX_FAILURES) {
            forget(candidate);
        }
    }

    /** 남겨 두는 시간이 끝난 원래 파일을 정리한다. 다른 프로그램이 쓰는 중이면 다음 차례에 다시 시도한다. */
    private void settleExpired() {
        if (watcher != null && !watcher.isInPlace()) {
            loseFolder();
        }
        if (status.state() != EngineStatus.State.WATCHING) {
            return;
        }
        Instant now = clock.instant();
        for (RouteRecord record : history.inState(RouteState.KEEPING_ORIGINAL)) {
            if (!record.routedTime().plus(settings.keepOriginalFor()).isAfter(now)) {
                update(record, originalKeeper::settle);
            }
        }
    }

    private void settleIfVanished(Path original) {
        if (status.state() == EngineStatus.State.WATCHING && Files.notExists(original)) {
            history.keepingOriginalAt(original).ifPresent(record -> update(record, originalKeeper::settle));
        }
    }

    private RouteRecord undoNow(String id) throws IOException {
        if (!updating.add(id)) {
            throw new IOException("지금 처리 중인 파일입니다. 잠시 후 다시 시도해 주세요.");
        }
        try {
            RouteRecord record = history.find(id).orElseThrow(() -> new IOException("기록을 찾을 수 없습니다."));
            RouteRecord undone = originalKeeper.undo(record);
            history.save(undone);
            return undone;
        } finally {
            updating.remove(id);
        }
    }

    private void update(RouteRecord record, RecordOperation operation) {
        if (!updating.add(record.id())) {
            return;
        }

        // 하드 링크는 바로 끝나지만, 복사한 파일은 내용을 다시 읽어야 할 수 있다.
        Executor executor = record.method() == TransferMethod.HARD_LINK ? Runnable::run : copyThread;
        executor.execute(() -> {
            try {
                // 차례가 오기 전에 되돌렸을 수 있으므로 지금 상태를 다시 읽는다.
                RouteRecord current = history.find(record.id()).orElseThrow();
                if (current.state() == RouteState.KEEPING_ORIGINAL) {
                    RouteRecord updated = operation.apply(current);
                    if (!updated.equals(current)) {
                        save(updated);
                    }
                }
            } catch (IOException | RuntimeException e) {
                LOG.log(Level.FINE, "다음에 다시 처리합니다: " + record.source(), e);
            } finally {
                updating.remove(record.id());
            }
        });
    }

    /** 새 규칙을 만들면, 맞는 규칙이 없어 남겨 둔 파일에도 적용한다. */
    private void reconsiderLeftFiles() {
        for (RouteRecord record : history.inState(RouteState.LEFT_ALONE)) {
            Path path = record.sourcePath();
            if (record.leaveReason() == LeaveReason.NO_RULE
                    && status.directory().equals(path.getParent())
                    && Files.exists(path)
                    && settings.findRule(record.fileName(), DownloadOrigin.read(path)).isPresent()) {
                addCandidate(path, Arrival.RECONSIDERED);
            }
        }
    }

    private void removeLeftovers() {
        Path directory = settings.watchPath();
        for (RoutingRule rule : settings.rules()) {
            try {
                transfer.removeLeftovers(rule.destinationIn(directory));
            } catch (IOException e) {
                LOG.log(Level.WARNING, "복사하다 남은 파일을 지우지 못했습니다: " + rule.destination(), e);
            }
        }
    }

    private void forget(Candidate candidate) {
        candidates.remove(candidate.path, candidate);
        completionChecker.forget(candidate.path);
    }

    private void save(RouteRecord record) {
        history.save(record);
        notifyListeners(EngineListener::historyChanged);
    }

    private void publish(EngineStatus.State state) {
        status = new EngineStatus(state, status.directory());
        notifyListeners(listener -> listener.statusChanged(status));
    }

    private void notifyListeners(Consumer<EngineListener> event) {
        listeners.forEach(event);
    }

    private void closeWatcher() throws IOException {
        if (watcher != null) {
            watcher.close();
            watcher = null;
        }
    }

    private static boolean isHidden(Path path) {
        try {
            DosFileAttributes attributes =
                    Files.readAttributes(path, DosFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
            return attributes.isHidden() || attributes.isSystem();
        } catch (IOException e) {
            return false;
        }
    }

    private void submit(Runnable task) {
        try {
            engineThread.execute(guard(task));
        } catch (RejectedExecutionException e) {
            // 프로그램이 끝나는 중이다.
        }
    }

    private void schedule(Runnable task, Duration delay) {
        try {
            engineThread.schedule(guard(task), delay.toMillis(), TimeUnit.MILLISECONDS);
        } catch (RejectedExecutionException e) {
            // 프로그램이 끝나는 중이다.
        }
    }

    /** 예상하지 못한 오류 하나 때문에 지켜보기가 멈추지 않게 한다. */
    private static Runnable guard(Runnable task) {
        return () -> {
            try {
                task.run();
            } catch (RuntimeException e) {
                LOG.log(Level.SEVERE, "처리 중 오류가 났습니다.", e);
            }
        };
    }

    private <T> CompletableFuture<T> onCopyThread(IoTask<T> task) {
        CompletableFuture<T> future = new CompletableFuture<>();
        copyThread.execute(() -> {
            try {
                future.complete(task.run());
            } catch (IOException | RuntimeException e) {
                future.completeExceptionally(e);
            }
            notifyListeners(EngineListener::historyChanged);
        });
        return future;
    }

    @FunctionalInterface
    private interface IoTask<T> {
        T run() throws IOException;
    }

    /** 감시 스레드가 알려 준 일을 엔진 스레드로 넘긴다. 폴더를 바꾼 뒤 늦게 도착한 알림은 버린다. */
    private final class WatchEvents implements DirectoryWatcher.Listener {

        private boolean isCurrent(Path path) {
            return status.directory().equals(path.getParent());
        }

        @Override
        public void appeared(Path path) {
            submit(() -> {
                String fileName = path.getFileName().toString();
                if (isCurrent(path) && !FileNames.isBrowserTemporary(fileName)) {
                    boolean fromBrowser = arrivals.claim(fileName, clock.instant());
                    addCandidate(path, fromBrowser ? Arrival.FROM_BROWSER : Arrival.OTHERWISE);
                }
            });
        }

        @Override
        public void disappeared(Path path) {
            submit(() -> {
                String fileName = path.getFileName().toString();
                if (FileNames.isBrowserTemporary(fileName)) {
                    arrivals.temporaryRemoved(fileName, clock.instant());
                } else if (isCurrent(path) && history.keepingOriginalAt(path).isPresent()) {
                    schedule(() -> settleIfVanished(path), timing.vanishWait());
                }
            });
        }

        @Override
        public void missedSome() {
            submit(() -> {
                try {
                    scanMissed(status.directory());
                } catch (IOException e) {
                    LOG.log(Level.WARNING, "놓친 파일을 확인하지 못했습니다.", e);
                }
            });
        }

        @Override
        public void lost() {
            submit(RouterEngine.this::loseFolder);
        }
    }
}
