package downloadrouter.config;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

public class AppConfig {

    private static final Path CONFIG_PATH =
            Path.of("config", "download-router.properties");

    private final Path watchDirectory;

    private AppConfig(Path watchDirectory) {
        this.watchDirectory = watchDirectory;
    }

    public static AppConfig load() throws IOException {
        Properties properties = new Properties();

        try (InputStream inputStream = Files.newInputStream(CONFIG_PATH)) {
            properties.load(inputStream);
        }

        String watchDirectoryValue = properties.getProperty("watch.directory");

        if (watchDirectoryValue == null || watchDirectoryValue.isBlank()) {
            throw new IllegalStateException("watch.directory 설정이 없습니다.");
        }

        Path watchDirectory = Path.of(watchDirectoryValue);

        return new AppConfig(watchDirectory);
    }

    public Path getWatchDirectory() {
        return watchDirectory;
    }
}
