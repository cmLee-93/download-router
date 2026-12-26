package downloadrouter;

import downloadrouter.config.AppPaths;
import downloadrouter.config.SettingsStore;
import downloadrouter.engine.RouterEngine;
import downloadrouter.engine.Timing;
import downloadrouter.history.HistoryStore;
import downloadrouter.ui.AppContext;
import downloadrouter.ui.UserInterface;
import downloadrouter.windows.AutoStart;
import downloadrouter.windows.DesktopFileActions;
import downloadrouter.windows.FileActions;
import downloadrouter.windows.FsutilLinkFinder;

import java.awt.EventQueue;
import java.io.IOException;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.logging.Level;
import java.util.logging.Logger;

public final class DownloadRouterApplication {

    /** 창을 열지 않고 트레이 아이콘으로만 시작한다. Windows가 자동으로 실행할 때 쓴다. */
    private static final String BACKGROUND = "--background";
    /** 실행 중인 프로그램을 끝낸다. 새 버전을 설치할 때 쓴다. */
    private static final String QUIT = "--quit";
    private static final Duration QUIT_TIMEOUT = Duration.ofSeconds(20);

    private static final Logger LOG = Logger.getLogger(DownloadRouterApplication.class.getName());

    private DownloadRouterApplication() {
    }

    public static void main(String[] args) throws Exception {
        List<String> options = List.of(args);
        AppPaths paths = AppPaths.resolve();
        if (options.contains(QUIT)) {
            System.exit(SingleInstance.quitRunning(paths.home(), QUIT_TIMEOUT) ? 0 : 1);
        }

        boolean background = options.contains(BACKGROUND);
        Optional<SingleInstance> instance = SingleInstance.acquire(paths.home());
        if (instance.isEmpty()) {
            if (!background) {
                SingleInstance.send(paths.home(), SingleInstance.Request.SHOW);
            }
            return;
        }

        LogFiles.open(paths.logDirectory());
        try {
            run(paths, instance.get(), background);
        } catch (IOException | RuntimeException e) {
            LOG.log(Level.SEVERE, "시작하지 못했습니다.", e);
            EventQueue.invokeAndWait(() -> UserInterface.reportStartFailure(e));
        }
        System.exit(0);
    }

    /** 종료를 요청받을 때까지 실행한다. */
    private static void run(AppPaths paths, SingleInstance instance, boolean background) throws Exception {
        SettingsStore settingsStore = new SettingsStore(paths.settingsFile());
        SettingsStore.Loaded loaded = settingsStore.load();
        FileActions fileActions = new DesktopFileActions();
        CountDownLatch quit = new CountDownLatch(1);

        try (instance;
             HistoryStore history = HistoryStore.open(paths.historyFile());
             RouterEngine engine = new RouterEngine(
                     loaded.settings(), history, fileActions, new FsutilLinkFinder(),
                     Timing.standard(), Clock.systemDefaultZone()
             )) {
            // 작업 표시줄이 늦게 응답하더라도 정리는 먼저 시작한다.
            engine.start();
            AppContext context = new AppContext(engine, settingsStore, fileActions, paths);
            UserInterface[] created = new UserInterface[1];
            EventQueue.invokeAndWait(() -> created[0] = new UserInterface(context, quit::countDown));
            UserInterface userInterface = created[0];

            instance.listen(request -> {
                switch (request) {
                    case SHOW -> EventQueue.invokeLater(userInterface::openWindow);
                    case QUIT -> quit.countDown();
                }
            });
            EventQueue.invokeLater(() -> {
                if (!background) {
                    userInterface.openWindow();
                }
                if (loaded.problem() != null) {
                    userInterface.warn("설정을 확인해 주세요", loaded.problem());
                }
            });
            if (loaded.settings().startWithWindows()) {
                refreshAutoStart();
            }

            quit.await();
            LOG.info("종료");
            EventQueue.invokeAndWait(userInterface::close);
        }
    }

    private static void refreshAutoStart() {
        try {
            AutoStart.refresh();
        } catch (IOException e) {
            LOG.log(Level.WARNING, "자동 실행을 등록하지 못했습니다.", e);
        }
    }
}
