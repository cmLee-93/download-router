package downloadrouter.config;

import java.nio.file.Path;

/** 설정과 기록을 두는 위치. 프로그램 폴더와 분리해 두어 다시 설치해도 남는다. */
public record AppPaths(Path home) {

    /** 개발하거나 시험할 때 실제 설정을 건드리지 않도록 위치를 바꾸는 속성. */
    private static final String HOME_PROPERTY = "downloadrouter.home";

    public static AppPaths resolve() {
        String override = System.getProperty(HOME_PROPERTY);
        if (override != null) {
            return new AppPaths(Path.of(override).toAbsolutePath());
        }

        String localAppData = System.getenv("LOCALAPPDATA");
        Path base = localAppData == null
                ? Path.of(System.getProperty("user.home"), "AppData", "Local")
                : Path.of(localAppData);
        return new AppPaths(base.resolve("DownloadRouter"));
    }

    public Path settingsFile() {
        return home.resolve("settings.json");
    }

    public Path historyFile() {
        return home.resolve("history.jsonl");
    }

    public Path logDirectory() {
        return home.resolve("logs");
    }
}
