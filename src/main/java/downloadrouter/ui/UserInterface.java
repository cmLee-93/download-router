package downloadrouter.ui;

import downloadrouter.engine.EngineListener;
import downloadrouter.engine.EngineStatus;
import downloadrouter.history.RouteRecord;

import javax.swing.JMenuItem;
import javax.swing.JOptionPane;
import javax.swing.JPopupMenu;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import java.awt.Frame;
import java.awt.Rectangle;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/** 트레이 아이콘, 알림, 창을 관리한다. 대부분의 시간은 아이콘만 떠 있으므로 창과 화면 모양은 볼 때 준비한다. */
public final class UserInterface implements EngineListener {

    private static final int GATHER_MILLIS = 1_500;
    private static final Duration FAILURE_NOTICE_INTERVAL = Duration.ofMinutes(1);

    private final AppContext context;
    private final Runnable quit;
    private final Tray tray;
    /** 여러 파일을 한꺼번에 받았을 때 알림이 줄줄이 뜨지 않게 잠깐 모은다. */
    private final List<RouteRecord> justRouted = new ArrayList<>();
    private final Timer gather = new Timer(GATHER_MILLIS, event -> announceRouted());

    private Instant lastFailureNotice = Instant.EPOCH;
    private MainWindow window;
    private Rectangle lastBounds;

    /** 화면 스레드에서 만들어야 한다. */
    public UserInterface(AppContext context, Runnable quit) {
        this.context = context;
        this.quit = quit;
        this.tray = new Tray(this::openWindow, this::createMenu);
        gather.setRepeats(false);
        context.engine().addListener(this);
        tray.show(context.engine().status());
        tray.install();
    }

    /** 프로그램을 시작하지 못했을 때 이유를 알린다. */
    public static void reportStartFailure(Throwable cause) {
        Theme.setUp();
        JOptionPane.showMessageDialog(
                null, "Download Router를 시작하지 못했습니다.\n" + cause, "Download Router", JOptionPane.ERROR_MESSAGE
        );
    }

    public void openWindow() {
        if (window == null) {
            Theme.setUp();
            window = new MainWindow(context);
            if (lastBounds == null) {
                window.setLocationRelativeTo(null);
            } else {
                window.setBounds(lastBounds);
            }
            window.addWindowListener(new WindowAdapter() {
                @Override
                public void windowClosing(WindowEvent event) {
                    if (window.getExtendedState() == Frame.NORMAL) {
                        lastBounds = window.getBounds();
                    }
                }

                @Override
                public void windowClosed(WindowEvent event) {
                    window = null;
                    // 창이 쓰던 메모리를 바로 Windows에 돌려준다. 다음에 열 때까지 며칠이 걸릴 수도 있다.
                    System.gc();
                }
            });
        }

        window.setExtendedState(window.getExtendedState() & ~Frame.ICONIFIED);
        window.setVisible(true);
        // 뒤에서 실행 중인 프로그램의 창은 다른 창에 가려질 수 있어 잠깐 맨 위로 올린다.
        window.setAlwaysOnTop(true);
        window.toFront();
        window.setAlwaysOnTop(false);
    }

    public void warn(String title, String text) {
        tray.warn(title, text);
    }

    public void close() {
        context.engine().removeListener(this);
        gather.stop();
        tray.remove();
        if (window != null) {
            window.dispose();
        }
    }

    @Override
    public void statusChanged(EngineStatus status) {
        SwingUtilities.invokeLater(() -> tray.show(status));
    }

    @Override
    public void routed(RouteRecord record) {
        if (context.settings().notifyWhenRouted()) {
            SwingUtilities.invokeLater(() -> {
                justRouted.add(record);
                gather.restart();
            });
        }
    }

    @Override
    public void failed(RouteRecord record) {
        SwingUtilities.invokeLater(() -> {
            Instant now = Instant.now();
            if (lastFailureNotice.plus(FAILURE_NOTICE_INTERVAL).isBefore(now)) {
                lastFailureNotice = now;
                tray.warn("정리하지 못한 파일이 있습니다", record.fileName() + "\n원래 자리에 그대로 두었습니다.");
            }
        });
    }

    private void announceRouted() {
        RouteRecord first = justRouted.getFirst();
        Path watchDirectory = context.engine().status().directory();
        String text = justRouted.size() == 1
                ? Texts.folder(first.destinationPath().getParent(), watchDirectory) + " 폴더로 정리했습니다."
                : "이 파일을 포함해 " + Texts.count(justRouted.size()) + "를 정리했습니다.";
        tray.inform(first.fileName(), text);
        justRouted.clear();
    }

    private JPopupMenu createMenu() {
        EngineStatus status = context.engine().status();
        boolean paused = status.state() == EngineStatus.State.PAUSED;

        Theme.setUp();
        JPopupMenu menu = new JPopupMenu();
        menu.add(item("열기", Glyph.HISTORY, this::openWindow));
        menu.add(item("다운로드 폴더", Glyph.FOLDER, () -> openFolder(status.directory())));
        menu.addSeparator();
        if (status.state() != EngineStatus.State.FOLDER_MISSING) {
            menu.add(item(
                    paused ? "다시 시작" : "잠시 멈추기",
                    paused ? Glyph.PLAY : Glyph.PAUSE,
                    () -> context.engine().setPaused(!paused)
            ));
        }
        menu.add(item("종료", Glyph.CLOSE, quit));
        return menu;
    }

    private void openFolder(Path folder) {
        Background.run(
                () -> {
                    context.fileActions().open(folder);
                    return folder;
                },
                done -> { },
                failure -> Dialogs.error(null, "폴더를 열지 못했습니다.", failure)
        );
    }

    private static JMenuItem item(String text, Glyph glyph, Runnable action) {
        JMenuItem item = new JMenuItem(text, glyph.icon(15));
        item.addActionListener(event -> action.run());
        return item;
    }
}
