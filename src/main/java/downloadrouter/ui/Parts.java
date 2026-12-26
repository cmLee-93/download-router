package downloadrouter.ui;

import com.formdev.flatlaf.FlatClientProperties;
import com.formdev.flatlaf.ui.FlatUIUtils;

import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.border.EmptyBorder;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.text.JTextComponent;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;

/** 여러 화면에서 되풀이해 쓰는 작은 부품. */
final class Parts {

    private Parts() {
    }

    static JLabel title(String text) {
        JLabel label = new JLabel(text);
        label.putClientProperty(FlatClientProperties.STYLE, "font: bold +7");
        return label;
    }

    static JLabel strong(String text) {
        JLabel label = new JLabel(text);
        label.putClientProperty(FlatClientProperties.STYLE, "font: semibold");
        return label;
    }

    /** 덜 중요한 설명. 밝은 테마와 어두운 테마를 오가도 맞는 색으로 보인다. */
    static JLabel secondary(String text) {
        JLabel label = new JLabel(text) {
            @Override
            public Color getForeground() {
                return Theme.secondaryText();
            }
        };
        label.putClientProperty(FlatClientProperties.STYLE, "font: -1");
        return label;
    }

    static JButton button(String text, Runnable action) {
        JButton button = new JButton(text);
        button.addActionListener(event -> action.run());
        return button;
    }

    static JButton iconButton(Glyph glyph, String tooltip, Runnable action) {
        JButton button = new JButton(glyph.icon(15));
        button.putClientProperty(FlatClientProperties.BUTTON_TYPE, FlatClientProperties.BUTTON_TYPE_TOOLBAR_BUTTON);
        button.putClientProperty(FlatClientProperties.STYLE, "margin: 6,6,6,6");
        button.setToolTipText(tooltip);
        button.getAccessibleContext().setAccessibleName(tooltip);
        button.addActionListener(event -> action.run());
        return button;
    }

    static void onTextChange(JTextComponent field, Runnable action) {
        field.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent event) {
                action.run();
            }

            @Override
            public void removeUpdate(DocumentEvent event) {
                action.run();
            }

            @Override
            public void changedUpdate(DocumentEvent event) {
                action.run();
            }
        });
    }

    static <T extends JComponent> T transparent(T component) {
        component.setOpaque(false);
        return component;
    }

    static <T extends JComponent> T padded(T component, int top, int left, int bottom, int right) {
        component.setBorder(new EmptyBorder(top, left, bottom, right));
        return component;
    }

    static JPanel column(Component... children) {
        JPanel column = transparent(new JPanel());
        column.setLayout(new BoxLayout(column, BoxLayout.Y_AXIS));
        for (Component child : children) {
            if (child instanceof JComponent component) {
                component.setAlignmentX(Component.LEFT_ALIGNMENT);
            }
            column.add(child);
        }
        return column;
    }

    static JPanel row(Component... children) {
        JPanel row = transparent(new JPanel());
        row.setLayout(new BoxLayout(row, BoxLayout.X_AXIS));
        for (Component child : children) {
            row.add(child);
        }
        return row;
    }

    static JComponent gap(int size) {
        JComponent gap = (JComponent) Box.createRigidArea(new Dimension(size, size));
        gap.setAlignmentX(Component.LEFT_ALIGNMENT);
        return gap;
    }

    /** 왼쪽에 제목과 설명, 오른쪽에 조작할 것을 두는 상자. */
    static JPanel card(String title, JComponent control, String... description) {
        JPanel texts = column(new JLabel(title));
        for (String line : description) {
            texts.add(gap(3));
            texts.add(secondary(line));
        }

        JPanel card = new Card();
        card.add(texts, BorderLayout.CENTER);
        if (control != null) {
            JPanel holder = transparent(new JPanel());
            holder.setLayout(new BoxLayout(holder, BoxLayout.Y_AXIS));
            holder.add(Box.createVerticalGlue());
            holder.add(control);
            holder.add(Box.createVerticalGlue());
            card.add(holder, BorderLayout.EAST);
        }
        return card;
    }

    /** 모서리가 둥근 상자. */
    static class Card extends JPanel {

        Card() {
            super(new BorderLayout(16, 0));
            setOpaque(false);
            padded(this, 13, 16, 13, 14);
            setAlignmentX(Component.LEFT_ALIGNMENT);
        }

        /** 세로로 쌓을 때 가로로는 넓어지되 위아래로는 늘어나지 않는다. */
        @Override
        public Dimension getMaximumSize() {
            return new Dimension(Integer.MAX_VALUE, getPreferredSize().height);
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            FlatUIUtils.setRenderingHints(g);
            g.setColor(Theme.cardBorder());
            g.fillRoundRect(0, 0, getWidth(), getHeight(), 12, 12);
            g.setColor(Theme.cardBackground());
            g.fillRoundRect(1, 1, getWidth() - 2, getHeight() - 2, 10, 10);
            g.dispose();
        }
    }
}
