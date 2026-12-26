package downloadrouter.ui;

import com.formdev.flatlaf.FlatClientProperties;
import downloadrouter.config.RoutingRule;
import downloadrouter.history.RouteRecord;
import downloadrouter.processing.FileNames;

import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextField;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.event.KeyEvent;
import java.nio.file.Path;
import java.util.List;
import java.util.function.Consumer;

/** 최근에 정리한 파일을 찾아 열거나 되돌리는 화면. */
final class RecentPage extends JPanel {

    private static final String LIST = "list";
    private static final String GUIDE = "guide";
    private static final String NOT_FOUND = "not found";
    private static final int REFRESH_DELAY_MILLIS = 120;

    private final AppContext context;
    private final Consumer<RoutingRule> addRule;
    private final HistoryList list;
    private final JTextField search = new JTextField(22);
    private final CardLayout cards = new CardLayout();
    private final JPanel body = new JPanel(cards);
    /** 한꺼번에 많이 바뀌어도 목록은 한 번만 다시 그린다. */
    private final Timer refreshSoon = new Timer(REFRESH_DELAY_MILLIS, event -> refresh());

    RecentPage(AppContext context, Consumer<RoutingRule> addRule) {
        super(new BorderLayout(0, 14));
        this.context = context;
        this.addRule = addRule;
        this.list = new HistoryList(() -> context.engine().status().directory(), this::run);
        refreshSoon.setRepeats(false);

        search.putClientProperty(FlatClientProperties.PLACEHOLDER_TEXT, "파일 이름이나 사이트로 찾기");
        search.putClientProperty(FlatClientProperties.TEXT_FIELD_LEADING_ICON, Glyph.SEARCH.icon(14));
        search.putClientProperty(FlatClientProperties.TEXT_FIELD_SHOW_CLEAR_BUTTON, true);
        Parts.onTextChange(search, this::refresh);
        search.registerKeyboardAction(
                event -> list.focusFirst(), KeyStroke.getKeyStroke(KeyEvent.VK_DOWN, 0), JComponent.WHEN_FOCUSED
        );

        JPanel header = new JPanel(new BorderLayout());
        header.add(Parts.title("최근 정리"), BorderLayout.WEST);
        header.add(search, BorderLayout.EAST);

        JScrollPane scroll = new JScrollPane(list, JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED, JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        scroll.getVerticalScrollBar().setUnitIncrement(24);
        body.add(scroll, LIST);
        body.add(guide(), GUIDE);
        body.add(message("찾는 파일이 없습니다", "지우거나 옮긴 파일은 마지막으로 정리한 이름으로 찾아 주세요."), NOT_FOUND);

        Parts.padded(this, 20, 24, 12, 24);
        add(header, BorderLayout.NORTH);
        add(body, BorderLayout.CENTER);
        refresh();
    }

    void refreshSoon() {
        SwingUtilities.invokeLater(() -> {
            if (!refreshSoon.isRunning()) {
                refreshSoon.start();
            }
        });
    }

    /** 창을 다시 볼 때 부른다. 그사이 지우거나 옮긴 파일을 새로 확인한다. */
    void refreshLooks() {
        list.refreshLooks();
    }

    void focusSearch() {
        search.requestFocusInWindow();
        search.selectAll();
    }

    void dispose() {
        refreshSoon.stop();
        list.dispose();
    }

    private void refresh() {
        List<RouteRecord> records = context.engine().history();
        List<HistoryRow> rows = HistoryRow.rowsOf(records, search.getText());
        list.show(rows);
        cards.show(body, !rows.isEmpty() ? LIST : search.getText().isBlank() ? GUIDE : NOT_FOUND);
    }

    private void run(RowAction action, HistoryRow row) {
        switch (row) {
            case HistoryRow.CleanupRow cleanup -> undoCleanup(cleanup);
            case HistoryRow.FileRow(RouteRecord record) -> {
                switch (action) {
                    case OPEN -> withFile(record, context.fileActions()::open, "파일을 열지 못했습니다.");
                    case REVEAL -> withFile(record, context.fileActions()::reveal, "폴더를 열지 못했습니다.");
                    case UNDO -> undo(record);
                    case MAKE_RULE -> addRule.accept(ruleFor(record));
                }
            }
        }
    }

    private void withFile(RouteRecord record, FileOperation operation, String failureMessage) {
        Path file = record.currentPath();
        Background.run(
                () -> {
                    operation.run(file);
                    return file;
                },
                done -> { },
                failure -> {
                    refreshLooks();
                    Dialogs.error(this, failureMessage, failure);
                }
        );
    }

    private void undo(RouteRecord record) {
        Background.whenDone(
                context.engine().undo(record.id()),
                undone -> { },
                failure -> Dialogs.error(this, "되돌리지 못했습니다.", failure)
        );
    }

    private void undoCleanup(HistoryRow.CleanupRow cleanup) {
        String message = "한꺼번에 옮긴 파일 " + Texts.count(cleanup.restorable()) + "를 원래 자리로 되돌릴까요?";
        if (!Dialogs.confirm(this, message, "되돌리기")) {
            return;
        }
        ProgressDialog.run(
                SwingUtilities.getWindowAncestor(this),
                "원래 자리로 되돌리는 중입니다",
                progress -> context.engine().undoCleanup(cleanup.batch(), progress),
                result -> {
                    if (result.failed() > 0) {
                        Dialogs.inform(this, Texts.count(result.done()) + "를 되돌렸습니다.\n"
                                + Texts.count(result.failed()) + "는 파일이 없거나 사용 중이라 되돌리지 못했습니다.");
                    }
                }
        );
    }

    /** 확장자와 사이트를 미리 채워 두면 필요 없는 조건만 지우면 된다. */
    private static RoutingRule ruleFor(RouteRecord record) {
        String extension = FileNames.extensionOf(record.fileName());
        List<String> extensions = extension.isEmpty() ? List.of() : List.of(extension);
        List<String> sites = record.site() == null || record.site().isEmpty() ? List.of() : List.of(record.site());
        return new RoutingRule("", true, extensions, sites, List.of(), "", false);
    }

    private JComponent guide() {
        JPanel guide = message(
                "지금부터 받는 파일을 정리합니다",
                "브라우저로 파일을 받으면 종류에 맞는 폴더로 보내고 여기에 보여 줍니다.",
                "이미 있던 파일은 건드리지 않았습니다."
        );
        JButton cleanup = Parts.button("쌓여 있던 파일도 폴더로 옮기기…", () -> CleanupDialog.open(this, context));
        cleanup.setAlignmentX(Component.CENTER_ALIGNMENT);
        guide.add(Box.createVerticalStrut(18), guide.getComponentCount() - 1);
        guide.add(cleanup, guide.getComponentCount() - 1);
        return guide;
    }

    private static JPanel message(String title, String... lines) {
        JPanel panel = new JPanel();
        panel.setLayout(new BoxLayout(panel, BoxLayout.Y_AXIS));
        panel.add(Box.createVerticalGlue());

        JLabel heading = new JLabel(title);
        heading.putClientProperty(FlatClientProperties.STYLE, "font: bold +2");
        heading.setAlignmentX(Component.CENTER_ALIGNMENT);
        panel.add(heading);
        panel.add(Box.createRigidArea(new Dimension(0, 8)));
        for (String line : lines) {
            JLabel label = Parts.secondary(line);
            label.setAlignmentX(Component.CENTER_ALIGNMENT);
            panel.add(label);
            panel.add(Box.createRigidArea(new Dimension(0, 3)));
        }

        panel.add(Box.createVerticalGlue());
        return panel;
    }

    @FunctionalInterface
    private interface FileOperation {
        void run(Path file) throws Exception;
    }
}
