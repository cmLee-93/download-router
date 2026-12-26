package downloadrouter.ui;

import com.formdev.flatlaf.FlatClientProperties;
import downloadrouter.engine.EngineListener;
import downloadrouter.engine.EngineStatus;

import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.ButtonGroup;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.JPanel;
import javax.swing.JToggleButton;
import javax.swing.KeyStroke;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Insets;
import java.awt.event.KeyEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;

/** 최근 정리, 규칙, 설정 화면을 담는 창. 닫아도 프로그램은 트레이에서 계속 실행된다. */
final class MainWindow extends JFrame {

    private enum Page {
        RECENT("최근 정리", Glyph.HISTORY),
        RULES("규칙", Glyph.RULES),
        SETTINGS("설정", Glyph.SETTINGS);

        private final String text;
        private final Glyph glyph;

        Page(String text, Glyph glyph) {
            this.text = text;
            this.glyph = glyph;
        }
    }

    private static final int SIDE_WIDTH = 196;
    private static final int CLOCK_MILLIS = 30_000;

    private final AppContext context;
    private final CardLayout cards = new CardLayout();
    private final JPanel content = new JPanel(cards);
    private final JToggleButton[] navigation = new JToggleButton[Page.values().length];
    private final RecentPage recentPage;
    private final RulesPage rulesPage;
    private final SettingsPage settingsPage;
    private final StatusView statusView;
    /** "3분 전" 같은 표시가 창을 열어 둔 동안에도 맞게 바뀌도록 한다. */
    private final Timer clock = new Timer(CLOCK_MILLIS, event -> repaint());
    private final EngineListener engineListener = new EngineListener() {
        @Override
        public void statusChanged(EngineStatus status) {
            SwingUtilities.invokeLater(() -> statusView.show(status));
        }

        @Override
        public void historyChanged() {
            recentPage.refreshSoon();
        }
    };

    MainWindow(AppContext context) {
        super("Download Router");
        this.context = context;
        this.rulesPage = new RulesPage(context);
        this.recentPage = new RecentPage(context, draft -> {
            show(Page.RULES);
            rulesPage.add(draft);
        });
        this.settingsPage = new SettingsPage(context);
        this.statusView = new StatusView(context.engine());

        content.setFocusable(true);
        content.add(recentPage, Page.RECENT.name());
        content.add(rulesPage, Page.RULES.name());
        content.add(settingsPage, Page.SETTINGS.name());
        add(side(), BorderLayout.WEST);
        add(content, BorderLayout.CENTER);

        setIconImages(AppIcon.windowIcons());
        setMinimumSize(new Dimension(820, 520));
        setSize(960, 660);
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        getRootPane().registerKeyboardAction(
                event -> show(Page.RECENT),
                KeyStroke.getKeyStroke(KeyEvent.VK_F, KeyEvent.CTRL_DOWN_MASK),
                JComponent.WHEN_IN_FOCUSED_WINDOW
        );
        addWindowListener(new WindowAdapter() {
            @Override
            public void windowOpened(WindowEvent event) {
                recentPage.focusSearch();
            }

            @Override
            public void windowActivated(WindowEvent event) {
                recentPage.refreshLooks();
                Theme.refreshLater();
            }

            @Override
            public void windowClosed(WindowEvent event) {
                close();
            }
        });

        show(Page.RECENT);
        context.engine().addListener(engineListener);
        statusView.show(context.engine().status());
        clock.start();
    }

    private void show(Page page) {
        if (page == Page.SETTINGS) {
            settingsPage.refresh();
        }
        cards.show(content, page.name());
        navigation[page.ordinal()].setSelected(true);

        if (page == Page.RECENT) {
            recentPage.focusSearch();
        } else {
            content.requestFocusInWindow();
        }
    }

    private JPanel side() {
        JPanel side = new JPanel() {
            @Override
            public Color getBackground() {
                Color color = Theme.sideBackground();
                return color == null ? super.getBackground() : color;
            }
        };
        side.setLayout(new BoxLayout(side, BoxLayout.Y_AXIS));
        side.setPreferredSize(new Dimension(SIDE_WIDTH, 0));
        Parts.padded(side, 14, 10, 12, 10);

        ButtonGroup group = new ButtonGroup();
        for (Page page : Page.values()) {
            JToggleButton button = navigationButton(page);
            navigation[page.ordinal()] = button;
            group.add(button);
            side.add(button);
            side.add(Box.createVerticalStrut(4));
        }
        side.add(Box.createVerticalGlue());
        side.add(statusView);
        return side;
    }

    private JToggleButton navigationButton(Page page) {
        JToggleButton button = new JToggleButton(page.text, page.glyph.icon(16));
        button.putClientProperty(FlatClientProperties.BUTTON_TYPE, FlatClientProperties.BUTTON_TYPE_TOOLBAR_BUTTON);
        button.setMargin(new Insets(9, 12, 9, 12));
        button.setIconTextGap(12);
        button.setHorizontalAlignment(SwingConstants.LEADING);
        button.setRequestFocusEnabled(false);
        button.setAlignmentX(LEFT_ALIGNMENT);
        button.setMaximumSize(new Dimension(Integer.MAX_VALUE, button.getPreferredSize().height));
        button.addActionListener(event -> show(page));
        return button;
    }

    private void close() {
        clock.stop();
        context.engine().removeListener(engineListener);
        recentPage.dispose();
    }
}
