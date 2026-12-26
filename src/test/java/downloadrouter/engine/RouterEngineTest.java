package downloadrouter.engine;

import downloadrouter.config.RoutingRule;
import downloadrouter.config.Settings;
import downloadrouter.history.HistoryStore;
import downloadrouter.history.RouteRecord;
import downloadrouter.history.RouteState;
import downloadrouter.processing.LeaveReason;
import downloadrouter.support.RecordingFileActions;
import downloadrouter.support.TestClock;
import downloadrouter.support.TestFiles;
import downloadrouter.windows.FsutilLinkFinder;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.FileTime;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.TimeUnit;

import static com.sun.nio.file.ExtendedOpenOption.NOSHARE_DELETE;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

/** 실제 폴더를 지켜보면서, 받은 파일이 끝까지 어떻게 되는지 확인한다. */
@DisplayName("RouterEngine 테스트")
class RouterEngineTest {

    private static final Timing FAST = new Timing(
            Duration.ofMillis(20), Duration.ofMillis(40), Duration.ofMillis(300), Duration.ofMillis(100),
            Duration.ofMillis(50), Duration.ofMillis(100), Duration.ofMillis(30)
    );
    /** 아무 일도 일어나지 않는지 볼 때 기다리는 시간. 다운로드 한 건은 보통 0.1초 안에 정리된다. */
    private static final Duration QUIET = Duration.ofMillis(700);
    /** 원래 위치에 남겨 두는 시간이 확실히 지난 뒤. */
    private static final Duration KEEP_TIME_OVER = Settings.defaults().keepOriginalFor().plusHours(1);
    private static final String URL = "https://example.com/files/";

    @TempDir
    Path tempDirectory;

    private final TestClock clock = new TestClock();
    private Path downloads;
    private Path historyFile;
    private RecordingFileActions fileActions;
    private Settings settings;
    private HistoryStore history;
    private RouterEngine engine;

    @BeforeEach
    void setUp() throws IOException {
        downloads = Files.createDirectory(tempDirectory.resolve("Download"));
        historyFile = tempDirectory.resolve("history.jsonl");
        fileActions = new RecordingFileActions(tempDirectory.resolve("휴지통"));
        settings = Settings.defaults().withWatchDirectory(downloads.toString());
    }

    @AfterEach
    void tearDown() throws IOException {
        stop();
    }

    @Test
    @DisplayName("받은 파일을 정리하고, 3일 동안은 원래 위치에서도 열 수 있게 둔다")
    void shouldRouteAndKeepOriginal() throws Exception {
        start();
        Path original = TestFiles.downloadWithBrowser(downloads, "설명서.pdf", "내용", URL + "manual.pdf");

        Path routed = downloads.resolve("pdf").resolve("설명서.pdf");
        await(() -> Files.exists(routed) && Files.isSameFile(original, routed));

        clock.skip(Duration.ofDays(3).minusHours(1));
        pause(Duration.ofMillis(200));
        assertTrue(Files.exists(original));

        clock.skip(Duration.ofHours(2));
        await(() -> Files.notExists(original));
        assertEquals("내용", Files.readString(routed));
        assertEquals(RouteState.COMPLETED, onlyRecord().state());
    }

    @Test
    @DisplayName("토렌트는 정리한 뒤 옮긴 파일을 한 번만 연다")
    void shouldOpenTorrentOnce() throws Exception {
        start();
        TestFiles.downloadWithBrowser(downloads, "자료.torrent", "torrent", URL + "a.torrent");

        await(() -> !fileActions.opened().isEmpty());
        pause(QUIET);
        assertEquals(List.of(downloads.resolve("토렌트").resolve("자료.torrent")), fileActions.opened());
    }

    @Test
    @DisplayName("압축을 풀어 나온 프로그램은 다운로드 표시가 있어도 옮기지 않는다")
    void shouldLeaveExtractedProgram() throws Exception {
        start();
        Path program = Files.writeString(downloads.resolve("tool.exe"), "program");
        TestFiles.markAsDownloaded(program, URL + "tool.zip");
        Files.writeString(downloads.resolve("tool.dll"), "library");

        await(() -> engine.history().size() == 1);
        assertEquals(LeaveReason.NOT_FROM_BROWSER, onlyRecord().leaveReason());
        assertTrue(Files.exists(program));
        assertFalse(Files.exists(downloads.resolve("실행파일")));
    }

    @Test
    @DisplayName("꺼져 있던 동안 풀어 놓은 프로그램도 옮기지 않는다")
    void shouldLeaveProgramExtractedWhileOff() throws Exception {
        start();
        stop();
        Path program = Files.writeString(downloads.resolve("tool.exe"), "program");
        TestFiles.markAsDownloaded(program, URL + "tool.zip");

        start();

        await(() -> engine.history().size() == 1);
        assertTrue(Files.exists(program));
        assertFalse(Files.exists(downloads.resolve("실행파일")));
    }

    @Test
    @DisplayName("맞는 규칙이 없는 파일은 그대로 두고, 나중에 규칙을 만들면 그때 정리한다")
    void shouldRouteLeftFileAfterRuleIsAdded() throws Exception {
        start();
        Path file = TestFiles.downloadWithBrowser(downloads, "지도.w3x", "내용", URL + "map.w3x");
        await(() -> engine.history().size() == 1);
        assertEquals(LeaveReason.NO_RULE, onlyRecord().leaveReason());

        List<RoutingRule> rules = new ArrayList<>(settings.rules());
        rules.add(RoutingRule.forExtensions("지도", List.of("w3x"), "지도").withOpenAfterRouting(true));
        engine.applySettings(settings.withRules(rules));

        await(() -> Files.exists(downloads.resolve("지도").resolve("지도.w3x")));
        await(() -> onlyRecord().state() == RouteState.KEEPING_ORIGINAL);
        assertTrue(Files.exists(file));
        assertTrue(fileActions.opened().isEmpty(), "예전에 받은 파일을 갑자기 열면 안 된다.");
    }

    @Test
    @DisplayName("위에 있는 규칙을 먼저 적용해 같은 zip도 받은 사이트에 따라 나눈다")
    void shouldRouteBySite() throws Exception {
        RoutingRule comics = new RoutingRule("만화", true, List.of("zip"), List.of("comics.example"), List.of(), "만화", false);
        List<RoutingRule> rules = new ArrayList<>(List.of(comics));
        rules.addAll(settings.rules());
        settings = settings.withRules(rules);
        start();

        TestFiles.downloadWithBrowser(downloads, "1화.zip", "만화", "https://img.comics.example/1");
        TestFiles.downloadWithBrowser(downloads, "도구.zip", "도구", URL + "tool.zip");

        await(() -> Files.exists(downloads.resolve("만화").resolve("1화.zip")));
        await(() -> Files.exists(downloads.resolve("압축파일").resolve("도구.zip")));
    }

    @Test
    @DisplayName("처음 켜기 전부터 있던 파일은 건드리지 않고, 꺼져 있던 동안 받은 파일은 켤 때 정리한다")
    void shouldCatchUpOnlyNewFiles() throws Exception {
        Path old = TestFiles.downloadWithBrowser(downloads, "예전 파일.pdf", "예전", URL + "old.pdf");
        start();
        stop();
        TestFiles.downloadWithBrowser(downloads, "꺼진 동안.pdf", "새 파일", URL + "new.pdf");

        start();

        await(() -> Files.exists(downloads.resolve("pdf").resolve("꺼진 동안.pdf")));
        pause(QUIET);
        assertTrue(Files.exists(old));
        assertFalse(Files.exists(downloads.resolve("pdf").resolve("예전 파일.pdf")));
    }

    @Test
    @DisplayName("한참 전에 받아 둔 토렌트는 컴퓨터를 켤 때 정리만 하고 열지 않는다")
    void shouldNotOpenOldTorrentOnStart() throws Exception {
        start();
        stop();
        TestFiles.downloadWithBrowser(downloads, "어제 받음.torrent", "torrent", URL + "a.torrent");
        clock.skip(Duration.ofHours(12));

        start();

        await(() -> Files.exists(downloads.resolve("토렌트").resolve("어제 받음.torrent")));
        pause(QUIET);
        assertTrue(fileActions.opened().isEmpty());
    }

    @Test
    @DisplayName("컴퓨터를 껐다 켜도 남겨 둔 원래 파일을 시간에 맞춰 정리한다")
    void shouldContinueKeepingAfterRestart() throws Exception {
        start();
        Path original = TestFiles.downloadWithBrowser(downloads, "설명서.pdf", "내용", URL + "manual.pdf");
        await(() -> engine.history().size() == 1);
        stop();
        clock.skip(KEEP_TIME_OVER);

        start();

        await(() -> Files.notExists(original));
        assertEquals("내용", Files.readString(downloads.resolve("pdf").resolve("설명서.pdf")));
    }

    @Test
    @DisplayName("받은 문서를 고쳐 저장하면 정리된 문서에 바로 반영한다")
    void shouldReflectEditedDocument() throws Exception {
        start();
        Path original = TestFiles.downloadWithBrowser(downloads, "견적서.xlsx", "처음", URL + "a.xlsx");
        Path routed = downloads.resolve("문서").resolve("견적서.xlsx");
        await(() -> engine.history().size() == 1);

        TestFiles.saveLikeOffice(original, "고친 내용");
        await(() -> Files.exists(routed) && Files.readString(routed).equals("고친 내용"));

        clock.skip(KEEP_TIME_OVER);
        await(() -> Files.notExists(original));
        assertEquals("고친 내용", Files.readString(routed));
        assertEquals(List.of("처음"), fileActions.trashedContents());
    }

    @Test
    @DisplayName("원래 위치에서 다른 폴더로 옮기거나 이름을 바꾸면 그대로 따라간다")
    void shouldFollowUser() throws Exception {
        start();
        Path moved = TestFiles.downloadWithBrowser(downloads, "자막.ass", "자막", URL + "a.ass");
        Path renamed = TestFiles.downloadWithBrowser(downloads, "표지.jpg", "그림", URL + "a.jpg");
        await(() -> engine.history().size() == 2);

        Path anime = Files.createDirectory(downloads.resolve("애니"));
        Files.move(moved, anime.resolve("1화.ass"));
        Files.move(renamed, downloads.resolve("새 표지.jpg"));

        await(() -> Files.notExists(downloads.resolve("자막").resolve("자막.ass")));
        await(() -> Files.exists(downloads.resolve("이미지").resolve("새 표지.jpg")));
        assertEquals("자막", Files.readString(anime.resolve("1화.ass")));
        assertFalse(Files.exists(downloads.resolve("이미지").resolve("표지.jpg")));
        pause(QUIET);
        assertEquals(2, engine.history().size());
    }

    @Test
    @DisplayName("되돌린 파일은 다시 켜도 또 정리하지 않는다")
    void shouldNotRouteUndoneFileAgain() throws Exception {
        start();
        Path original = TestFiles.downloadWithBrowser(downloads, "설명서.pdf", "내용", URL + "manual.pdf");
        Path routed = downloads.resolve("pdf").resolve("설명서.pdf");
        await(() -> engine.history().size() == 1);
        clock.skip(KEEP_TIME_OVER);
        await(() -> Files.notExists(original));

        engine.undo(onlyRecord().id()).get(5, TimeUnit.SECONDS);
        assertTrue(Files.exists(original));
        assertFalse(Files.exists(routed));

        pause(QUIET);
        stop();
        start();
        pause(QUIET);
        assertTrue(Files.exists(original));
        assertFalse(Files.exists(routed));
    }

    @Test
    @DisplayName("정리된 파일을 직접 꺼내 오면 되돌린 것으로 보고 다시 넣지 않는다")
    void shouldRespectFileTakenBack() throws Exception {
        start();
        Path original = TestFiles.downloadWithBrowser(downloads, "설명서.pdf", "내용", URL + "manual.pdf");
        Path routed = downloads.resolve("pdf").resolve("설명서.pdf");
        await(() -> engine.history().size() == 1);
        clock.skip(KEEP_TIME_OVER);
        await(() -> onlyRecord().state() == RouteState.COMPLETED);

        Files.move(routed, original);

        await(() -> onlyRecord().state() == RouteState.UNDONE);
        assertTrue(Files.exists(original));
        assertFalse(Files.exists(routed));
    }

    @Test
    @DisplayName("멈춰 둔 동안 받은 파일은 다시 시작한 뒤에도 건드리지 않는다")
    void shouldLeaveFilesWhilePaused() throws Exception {
        start();
        engine.setPaused(true);
        await(() -> engine.status().state() == EngineStatus.State.PAUSED);
        Path file = TestFiles.downloadWithBrowser(downloads, "설명서.pdf", "내용", URL + "manual.pdf");
        await(() -> engine.history().size() == 1);

        engine.setPaused(false);
        pause(QUIET);

        assertEquals(LeaveReason.PAUSED, onlyRecord().leaveReason());
        assertTrue(Files.exists(file));
        assertFalse(Files.exists(downloads.resolve("pdf")));
    }

    @Test
    @DisplayName("다른 프로그램이 원래 파일을 쓰는 중이면 끝날 때까지 기다렸다가 지운다")
    void shouldWaitForProgramUsingOriginal() throws Exception {
        start();
        Path original = TestFiles.downloadWithBrowser(downloads, "자료.zip", "내용", URL + "a.zip");
        await(() -> engine.history().size() == 1);

        try (FileChannel ignored = FileChannel.open(original, StandardOpenOption.READ, NOSHARE_DELETE)) {
            clock.skip(KEEP_TIME_OVER);
            pause(QUIET);
            assertTrue(Files.exists(original));
        }
        await(() -> Files.notExists(original));
    }

    @Test
    @DisplayName("그림 폴더와 함께 저장한 웹 페이지는 옮기지 않는다")
    void shouldLeaveWebPageWithFolder() throws Exception {
        start();
        Files.createDirectory(downloads.resolve("기사_files"));
        Path page = TestFiles.downloadWithBrowser(downloads, "기사.html", "<html>", URL + "a.html");

        await(() -> engine.history().size() == 1);
        assertEquals(LeaveReason.COMPANION_FOLDER, onlyRecord().leaveReason());
        assertTrue(Files.exists(page));
    }

    @Test
    @DisplayName("보낼 폴더를 만들 수 없으면 원래 파일을 두고 실패를 알린다")
    void shouldReportFailure() throws Exception {
        Files.writeString(downloads.resolve("pdf"), "폴더가 아니라 파일");
        start();
        List<RouteRecord> failures = new ArrayList<>();
        engine.addListener(new EngineListener() {
            @Override
            public void failed(RouteRecord record) {
                failures.add(record);
            }
        });

        Path file = TestFiles.downloadWithBrowser(downloads, "설명서.pdf", "내용", URL + "manual.pdf");
        await(() -> onlyRecordState() == RouteState.FAILED);
        assertEquals(1, failures.size());
        assertTrue(Files.exists(file));

        Files.delete(downloads.resolve("pdf"));
        await(() -> onlyRecordState() == RouteState.KEEPING_ORIGINAL);
        assertEquals("내용", Files.readString(downloads.resolve("pdf").resolve("설명서.pdf")));
    }

    @Test
    @DisplayName("다운로드 폴더가 늦게 연결되면 기다렸다가 지켜보기 시작한다")
    void shouldWaitForFolder() throws Exception {
        Files.delete(downloads);
        start();
        pause(Duration.ofMillis(200));
        assertEquals(EngineStatus.State.FOLDER_MISSING, engine.status().state());

        Files.createDirectory(downloads);
        await(() -> engine.status().state() == EngineStatus.State.WATCHING);

        TestFiles.downloadWithBrowser(downloads, "설명서.pdf", "내용", URL + "manual.pdf");
        await(() -> Files.exists(downloads.resolve("pdf").resolve("설명서.pdf")));
    }

    @Test
    @DisplayName("다운로드 폴더의 이름이 바뀌고 그 자리에 새 폴더가 생기면 새 폴더를 이어서 지켜본다")
    void shouldFollowReplacedFolder() throws Exception {
        Files.setAttribute(downloads, "creationTime", FileTime.from(Instant.now().minus(Duration.ofDays(1))));
        start();
        await(() -> engine.status().state() == EngineStatus.State.WATCHING);

        Files.move(downloads, tempDirectory.resolve("옛 다운로드"));
        Files.createDirectory(downloads);
        pause(Duration.ofMillis(300));

        TestFiles.downloadWithBrowser(downloads, "설명서.pdf", "내용", URL + "manual.pdf");
        await(() -> Files.exists(downloads.resolve("pdf").resolve("설명서.pdf")));
        assertEquals(EngineStatus.State.WATCHING, engine.status().state());
    }

    @Test
    @DisplayName("한꺼번에 많이 받아도 하나도 빠뜨리지 않는다")
    void shouldHandleManyDownloads() throws Exception {
        start();
        for (int i = 0; i < 300; i++) {
            TestFiles.downloadWithBrowser(downloads, "만화 " + i + "화.zip", "내용 " + i, URL + i + ".zip");
        }

        await(() -> engine.history().stream().filter(record -> record.state() == RouteState.KEEPING_ORIGINAL).count() == 300);
        try (var files = Files.list(downloads.resolve("압축파일"))) {
            assertEquals(300, files.count());
        }
    }

    @Test
    @DisplayName("쌓여 있던 파일은 요청할 때만 정리하고, 토렌트를 열지 않으며, 한 번에 되돌릴 수 있다")
    void shouldCleanUpExistingFilesOnRequest() throws Exception {
        TestFiles.downloadWithBrowser(downloads, "옛날 자료.zip", "자료", URL + "a.zip");
        TestFiles.downloadWithBrowser(downloads, "옛날.torrent", "torrent", URL + "a.torrent");
        Files.writeString(downloads.resolve("tool.exe"), "직접 풀어 둔 프로그램");
        Files.writeString(downloads.resolve("tool.dll"), "library");
        start();
        clock.skip(Duration.ofDays(30));

        CleanupPlan plan = engine.planCleanup().get(5, TimeUnit.SECONDS);
        assertEquals(1, plan.untouched());
        assertEquals(List.of("토렌트", "압축 파일"), names(plan, true));
        assertEquals(List.of("실행 파일"), names(plan, false));

        List<CleanupPlan.Group> downloaded = plan.groups().stream().filter(CleanupPlan.Group::downloaded).toList();
        CleanupResult result = engine.cleanUp(downloaded, NO_PROGRESS).get(5, TimeUnit.SECONDS);

        assertEquals(new CleanupResult(2, 0, 0), result);
        assertTrue(Files.exists(downloads.resolve("압축파일").resolve("옛날 자료.zip")));
        assertFalse(Files.exists(downloads.resolve("옛날 자료.zip")));
        assertTrue(Files.exists(downloads.resolve("tool.exe")));
        assertTrue(fileActions.opened().isEmpty());

        String batch = engine.history().getFirst().batch();
        assertEquals(new CleanupResult(2, 0, 0), engine.undoCleanup(batch, NO_PROGRESS).get(5, TimeUnit.SECONDS));
        pause(QUIET);
        assertEquals("자료", Files.readString(downloads.resolve("옛날 자료.zip")));
        assertFalse(Files.exists(downloads.resolve("압축파일").resolve("옛날 자료.zip")));
    }

    @Test
    @DisplayName("쌓여 있던 파일에 중복이 있으면 하나만 옮기고 나머지는 휴지통으로 보내며, 되돌리면 모두 돌아온다")
    void shouldRestoreDuplicatesOnUndo() throws Exception {
        List<String> names = List.of("자료.zip", "자료 (1).zip", "자료 (2).zip");
        for (String name : names) {
            TestFiles.downloadWithBrowser(downloads, name, "똑같은 내용", URL + "a.zip");
        }
        start();
        clock.skip(Duration.ofDays(30));

        CleanupPlan plan = engine.planCleanup().get(5, TimeUnit.SECONDS);
        assertEquals(new CleanupResult(1, 2, 0), engine.cleanUp(plan.groups(), NO_PROGRESS).get(5, TimeUnit.SECONDS));
        assertEquals(List.of("자료.zip"), filesIn(downloads.resolve("압축파일")));
        assertEquals(List.of("똑같은 내용", "똑같은 내용"), fileActions.trashedContents());

        String batch = engine.history().getFirst().batch();
        assertEquals(new CleanupResult(3, 0, 0), engine.undoCleanup(batch, NO_PROGRESS).get(5, TimeUnit.SECONDS));
        assertEquals(names.stream().sorted().toList(), filesIn(downloads));
        assertEquals(List.of(), filesIn(downloads.resolve("압축파일")));
    }

    @Test
    @DisplayName("남겨 두는 시간이 끝나는 순간 되돌려도 파일은 반드시 하나 이상 남는다")
    void shouldNeverLoseFileWhenUndoMeetsSettle() throws Exception {
        for (int i = 0; i < 100; i++) {
            TestFiles.downloadWithBrowser(downloads, "자료 " + i + ".zip", "내용 " + i, URL + i + ".zip");
        }
        start();
        CleanupPlan plan = engine.planCleanup().get(5, TimeUnit.SECONDS);
        engine.cleanUp(plan.groups(), NO_PROGRESS).get(5, TimeUnit.SECONDS);
        assertEquals(RouteState.KEEPING_ORIGINAL, engine.history().getFirst().state());

        clock.skip(KEEP_TIME_OVER);
        engine.applySettings(settings.withKeepOriginalMinutes(1));
        engine.undoCleanup(engine.history().getFirst().batch(), NO_PROGRESS).get(10, TimeUnit.SECONDS);
        pause(QUIET);

        for (int i = 0; i < 100; i++) {
            String name = "자료 " + i + ".zip";
            Path original = downloads.resolve(name);
            Path routed = downloads.resolve("압축파일").resolve(name);
            assertTrue(Files.exists(original) || Files.exists(routed), name + "이 사라졌다.");
        }
    }

    @Test
    @DisplayName("한꺼번에 정리하는 도중에 꺼도 옮긴 파일은 모두 기록되어 되돌릴 수 있다")
    void shouldRecordEveryFileWhenClosedDuringCleanup() throws Exception {
        for (int i = 0; i < 300; i++) {
            TestFiles.downloadWithBrowser(downloads, "자료 " + i + ".zip", "내용 " + i, URL + i + ".zip");
        }
        start();
        clock.skip(Duration.ofDays(30));
        CleanupPlan plan = engine.planCleanup().get(5, TimeUnit.SECONDS);
        engine.cleanUp(plan.groups(), NO_PROGRESS);
        await(() -> !engine.history().isEmpty());
        stop();

        int moved = filesIn(downloads.resolve("압축파일")).size();
        assertTrue(moved > 0 && moved < 300, "정리하는 도중에 꺼야 한다: " + moved);
        assertEquals(300, moved + filesIn(downloads).size());
        start();
        assertEquals(moved, engine.history().size());
    }

    @Test
    @DisplayName("다운로드가 이어지는 중에 꺼져도 기록이 남고, 다시 켜면 빠진 파일을 마저 정리한다")
    void shouldSurviveCloseDuringDownloads() throws Exception {
        start();
        for (int i = 0; i < 60; i++) {
            TestFiles.downloadWithBrowser(downloads, "자료 " + i + ".zip", "내용 " + i, URL + i + ".zip");
            if (i % 20 == 10) {
                stop();
                start();
            }
        }

        await(() -> engine.history().size() == 60);
        assertEquals(60, filesIn(downloads.resolve("압축파일")).size());
    }

    private static final Progress NO_PROGRESS = new Progress() {
        @Override
        public void advanced(int done, int total) {
        }

        @Override
        public boolean isCancelled() {
            return false;
        }
    };

    private static List<String> names(CleanupPlan plan, boolean downloaded) {
        return plan.groups().stream()
                .filter(group -> group.downloaded() == downloaded)
                .map(group -> group.rule().name())
                .toList();
    }

    private static List<String> filesIn(Path directory) throws IOException {
        try (var files = Files.list(directory)) {
            return files.filter(Files::isRegularFile).map(file -> file.getFileName().toString()).sorted().toList();
        }
    }

    private void start() throws IOException {
        history = HistoryStore.open(historyFile);
        engine = new RouterEngine(settings, history, fileActions, new FsutilLinkFinder(), FAST, clock);
        engine.start();
        if (Files.isDirectory(downloads)) {
            await(() -> engine.status().state() == EngineStatus.State.WATCHING);
        }
    }

    private void stop() throws IOException {
        if (engine != null) {
            engine.close();
            history.close();
            engine = null;
        }
    }

    private RouteRecord onlyRecord() {
        List<RouteRecord> records = engine.history();
        assertEquals(1, records.size());
        return records.getFirst();
    }

    private RouteState onlyRecordState() {
        return engine.history().isEmpty() ? null : onlyRecord().state();
    }

    private static void pause(Duration duration) throws InterruptedException {
        Thread.sleep(duration);
    }

    private static void await(Callable<Boolean> condition) {
        long deadline = System.nanoTime() + Duration.ofSeconds(10).toNanos();
        while (System.nanoTime() < deadline) {
            try {
                if (condition.call()) {
                    return;
                }
                Thread.sleep(10);
            } catch (Exception e) {
                // 파일이 바뀌는 순간에는 잠깐 읽지 못할 수 있다.
            }
        }
        fail("10초 안에 기대한 상태가 되지 않았습니다.");
    }
}
