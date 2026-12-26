package downloadrouter.windows;

import java.awt.Desktop;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.logging.Level;
import java.util.logging.Logger;

public final class DesktopFileActions implements FileActions {

    private static final Logger LOG = Logger.getLogger(DesktopFileActions.class.getName());

    @Override
    public void open(Path file) throws IOException {
        requireExisting(file);
        try {
            Desktop.getDesktop().open(file.toFile());
        } catch (IOException e) {
            // Java는 실행 파일을 열어 주지 않는다. 탐색기에 맡기면 두 번 눌러 연 것과 똑같이 보안 확인을 거쳐 열리고,
            // 연결된 프로그램이 없는 파일이면 무엇으로 열지 묻는 창이 나온다.
            LOG.log(Level.FINE, "탐색기로 다시 엽니다: " + file, e);
            explorer("\"%DOWNLOAD_ROUTER_FILE%\"", file);
        }
    }

    @Override
    public void reveal(Path file) throws IOException {
        requireExisting(file);
        explorer("/select,\"%DOWNLOAD_ROUTER_FILE%\"", file);
    }

    @Override
    public boolean moveToTrash(Path file) {
        try {
            return Desktop.getDesktop().moveToTrash(file.toFile()) && Files.notExists(file);
        } catch (IllegalArgumentException | UnsupportedOperationException e) {
            LOG.log(Level.WARNING, "휴지통으로 보내지 못했습니다: " + file, e);
            return false;
        }
    }

    /** 쉼표나 &가 든 이름도 있어, 경로는 환경 변수로 넘기고 명령에는 따옴표로 감싸 적는다. */
    private static void explorer(String arguments, Path file) throws IOException {
        ProcessBuilder explorer = new ProcessBuilder("cmd.exe", "/d", "/c", "explorer.exe " + arguments);
        explorer.environment().put("DOWNLOAD_ROUTER_FILE", file.toAbsolutePath().toString());
        explorer.start();
    }

    private static void requireExisting(Path file) throws NoSuchFileException {
        if (Files.notExists(file)) {
            throw new NoSuchFileException(file.toString());
        }
    }
}
