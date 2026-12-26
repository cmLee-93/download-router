package downloadrouter;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.logging.FileHandler;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.logging.SimpleFormatter;

/** 무슨 일이 있었는지 나중에 확인할 수 있도록 파일에 기록한다. 오래된 내용은 자동으로 지워진다. */
final class LogFiles {

    private static final String LINE_FORMAT = "%1$tF %1$tT %4$s %5$s%6$s%n";
    private static final int MAX_BYTES = 1_000_000;
    private static final int FILE_COUNT = 3;

    private LogFiles() {
    }

    static void open(Path directory) {
        System.setProperty("java.util.logging.SimpleFormatter.format", LINE_FORMAT);
        try {
            Files.createDirectories(directory);
            FileHandler handler = new FileHandler(directory + "/download-router.%g.log", MAX_BYTES, FILE_COUNT, true);
            handler.setEncoding("UTF-8");
            handler.setFormatter(new SimpleFormatter());
            Logger.getLogger("").addHandler(handler);
        } catch (IOException e) {
            // 기록을 남기지 못해도 정리는 할 수 있다.
            Logger.getLogger(LogFiles.class.getName()).log(Level.WARNING, "기록 파일을 만들지 못했습니다.", e);
        }

        Thread.setDefaultUncaughtExceptionHandler((thread, failure) ->
                Logger.getLogger(thread.getName()).log(Level.SEVERE, "처리하지 못한 오류가 났습니다.", failure));
    }
}
