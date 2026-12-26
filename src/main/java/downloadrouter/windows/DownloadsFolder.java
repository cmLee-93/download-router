package downloadrouter.windows;

import java.io.IOException;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.logging.Level;
import java.util.logging.Logger;

/** Windows에 지정된 다운로드 폴더를 찾는다. 사용자가 위치를 옮겼어도 따라간다. */
public final class DownloadsFolder {

    private static final Logger LOG = Logger.getLogger(DownloadsFolder.class.getName());
    private static final String SHELL_FOLDERS =
            "HKCU\\Software\\Microsoft\\Windows\\CurrentVersion\\Explorer\\User Shell Folders";
    private static final String DOWNLOADS_ID = "{374DE290-123F-4565-9164-39C4925E467B}";

    private static Path located;

    private DownloadsFolder() {
    }

    public static synchronized Path locate() {
        if (located == null) {
            located = findRegistered();
        }
        return located;
    }

    private static Path findRegistered() {
        Path fallback = Path.of(System.getProperty("user.home"), "Downloads");
        try {
            return WindowsRegistry.read(SHELL_FOLDERS, DOWNLOADS_ID)
                    .map(value -> value.replace("%USERPROFILE%", System.getProperty("user.home")))
                    .map(Path::of)
                    .orElse(fallback);
        } catch (IOException | InvalidPathException e) {
            LOG.log(Level.WARNING, "Windows 다운로드 폴더 위치를 읽지 못해 기본 위치를 씁니다.", e);
            return fallback;
        }
    }
}
