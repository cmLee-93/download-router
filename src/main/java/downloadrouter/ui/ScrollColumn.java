package downloadrouter.ui;

import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.Scrollable;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.Rectangle;

/** 세로로 쌓은 내용을 창 너비에 맞춰 보여 주고, 넘치면 위아래로만 넘긴다. */
final class ScrollColumn extends JScrollPane {

    private static final int STEP = 24;

    ScrollColumn(JPanel column) {
        super(VERTICAL_SCROLLBAR_AS_NEEDED, HORIZONTAL_SCROLLBAR_NEVER);
        FittedPanel fitted = new FittedPanel();
        fitted.add(column, BorderLayout.NORTH);
        setViewportView(fitted);
    }

    private static final class FittedPanel extends JPanel implements Scrollable {

        FittedPanel() {
            super(new BorderLayout());
        }

        @Override
        public boolean getScrollableTracksViewportWidth() {
            return true;
        }

        @Override
        public boolean getScrollableTracksViewportHeight() {
            return false;
        }

        @Override
        public Dimension getPreferredScrollableViewportSize() {
            return getPreferredSize();
        }

        @Override
        public int getScrollableUnitIncrement(Rectangle visible, int orientation, int direction) {
            return STEP;
        }

        @Override
        public int getScrollableBlockIncrement(Rectangle visible, int orientation, int direction) {
            return visible.height - STEP;
        }
    }
}
