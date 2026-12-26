package downloadrouter.ui;

import downloadrouter.engine.EngineStatus;

import javax.swing.JDialog;
import javax.swing.JPopupMenu;
import javax.swing.SwingUtilities;
import javax.swing.event.PopupMenuEvent;
import javax.swing.event.PopupMenuListener;
import java.awt.AWTException;
import java.awt.Dimension;
import java.awt.MouseInfo;
import java.awt.Point;
import java.awt.SystemTray;
import java.awt.TrayIcon;
import java.awt.Window;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;

/** 작업 표시줄 오른쪽의 아이콘. 왼쪽 단추로 창을 열고 오른쪽 단추로 메뉴를 연다. */
final class Tray {

    private static final Logger LOG = Logger.getLogger(Tray.class.getName());

    private final TrayIcon icon = new TrayIcon(AppIcon.trayIcon(AppIcon.Look.ACTIVE), "Download Router");
    private final Supplier<JPopupMenu> menu;

    Tray(Runnable openWindow, Supplier<JPopupMenu> menu) {
        this.menu = menu;
        icon.setImageAutoSize(true);
        icon.addActionListener(event -> openWindow.run());
        icon.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent event) {
                if (SwingUtilities.isLeftMouseButton(event)) {
                    openWindow.run();
                }
            }

            @Override
            public void mouseReleased(MouseEvent event) {
                if (SwingUtilities.isRightMouseButton(event)) {
                    showMenu();
                }
            }
        });
    }

    /** 로그인 직후처럼 작업 표시줄이 아직 없으면, 나중에 준비되었을 때 Java가 아이콘을 다시 등록한다. */
    void install() {
        try {
            SystemTray.getSystemTray().add(icon);
        } catch (AWTException e) {
            LOG.log(Level.WARNING, "작업 표시줄에 아이콘을 등록하지 못했습니다.", e);
        }
    }

    void remove() {
        SystemTray.getSystemTray().remove(icon);
    }

    void show(EngineStatus status) {
        icon.setImage(AppIcon.trayIcon(switch (status.state()) {
            case WATCHING -> AppIcon.Look.ACTIVE;
            case PAUSED -> AppIcon.Look.PAUSED;
            case FOLDER_MISSING -> AppIcon.Look.PROBLEM;
        }));
        icon.setToolTip("Download Router - " + StatusView.describe(status.state()));
    }

    void inform(String title, String text) {
        icon.displayMessage(title, text, TrayIcon.MessageType.NONE);
    }

    void warn(String title, String text) {
        icon.displayMessage(title, text, TrayIcon.MessageType.WARNING);
    }

    /** 다른 곳을 누르면 메뉴가 닫히도록, 보이지 않는 작은 창을 앞에 띄우고 그 위에 메뉴를 연다. */
    private void showMenu() {
        Point pointer = MouseInfo.getPointerInfo().getLocation();
        JPopupMenu popup = menu.get();
        Dimension size = popup.getPreferredSize();

        JDialog host = new JDialog();
        host.setUndecorated(true);
        host.setType(Window.Type.UTILITY);
        host.setAlwaysOnTop(true);
        host.setBounds(pointer.x, pointer.y, 1, 1);
        popup.addPopupMenuListener(new PopupMenuListener() {
            @Override
            public void popupMenuWillBecomeVisible(PopupMenuEvent event) {
            }

            @Override
            public void popupMenuWillBecomeInvisible(PopupMenuEvent event) {
                SwingUtilities.invokeLater(host::dispose);
            }

            @Override
            public void popupMenuCanceled(PopupMenuEvent event) {
            }
        });
        host.setVisible(true);
        host.toFront();
        popup.show(host.getContentPane(), -size.width / 2, -size.height);
    }
}
