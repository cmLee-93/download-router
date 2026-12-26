package downloadrouter.ui;

import com.formdev.flatlaf.ui.FlatUIUtils;
import downloadrouter.engine.EngineStatus;
import downloadrouter.engine.RouterEngine;

import javax.swing.Icon;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;

/** 지금 폴더를 지켜보고 있는지 보여 주고, 잠시 멈추거나 다시 시작하게 한다. */
final class StatusView extends JPanel {

    private static final int HEIGHT = 44;

    private final RouterEngine engine;
    private final JLabel text = new JLabel();
    private final JButton toggle = Parts.iconButton(Glyph.PAUSE, "", this::toggle);

    private EngineStatus status;

    StatusView(RouterEngine engine) {
        super(new BorderLayout(4, 0));
        this.engine = engine;
        setOpaque(false);
        setAlignmentX(LEFT_ALIGNMENT);
        setMaximumSize(new Dimension(Integer.MAX_VALUE, HEIGHT));
        Parts.padded(this, 0, 12, 0, 0);
        text.setIcon(new Dot());
        text.setIconTextGap(10);
        add(text, BorderLayout.CENTER);
        add(toggle, BorderLayout.EAST);
    }

    void show(EngineStatus next) {
        status = next;
        boolean paused = next.state() == EngineStatus.State.PAUSED;
        text.setText(describe(next.state()));
        text.setToolTipText(next.directory().toString());
        toggle.setVisible(next.state() != EngineStatus.State.FOLDER_MISSING);
        toggle.setIcon((paused ? Glyph.PLAY : Glyph.PAUSE).icon(15));
        toggle.setToolTipText(paused ? "다시 시작" : "잠시 멈추기 (멈춘 동안 받은 파일은 그대로 둡니다)");
        toggle.getAccessibleContext().setAccessibleName(paused ? "다시 시작" : "잠시 멈추기");
        repaint();
    }

    static String describe(EngineStatus.State state) {
        return switch (state) {
            case WATCHING -> "지켜보는 중";
            case PAUSED -> "멈춰 있음";
            case FOLDER_MISSING -> "폴더를 찾는 중";
        };
    }

    private void toggle() {
        engine.setPaused(status.state() == EngineStatus.State.WATCHING);
    }

    private final class Dot implements Icon {

        private static final int SIZE = 9;

        @Override
        public void paintIcon(Component component, Graphics graphics, int x, int y) {
            Graphics2D g = (Graphics2D) graphics.create();
            FlatUIUtils.setRenderingHints(g);
            g.setColor(color());
            g.fillOval(x, y, SIZE, SIZE);
            g.dispose();
        }

        private Color color() {
            return switch (status.state()) {
                case WATCHING -> Theme.good();
                case PAUSED -> Theme.secondaryText();
                case FOLDER_MISSING -> Theme.warning();
            };
        }

        @Override
        public int getIconWidth() {
            return SIZE;
        }

        @Override
        public int getIconHeight() {
            return SIZE;
        }
    }
}
