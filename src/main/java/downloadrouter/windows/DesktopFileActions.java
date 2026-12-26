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
    private static final int MAX_PATH = 260;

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
        if (!hasTrash(file.toAbsolutePath())) {
            LOG.info("휴지통으로 보낼 수 없어 그대로 둡니다: " + file);
            return false;
        }
        try {
            return Desktop.getDesktop().moveToTrash(file.toFile()) && Files.notExists(file);
        } catch (IllegalArgumentException | UnsupportedOperationException e) {
            LOG.log(Level.WARNING, "휴지통으로 보내지 못했습니다: " + file, e);
            return false;
        }
    }

    /**
     * Windows는 휴지통이 없는 드라이브의 파일을 묻지 않고 완전히 지워 버린다.
     * 경로가 너무 길면 Java가 뒷부분을 잘라서 넘기므로 엉뚱한 파일을 건드릴 수 있다.
     */
    private static boolean hasTrash(Path file) {
        return file.toString().length() < MAX_PATH && Files.isDirectory(file.getRoot().resolve("$Recycle.Bin"));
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
