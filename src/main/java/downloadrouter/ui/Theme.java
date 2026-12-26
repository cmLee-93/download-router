package downloadrouter.ui;

import com.formdev.flatlaf.FlatDarkLaf;
import com.formdev.flatlaf.FlatLaf;
import com.formdev.flatlaf.FlatLightLaf;
import downloadrouter.windows.WindowsTheme;

import javax.swing.UIManager;
import java.awt.Color;

/** Windows의 앱 모드(밝게/어둡게)를 따라 화면 색을 정한다. */
final class Theme {

    private static Boolean dark;

    private Theme() {
    }

    /** 창이나 메뉴를 만들기 전에 부른다. */
    static void setUp() {
        if (dark == null) {
            apply(WindowsTheme.isDark());
        } else {
            refreshLater();
        }
    }

    /** 창을 다시 볼 때마다 화면을 기다리게 하지 않고 뒤에서 확인한다. */
    static void refreshLater() {
        Background.run(WindowsTheme::isDark, Theme::apply, failure -> { });
    }

    static void apply(boolean useDark) {
        if (dark != null && dark == useDark) {
            return;
        }
        if (dark == null) {
            FlatLaf.registerCustomDefaultsSource("downloadrouter.ui.theme");
        }

        dark = useDark;
        if (useDark) {
            FlatDarkLaf.setup();
        } else {
            FlatLightLaf.setup();
        }
        FlatLaf.updateUI();
    }

    static Color sideBackground() {
        return UIManager.getColor("Router.sideBackground");
    }

    static Color cardBackground() {
        return UIManager.getColor("Router.cardBackground");
    }

    static Color cardBorder() {
        return UIManager.getColor("Router.cardBorder");
    }

    static Color rowHover() {
        return UIManager.getColor("Router.rowHover");
    }

    static Color rowSelection() {
        return UIManager.getColor("Router.rowSelection");
    }

    static Color secondaryText() {
        return UIManager.getColor("Router.secondaryText");
    }

    static Color accent() {
        return UIManager.getColor("Component.accentColor");
    }

    static Color good() {
        return UIManager.getColor("Router.good");
    }

    static Color warning() {
        return UIManager.getColor("Router.warning");
    }

    static Color bad() {
        return UIManager.getColor("Router.bad");
    }
}
