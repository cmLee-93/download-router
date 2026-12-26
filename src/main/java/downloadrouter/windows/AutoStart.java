package downloadrouter.windows;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Optional;

/** Windows에 로그인할 때 자동으로 시작하도록 등록한다. */
public final class AutoStart {

    private static final String RUN_KEY = "HKCU\\Software\\Microsoft\\Windows\\CurrentVersion\\Run";
    /** 작업 관리자의 "시작 앱"에서 끄면 이곳에 표시가 남는다. 첫 숫자가 홀수면 꺼진 상태다. */
    private static final String APPROVED_KEY =
            "HKCU\\Software\\Microsoft\\Windows\\CurrentVersion\\Explorer\\StartupApproved\\Run";
    private static final String NAME = "Download Router";

    private AutoStart() {
    }

    /** 설치된 실행 파일. 개발 중에 Gradle로 실행하면 비어 있다. */
    public static Optional<Path> installedProgram() {
        return Optional.ofNullable(System.getProperty("jpackage.app-path")).map(Path::of);
    }

    public static boolean isActive() throws IOException {
        return WindowsRegistry.read(RUN_KEY, NAME).isPresent() && !isTurnedOffInTaskManager();
    }

    /** 사용자가 설정 화면에서 켰을 때. 작업 관리자에서 꺼 둔 표시도 함께 지운다. */
    public static void enable() throws IOException {
        WindowsRegistry.delete(APPROVED_KEY, NAME);
        register();
    }

    public static void disable() throws IOException {
        WindowsRegistry.delete(RUN_KEY, NAME);
    }

    /** 프로그램이 켜질 때마다 등록된 경로가 맞는지 확인한다. 작업 관리자에서 꺼 두었다면 그 뜻을 따른다. */
    public static void refresh() throws IOException {
        if (!isTurnedOffInTaskManager()) {
            register();
        }
    }

    private static void register() throws IOException {
        Optional<Path> program = installedProgram();
        if (program.isEmpty()) {
            return;
        }

        String command = "\"" + program.get() + "\" --background";
        if (!WindowsRegistry.read(RUN_KEY, NAME).equals(Optional.of(command))) {
            WindowsRegistry.write(RUN_KEY, NAME, command);
        }
    }

    private static boolean isTurnedOffInTaskManager() throws IOException {
        return WindowsRegistry.read(APPROVED_KEY, NAME)
                .filter(value -> value.length() >= 2)
                .map(value -> Integer.parseInt(value.substring(0, 2), 16) % 2 == 1)
                .orElse(false);
    }
}
