package downloadrouter.windows;

import java.io.IOException;

/** Windows 개인 설정의 앱 모드를 읽는다. */
public final class WindowsTheme {

    private static final String PERSONALIZE_KEY =
            "HKCU\\Software\\Microsoft\\Windows\\CurrentVersion\\Themes\\Personalize";

    private WindowsTheme() {
    }

    public static boolean isDark() {
        try {
            return WindowsRegistry.read(PERSONALIZE_KEY, "AppsUseLightTheme").filter("0x0"::equals).isPresent();
        } catch (IOException e) {
            return false;
        }
    }
}
