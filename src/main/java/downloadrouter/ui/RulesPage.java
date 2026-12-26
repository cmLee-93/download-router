package downloadrouter.ui;

import downloadrouter.config.RoutingRule;

import javax.swing.JCheckBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import java.awt.BorderLayout;
import java.awt.Cursor;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Consumer;
import java.util.stream.Stream;

/** 규칙을 보고 순서를 바꾸고 고치는 화면. */
final class RulesPage extends JPanel {

    private static final int EXTENSIONS_SHOWN = 6;

    private final AppContext context;
    private final JPanel rows = Parts.column();

    RulesPage(AppContext context) {
        super(new BorderLayout(0, 14));
        this.context = context;

        JPanel header = new JPanel(new BorderLayout());
        header.add(
                Parts.column(
                        Parts.title("규칙"),
                        Parts.gap(4),
                        Parts.secondary("위에서부터 살펴보고 처음 맞는 규칙으로 정리합니다. 맞는 규칙이 없으면 그대로 둡니다.")
                ),
                BorderLayout.WEST
        );
        JPanel add = Parts.transparent(new JPanel());
        add.add(Parts.button("규칙 추가", () -> add(new RoutingRule("", true, List.of(), List.of(), List.of(), "", false))));
        header.add(add, BorderLayout.EAST);

        Parts.padded(this, 20, 24, 12, 24);
        add(header, BorderLayout.NORTH);
        add(new ScrollColumn(rows), BorderLayout.CENTER);
        refresh();
    }

    /** 새 규칙은 이미 있는 규칙보다 구체적인 경우가 많아 맨 위에 놓는다. */
    void add(RoutingRule draft) {
        RuleDialog.edit(this, "규칙 추가", draft, watchDirectory())
                .ifPresent(created -> change(rules -> rules.addFirst(created)));
    }

    private void refresh() {
        List<RoutingRule> rules = context.settings().rules();
        rows.removeAll();
        for (int i = 0; i < rules.size(); i++) {
            rows.add(new RuleCard(rules.get(i), i, rules.size()));
            rows.add(Parts.gap(8));
        }
        rows.revalidate();
        rows.repaint();
    }

    private void change(Consumer<List<RoutingRule>> change) {
        List<RoutingRule> rules = new ArrayList<>(context.settings().rules());
        change.accept(rules);
        context.changeSettings(settings -> settings.withRules(rules));
        refresh();
    }

    private void edit(int index) {
        RuleDialog.edit(this, "규칙 고치기", context.settings().rules().get(index), watchDirectory())
                .ifPresent(edited -> change(rules -> rules.set(index, edited)));
    }

    private void delete(int index) {
        String name = context.settings().rules().get(index).name();
        if (Dialogs.confirm(this, "'" + name + "' 규칙을 지울까요? 이미 정리한 파일은 그대로 있습니다.", "지우기")) {
            change(rules -> rules.remove(index));
        }
    }

    private Path watchDirectory() {
        return context.engine().status().directory();
    }

    private static String describe(RoutingRule rule) {
        List<String> shown = rule.extensions().stream().limit(EXTENSIONS_SHOWN).toList();
        int hidden = rule.extensions().size() - shown.size();
        String extensions = String.join(", ", shown) + (hidden > 0 ? " 외 " + hidden + "개" : "");
        String names = rule.namePatterns().isEmpty() ? "" : "이름에 " + String.join(", ", rule.namePatterns());

        return String.join("  ·  ", Stream.of(
                String.join(", ", rule.sites()), extensions, names, rule.openAfterRouting() ? "바로 열기" : ""
        ).filter(part -> !part.isEmpty()).toList());
    }

    private final class RuleCard extends Parts.Card {

        RuleCard(RoutingRule rule, int index, int count) {
            JCheckBox enabled = Parts.transparent(new JCheckBox());
            enabled.setSelected(rule.enabled());
            enabled.setToolTipText(rule.enabled() ? "이 규칙을 잠시 끄기" : "이 규칙을 다시 켜기");
            enabled.getAccessibleContext().setAccessibleName(rule.name() + " 규칙 사용");
            enabled.addActionListener(event ->
                    change(rules -> rules.set(index, rule.withEnabled(enabled.isSelected()))));

            JLabel title = Parts.strong(rule.name() + "  →  " + rule.destination());
            title.setEnabled(rule.enabled());
            JLabel description = Parts.secondary(describe(rule));
            description.setEnabled(rule.enabled());

            var up = Parts.iconButton(Glyph.UP, "위로", () -> change(rules -> Collections.swap(rules, index, index - 1)));
            up.setEnabled(index > 0);
            var down = Parts.iconButton(Glyph.DOWN, "아래로", () -> change(rules -> Collections.swap(rules, index, index + 1)));
            down.setEnabled(index < count - 1);

            add(enabled, BorderLayout.WEST);
            add(Parts.column(title, Parts.gap(3), description), BorderLayout.CENTER);
            add(
                    Parts.row(
                            up, down,
                            Parts.iconButton(Glyph.EDIT, "고치기", () -> edit(index)),
                            Parts.iconButton(Glyph.DELETE, "지우기", () -> delete(index))
                    ),
                    BorderLayout.EAST
            );

            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            addMouseListener(new MouseAdapter() {
                @Override
                public void mouseClicked(MouseEvent event) {
                    edit(index);
                }
            });
        }
    }
}
