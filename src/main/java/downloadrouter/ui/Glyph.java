package downloadrouter.ui;

import javax.swing.Icon;
import javax.swing.UIManager;
import java.awt.Component;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.font.GlyphVector;
import java.awt.geom.Rectangle2D;

/** Windows에 들어 있는 아이콘 글꼴에서 쓰는 그림. */
enum Glyph {
    HISTORY(0xE81C),
    RULES(0xE71C),
    SETTINGS(0xE713),
    SEARCH(0xE721),
    OPEN(0xE8A7),
    FOLDER(0xE838),
    UNDO(0xE7A7),
    ADD(0xE710),
    EDIT(0xE70F),
    DELETE(0xE74D),
    UP(0xE70E),
    DOWN(0xE70D),
    PAUSE(0xE769),
    PLAY(0xE768),
    CLOSE(0xE8BB),
    TIDY(0xEA99);

    private static final String WINDOWS_11_FONT = "Segoe Fluent Icons";
    private static final String WINDOWS_10_FONT = "Segoe MDL2 Assets";

    private final String text;

    Glyph(int codePoint) {
        this.text = Character.toString(codePoint);
    }

    Icon icon(int size) {
        return new GlyphIcon(text, size);
    }

    private static Font fontOf(int size) {
        Font font = new Font(WINDOWS_11_FONT, Font.PLAIN, size);
        return font.getFamily().equals(WINDOWS_11_FONT) ? font : new Font(WINDOWS_10_FONT, Font.PLAIN, size);
    }

    /** 놓인 자리의 글자색을 그대로 따라 그린다. */
    private record GlyphIcon(String text, int size) implements Icon {

        @Override
        public void paintIcon(Component component, Graphics graphics, int x, int y) {
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setColor(component.isEnabled()
                    ? component.getForeground()
                    : UIManager.getColor("Label.disabledForeground"));

            GlyphVector glyph = fontOf(size).createGlyphVector(g.getFontRenderContext(), text);
            Rectangle2D bounds = glyph.getVisualBounds();
            g.translate(
                    x + (size - bounds.getWidth()) / 2 - bounds.getX(),
                    y + (size - bounds.getHeight()) / 2 - bounds.getY()
            );
            g.fill(glyph.getOutline());
            g.dispose();
        }

        @Override
        public int getIconWidth() {
            return size;
        }

        @Override
        public int getIconHeight() {
            return size;
        }
    }
}
