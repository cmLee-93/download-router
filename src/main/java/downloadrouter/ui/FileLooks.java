package downloadrouter.ui;

import downloadrouter.processing.FileNames;

import javax.swing.Icon;
import javax.swing.SwingUtilities;
import javax.swing.filechooser.FileSystemView;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 파일이 아직 그 자리에 있는지와 Windows 파일 아이콘을 알아낸다.
 * 쉬고 있던 디스크가 깨어나는 동안 창이 멈추지 않도록 별도 스레드에서 확인한다.
 */
final class FileLooks implements AutoCloseable {

    record Look(Icon icon, boolean missing) {
    }

    private static final int ICON_SIZE = 32;
    /** 파일마다 아이콘이 다른 종류. 나머지는 확장자별로 하나만 읽는다. */
    private static final Set<String> OWN_ICON = Set.of("exe", "lnk", "ico", "url");
    private static final Look UNKNOWN = new Look(null, false);

    private final Map<Path, Look> looks = new HashMap<>();
    private final Map<String, Icon> icons = new HashMap<>();
    private final Runnable changed;
    private final ExecutorService worker =
            Executors.newSingleThreadExecutor(Thread.ofPlatform().name("file-looks").daemon().factory());

    FileLooks(Runnable changed) {
        this.changed = changed;
    }

    /** 아직 모르면 우선 비어 있는 모습을 주고, 알아낸 뒤 다시 그리게 한다. */
    Look of(Path file) {
        Look known = looks.get(file);
        if (known != null) {
            return known;
        }

        looks.put(file, UNKNOWN);
        worker.execute(() -> {
            boolean missing = Files.notExists(file);
            Icon icon = missing ? null : iconOf(file);
            SwingUtilities.invokeLater(() -> {
                looks.put(file, new Look(icon, missing));
                changed.run();
            });
        });
        return UNKNOWN;
    }

    /** 창을 다시 볼 때 불러서, 그사이 지우거나 옮긴 파일을 새로 확인하게 한다. */
    void refresh() {
        looks.clear();
        changed.run();
    }

    @Override
    public void close() {
        worker.shutdownNow();
    }

    private Icon iconOf(Path file) {
        String extension = FileNames.extensionOf(file.getFileName().toString());
        if (OWN_ICON.contains(extension)) {
            return readIcon(file);
        }
        return icons.computeIfAbsent(extension, key -> readIcon(file));
    }

    private static Icon readIcon(Path file) {
        return FileSystemView.getFileSystemView().getSystemIcon(file.toFile(), ICON_SIZE, ICON_SIZE);
    }
}
