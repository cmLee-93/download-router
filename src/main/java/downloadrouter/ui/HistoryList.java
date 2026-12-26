package downloadrouter.ui;

import com.formdev.flatlaf.FlatClientProperties;
import com.formdev.flatlaf.ui.FlatUIUtils;
import downloadrouter.history.RouteRecord;

import javax.swing.AbstractAction;
import javax.swing.AbstractListModel;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.Icon;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JMenuItem;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.KeyStroke;
import javax.swing.ListCellRenderer;
import javax.swing.ListSelectionModel;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.TransferHandler;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.Transferable;
import java.awt.datatransfer.UnsupportedFlavorException;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Supplier;

/** 정리한 파일 목록. 줄 위에 마우스를 올리면 바로 쓸 수 있는 단추가 나오고, 파일을 밖으로 끌어 놓을 수 있다. */
final class HistoryList extends JList<HistoryRow> {

    private static final int ROW_HEIGHT = 58;
    private static final int SIDE_PADDING = 14;
    private static final int ACTION_WIDTH = 36;

    private final Rows rows = new Rows();
    private final FileLooks looks = new FileLooks(this::repaint);
    private final BiConsumer<RowAction, HistoryRow> onAction;

    private int hoveredRow = -1;
    private RowAction hoveredAction;

    HistoryList(Supplier<Path> watchDirectory, BiConsumer<RowAction, HistoryRow> onAction) {
        this.onAction = onAction;
        setModel(rows);
        setCellRenderer(new RowView(watchDirectory));
        setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        setFixedCellHeight(ROW_HEIGHT);
        setFixedCellWidth(200);
        setDragEnabled(true);
        setTransferHandler(new FileDrag());
        getAccessibleContext().setAccessibleName("최근 정리한 파일");

        Mouse mouse = new Mouse();
        addMouseListener(mouse);
        addMouseMotionListener(mouse);
        bind(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0), () -> run(RowAction.OPEN, getSelectedValue()));
        bind(KeyStroke.getKeyStroke(KeyEvent.VK_CONTEXT_MENU, 0), this::showMenuOnSelection);
        bind(KeyStroke.getKeyStroke(KeyEvent.VK_F10, KeyEvent.SHIFT_DOWN_MASK), this::showMenuOnSelection);
    }

    /** 새 파일이 들어와 줄이 밀려도 고른 줄은 그대로 유지한다. */
    void show(List<HistoryRow> next) {
        HistoryRow selected = getSelectedValue();
        rows.replace(next);

        clearSelection();
        if (selected != null) {
            for (int i = 0; i < next.size(); i++) {
                if (next.get(i).id().equals(selected.id())) {
                    setSelectedIndex(i);
                    break;
                }
            }
        }
    }

    void focusFirst() {
        if (rows.getSize() > 0) {
            setSelectedIndex(0);
            requestFocusInWindow();
        }
    }

    void refreshLooks() {
        looks.refresh();
    }

    void dispose() {
        looks.close();
    }

    @Override
    public String getToolTipText(MouseEvent event) {
        int index = rowAt(event.getPoint());
        if (index < 0) {
            return null;
        }
        RowAction action = actionAt(index, event.getPoint());
        if (action != null) {
            return action.text();
        }
        return rows.getElementAt(index) instanceof HistoryRow.FileRow(RouteRecord record)
                ? record.currentPath().toString()
                : null;
    }

    private void run(RowAction action, HistoryRow row) {
        if (row != null && actionsOn(row).contains(action)) {
            onAction.accept(action, row);
        }
    }

    private void bind(KeyStroke key, Runnable action) {
        getInputMap().put(key, key.toString());
        getActionMap().put(key.toString(), new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent event) {
                action.run();
            }
        });
    }

    private void showMenuOnSelection() {
        int index = getSelectedIndex();
        if (index >= 0) {
            Rectangle bounds = getCellBounds(index, index);
            showMenu(rows.getElementAt(index), bounds.x + SIDE_PADDING, bounds.y + bounds.height / 2);
        }
    }

    private void showMenu(HistoryRow row, int x, int y) {
        JPopupMenu menu = new JPopupMenu();
        for (RowAction action : actionsOn(row)) {
            JMenuItem item = new JMenuItem(action.text(), action.glyph().icon(15));
            item.addActionListener(event -> run(action, row));
            menu.add(item);
        }
        if (menu.getComponentCount() > 0) {
            menu.show(this, x, y);
        }
    }

    /** 이미 없어진 파일에는 할 수 있는 일이 없다. */
    private List<RowAction> actionsOn(HistoryRow row) {
        if (row instanceof HistoryRow.FileRow(RouteRecord record) && looks.of(record.currentPath()).missing()) {
            return List.of();
        }
        return RowAction.availableOn(row);
    }

    private int rowAt(Point point) {
        int index = locationToIndex(point);
        return index >= 0 && getCellBounds(index, index).contains(point) ? index : -1;
    }

    /** 단추는 오른쪽 끝에서부터 같은 너비로 놓인다. */
    private RowAction actionAt(int index, Point point) {
        List<RowAction> actions = actionsOn(rows.getElementAt(index));
        int fromRight = getWidth() - SIDE_PADDING - point.x;
        int position = actions.size() - 1 - Math.floorDiv(fromRight, ACTION_WIDTH);
        return fromRight >= 0 && position >= 0 && position < actions.size() ? actions.get(position) : null;
    }

    private static final class Rows extends AbstractListModel<HistoryRow> {

        private List<HistoryRow> rows = List.of();

        void replace(List<HistoryRow> next) {
            int previousSize = rows.size();
            rows = List.of();
            if (previousSize > 0) {
                fireIntervalRemoved(this, 0, previousSize - 1);
            }
            rows = next;
            if (!next.isEmpty()) {
                fireIntervalAdded(this, 0, next.size() - 1);
            }
        }

        @Override
        public int getSize() {
            return rows.size();
        }

        @Override
        public HistoryRow getElementAt(int index) {
            return rows.get(index);
        }
    }

    private final class Mouse extends MouseAdapter {

        @Override
        public void mouseMoved(MouseEvent event) {
            int row = rowAt(event.getPoint());
            hover(row, row < 0 ? null : actionAt(row, event.getPoint()));
        }

        @Override
        public void mouseExited(MouseEvent event) {
            hover(-1, null);
        }

        @Override
        public void mousePressed(MouseEvent event) {
            showMenuIfRequested(event);
        }

        @Override
        public void mouseReleased(MouseEvent event) {
            showMenuIfRequested(event);
        }

        @Override
        public void mouseClicked(MouseEvent event) {
            int row = rowAt(event.getPoint());
            if (row < 0 || !SwingUtilities.isLeftMouseButton(event)) {
                return;
            }
            RowAction action = actionAt(row, event.getPoint());
            if (action != null) {
                if (event.getClickCount() == 1) {
                    run(action, rows.getElementAt(row));
                }
            } else if (event.getClickCount() == 2) {
                run(RowAction.OPEN, rows.getElementAt(row));
            }
        }

        private void showMenuIfRequested(MouseEvent event) {
            int row = rowAt(event.getPoint());
            if (event.isPopupTrigger() && row >= 0) {
                setSelectedIndex(row);
                showMenu(rows.getElementAt(row), event.getX(), event.getY());
            }
        }

        private void hover(int row, RowAction action) {
            if (row != hoveredRow || action != hoveredAction) {
                hoveredRow = row;
                hoveredAction = action;
                repaint();
            }
        }
    }

    /** 탐색기나 다른 프로그램으로 끌어 놓으면 복사한다. */
    private static final class FileDrag extends TransferHandler {

        @Override
        public int getSourceActions(JComponent component) {
            return COPY;
        }

        @Override
        protected Transferable createTransferable(JComponent component) {
            if (((HistoryList) component).getSelectedValue() instanceof HistoryRow.FileRow(RouteRecord record)
                    && Files.exists(record.currentPath())) {
                return new FileTransferable(record.currentPath());
            }
            return null;
        }
    }

    private record FileTransferable(Path file) implements Transferable {

        @Override
        public DataFlavor[] getTransferDataFlavors() {
            return new DataFlavor[]{DataFlavor.javaFileListFlavor};
        }

        @Override
        public boolean isDataFlavorSupported(DataFlavor flavor) {
            return DataFlavor.javaFileListFlavor.equals(flavor);
        }

        @Override
        public Object getTransferData(DataFlavor flavor) throws UnsupportedFlavorException {
            if (!isDataFlavorSupported(flavor)) {
                throw new UnsupportedFlavorException(flavor);
            }
            return List.of(file.toFile());
        }
    }

    /** 한 줄의 모양. 목록이 줄마다 돌려 쓴다. */
    private final class RowView extends JPanel implements ListCellRenderer<HistoryRow> {

        private final Supplier<Path> watchDirectory;
        private final JLabel icon = new JLabel("", SwingConstants.CENTER);
        private final JLabel title = new JLabel();
        private final JLabel detail = new JLabel();
        private final JLabel time = Parts.secondary("");
        private final JPanel actions = Parts.transparent(new JPanel());
        private final JPanel right = Parts.transparent(new JPanel(new BorderLayout()));
        private Color fill;

        RowView(Supplier<Path> watchDirectory) {
            super(new BorderLayout(12, 0));
            this.watchDirectory = watchDirectory;
            setOpaque(false);
            Parts.padded(this, 0, SIDE_PADDING, 0, SIDE_PADDING);
            icon.setPreferredSize(new Dimension(34, ROW_HEIGHT));
            detail.putClientProperty(FlatClientProperties.STYLE, "font: -1");

            JPanel texts = Parts.transparent(new JPanel());
            texts.setLayout(new BoxLayout(texts, BoxLayout.Y_AXIS));
            texts.add(Box.createVerticalGlue());
            texts.add(title);
            texts.add(Box.createVerticalStrut(3));
            texts.add(detail);
            texts.add(Box.createVerticalGlue());

            actions.setLayout(new BoxLayout(actions, BoxLayout.X_AXIS));
            add(icon, BorderLayout.WEST);
            add(texts, BorderLayout.CENTER);
            add(right, BorderLayout.EAST);
        }

        @Override
        public Component getListCellRendererComponent(
                JList<? extends HistoryRow> list, HistoryRow row, int index, boolean selected, boolean focused) {
            boolean hovered = index == hoveredRow;
            fill = selected ? Theme.rowSelection() : hovered ? Theme.rowHover() : null;
            detail.setForeground(Theme.secondaryText());
            title.setForeground(list.getForeground());

            switch (row) {
                case HistoryRow.FileRow(RouteRecord record) -> describe(record);
                case HistoryRow.CleanupRow cleanup -> describe(cleanup);
            }
            showRight(row, hovered || selected);
            getAccessibleContext().setAccessibleName(title.getText() + ", " + detail.getText());
            return this;
        }

        private void describe(RouteRecord record) {
            FileLooks.Look look = looks.of(record.currentPath());
            icon.setIcon(look.icon());
            title.setText(record.fileName());

            String site = record.site() == null || record.site().isEmpty() ? "" : "  ·  " + record.site();
            String place = Texts.folder(record.currentPath().getParent(), watchDirectory.get());
            switch (record.state()) {
                case KEEPING_ORIGINAL, COMPLETED -> detail.setText(place + site);
                case LEFT_ALONE -> detail.setText("그대로 둠  ·  " + record.leaveReason().description() + site);
                case UNDONE -> detail.setText("되돌림  ·  " + place + site);
                case ORIGINAL_LEFT -> detail.setText("정리된 파일이 없어져 원래 파일을 남겨 둠" + site);
                case FAILED -> {
                    detail.setText("정리하지 못함  ·  " + record.note());
                    detail.setForeground(Theme.bad());
                }
            }

            if (look.missing()) {
                icon.setIcon(Glyph.DELETE.icon(18));
                icon.setForeground(Theme.secondaryText());
                title.setForeground(Theme.secondaryText());
                detail.setText("지웠거나 다른 곳으로 옮김" + site);
            }
        }

        private void describe(HistoryRow.CleanupRow cleanup) {
            icon.setIcon(Glyph.TIDY.icon(20));
            icon.setForeground(Theme.secondaryText());
            title.setText("쌓여 있던 파일 " + Texts.count(cleanup.total()) + " 정리");
            detail.setText(cleanup.restorable() == 0
                    ? "모두 되돌림"
                    : "파일 이름으로 찾으면 하나씩 볼 수 있습니다");
        }

        private void showRight(HistoryRow row, boolean withActions) {
            right.removeAll();
            List<RowAction> available = actionsOn(row);
            if (!withActions || available.isEmpty()) {
                time.setText(Texts.time(row.time(), ZonedDateTime.now()));
                right.add(time);
                return;
            }

            actions.removeAll();
            for (RowAction action : available) {
                actions.add(new ActionView(action, action == hoveredAction && hoveredRow >= 0
                        && rows.getElementAt(hoveredRow) == row));
            }
            right.add(actions);
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            if (fill != null) {
                Graphics2D g = (Graphics2D) graphics.create();
                FlatUIUtils.setRenderingHints(g);
                g.setColor(fill);
                g.fillRoundRect(0, 1, getWidth(), getHeight() - 2, 10, 10);
                g.dispose();
            }
        }
    }

    private static final class ActionView extends JLabel {

        private final boolean hovered;

        ActionView(RowAction action, boolean hovered) {
            super(action.glyph().icon(16), SwingConstants.CENTER);
            this.hovered = hovered;
            Dimension size = new Dimension(ACTION_WIDTH, ROW_HEIGHT);
            setPreferredSize(size);
            setMinimumSize(size);
            setMaximumSize(size);
            setForeground(hovered ? Theme.accent() : Theme.secondaryText());
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            if (hovered) {
                Graphics2D g = (Graphics2D) graphics.create();
                FlatUIUtils.setRenderingHints(g);
                g.setColor(Theme.cardBorder());
                g.fillRoundRect(2, (getHeight() - ACTION_WIDTH) / 2 + 2, ACTION_WIDTH - 4, ACTION_WIDTH - 4, 8, 8);
                g.dispose();
            }
            super.paintComponent(graphics);
        }
    }
}
